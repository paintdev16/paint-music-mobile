package com.example.paintmusic.bridge

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.example.paintmusic.core.bridge.MediaVolumeControl
import com.example.paintmusic.core.bridge.PlaybackController
import com.example.paintmusic.core.bridge.PlaybackSleepTimer
import com.example.paintmusic.core.model.AudioSettingsUi
import com.example.paintmusic.core.model.EqualizerPresetUi
import com.example.paintmusic.core.model.EqualizerUi
import com.example.paintmusic.core.model.HeatmapUi
import com.example.paintmusic.core.model.PlaybackEntryUi
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.RadioChipUi
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.StreamQualityUi
import com.example.paintmusic.core.model.TrackUi
import com.paintcore.EqualizerPreset
import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import com.paintcore.PlaybackEntry
import com.paintcore.PlaybackEvent
import com.paintcore.PlaybackSnapshot
import com.paintcore.PlaybackState
import com.paintcore.RepeatMode
import com.paintcore.SponsorBlockSegment
import com.paintcore.StreamQualityInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Controlador de reproducción Android.
 *
 * Usa [PaintCoreSdk] (`PlaybackService`) como fuente de verdad para cola, pista activa,
 * posición, repetición, aleatorio y ajustes de audio soportados. Si el dispositivo es
 * API 24-25 o si `sdk.openPlayer()` falla (p. ej. si el backend AAudio/cpal requiere
 * inicialización de `ndk_context` en `paint-core`), conserva automáticamente el puente
 * funcional anterior ([NativeAudioSession] / [MediaPlayer]).
 */
internal class AndroidPaintCorePlaybackController(
    context: Context,
    private val sdk: PaintCoreSdk?,
    private val catalog: AndroidPaintCoreCatalogGateway,
    private val streams: AndroidStreamResolver,
    private val fetchRadio: suspend (String, Long) -> AndroidPaintCoreCatalogGateway.RadioPage = catalog::radio,
    private val offlineMode: () -> Boolean = { false },
    private val localFileFor: (TrackUi) -> String? = { null },
    private val mediaVolume: MediaVolumeControl? = systemMediaVolume(context.applicationContext),
) : PlaybackController {

    private val appContext = context.applicationContext
    private val debugPlayback =
        appContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val sdkInitResult = CompletableDeferred<Boolean>()
    private val sdkCommands = Mutex()
    @Volatile private var isDucked: Boolean = false
    @Volatile private var currentDuckGain: Double = 1.0
    private var duckBaseVolume: Double = 1.0
    private var duckJob: Job? = null
    @Volatile var isUsingSdkPlayer: Boolean = false
        private set
    @Volatile var sdkOpenError: String? = null
        private set

    @Volatile private var sdkPositionMs: Long = 0L
    @Volatile private var sdkPositionUpdatedAtMs: Long = 0L
    @Volatile private var sdkIsPlayingForClock: Boolean = false
    @Volatile private var sdkSpeedForClock: Double = 1.0

    // Legacy fallback state (API 24-25 o si sdk.openPlayer() falla)
    private var nextEntryId = 1L
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var resolveJob: Job? = null
    private var requestSequence = 0L
    private var seekRequestSequence = 0L
    private var nativePaused = false
    private var recoveryAttempted = false
    private var failedPositionMillis = 0L
    private var mediaSeekInFlight: Long? = null
    private var pendingMediaSeekMillis: Long? = null
    private var nativePlayback: NativeAudioSession? = null
    private val localFilePaths = mutableMapOf<String, String>()
    private val localIdsBySdkId = mutableMapOf<String, String>()
    private val sdkIdsByLocalId = mutableMapOf<String, String>()

    private fun newEntry(track: TrackUi): PlaybackEntryUi =
        PlaybackEntryUi(entryId = nextEntryId++, track = track, isLocalSource = localPath(track) != null)

    private val _state = MutableStateFlow(
        PlaybackUiState(
            audioSettings = AudioSettingsUi(
                volume = mediaVolume?.read() ?: 1f,
                supportsVolumeControl = mediaVolume != null,
            ),
        ),
    )
    private val sleepTimer = PlaybackSleepTimer(scope, _state, SystemClock::elapsedRealtime, ::pauseForSleepTimer)
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    override val errors = _errors.asSharedFlow()

    override fun observeWaveform(entryId: Long): Flow<Long> {
        val player = sdk?.takeIf { isUsingSdkPlayer } ?: return super.observeWaveform(entryId)
        return player.playbackState.map { snapshot ->
            snapshot?.takeIf { it.current?.id == entryId && it.state == PlaybackState.Playing }?.waveform
        }.filterNotNull().distinctUntilChanged()
    }

    override fun observePositionMillis(): Flow<Long> = flow {
        while (currentCoroutineContext().isActive) {
            val isPlayingNow = if (isUsingSdkPlayer) sdkIsPlayingForClock else _state.value.isPlaying
            val position = if (isUsingSdkPlayer) {
                val base = sdkPositionMs
                val updatedAt = sdkPositionUpdatedAtMs
                if (isPlayingNow && updatedAt > 0L) {
                    val elapsed = (SystemClock.elapsedRealtime() - updatedAt).coerceAtLeast(0L)
                    val delta = (elapsed * sdkSpeedForClock).toLong().coerceIn(0L, 1_500L)
                    base + delta
                } else {
                    base
                }
            } else {
                val mediaPosition = mediaPlayer?.takeIf { isPrepared }?.let { player ->
                    runCatching { player.currentPosition.toLong() }.getOrNull()
                }
                mediaPosition ?: nativePlayback?.positionMillis(requestSequence) ?: (_state.value.positionSec * 1000L)
            }
            emit(position)
            delay(if (isPlayingNow) 33L else 100L)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)

    private data class QueueHead(
        val request: Long,
        val next: TrackUi?,
        val radioSeed: String?,
    )

    private var radioJob: Job? = null
    private var radioJobSeed: String? = null
    private var radioGeneration: Long = 0L
    private var switchingToTrackId: String? = null
    // playSource abre una sesión nativa nueva. Conservamos las entradas anteriores de la misma cola.
    private var historyPrefix = emptyList<PlaybackEntryUi>()
    private data class StagedRadio(val uiId: Long, val nativeId: Long)
    private var stagedRadio: StagedRadio? = null
    private var stagingRadio = false
    private var pendingRadioEntry: Long? = null
    private var radioCursor = 0L
    private var waitingForRadio = false
    private var nativeAutoplayActive = false
    private val radioSeen = mutableSetOf<String>()
    private var watchInfoJob: Job? = null
    private var sponsorBlockJob: Job? = null
    private var loadingWatchdogJob: Job? = null
    private var lastLoadingWatchdogEntryId: Long? = null
    private var lastMetadataVideoId: String? = null
    private var lastMetadataEntryId: Long? = null
    private var sponsorBlockRequestedFor: String? = null
    private var activeSkipSegments: List<SponsorBlockSegment> = emptyList()
    private val sponsorBlockCache = android.util.LruCache<String, List<SponsorBlockSegment>>(32)
    private var lastSegmentSkipElapsedMs: Long = 0L
    private var sponsorBlockEnabled = true
    private val playbackStore = AndroidPlaybackStateStore(appContext)
    private data class RestoredPlayback(
        val track: TrackUi,
        val positionMs: Long,
        val upNext: List<TrackUi>,
        val repeatMode: RepeatModeUi,
        val shuffleEnabled: Boolean,
        val autoplayEnabled: Boolean,
    )
    private var restoredPlayback: RestoredPlayback? = null

    init {
        restoreSavedPlayback()
        startPlaybackPersistenceLoop()
        initializePlaybackBackend()
    }

    private fun restoreSavedPlayback() {
        val saved = playbackStore.load() ?: return
        val cachedCurrent = catalog.cacheTrack(saved.current)
        val cachedUpNext = saved.upNext.map(catalog::cacheTrack)
        restoredPlayback = RestoredPlayback(
            track = cachedCurrent,
            positionMs = saved.positionMs,
            upNext = cachedUpNext,
            repeatMode = saved.repeatMode,
            shuffleEnabled = saved.shuffleEnabled,
            autoplayEnabled = saved.autoplayEnabled,
        )
        _state.update {
            it.copy(
                current = newEntry(cachedCurrent),
                upNext = cachedUpNext.map(::newEntry),
                positionSec = (saved.positionMs / 1000L).toInt().coerceAtLeast(0),
                repeatMode = saved.repeatMode,
                shuffleEnabled = saved.shuffleEnabled,
                autoplayEnabled = saved.autoplayEnabled,
                isPlaying = false,
                isLoading = false,
            )
        }
    }

    private fun startPlaybackPersistenceLoop() {
        scope.launch {
            while (isActive) {
                delay(5_000L)
                if (_state.value.isPlaying && _state.value.current != null) {
                    persistPlaybackState()
                }
            }
        }
    }

    /** Guarda el estado actual de reproducción para restaurarlo en pausa al reabrir la app. */
    fun persistPlaybackState() {
        val currentState = _state.value
        val currentEntry = currentState.current ?: return
        val restored = restoredPlayback
        val positionMs = when {
            restored != null && restored.track.id == currentEntry.track.id -> restored.positionMs
            isUsingSdkPlayer -> sdkPositionMs
            else -> currentState.positionSec * 1000L
        }.coerceAtLeast(0L)
        playbackStore.save(
            SavedPlaybackSession(
                current = currentEntry.track,
                positionMs = positionMs,
                upNext = currentState.upNext.map { it.track },
                repeatMode = currentState.repeatMode,
                shuffleEnabled = currentState.shuffleEnabled,
                autoplayEnabled = currentState.autoplayEnabled,
            ),
        )
    }

    private fun initializePlaybackBackend() {
        val instance = sdk
        if (instance == null) {
            activateLegacyBackend("PaintCoreSdk no disponible en este dispositivo/API")
            sdkInitResult.complete(false)
            return
        }

        scope.launch {
            val opened = try {
                instance.openPlayer()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                sdkOpenError = error.message ?: error::class.simpleName
                Log.w(
                    TAG,
                    "PaintCoreSdk.openPlayer() falló (${sdkOpenError}); usando puente funcional anterior",
                    error,
                )
                false
            }

            if (opened) {
                isUsingSdkPlayer = true
                sdkInitResult.complete(true)
                observeSdkPlayback(instance)
            } else {
                activateLegacyBackend(sdkOpenError ?: "openPlayer falló")
                sdkInitResult.complete(false)
            }
        }
    }

    private fun activateLegacyBackend(reason: String) {
        Log.i(TAG, "Activando backend de reproducción de respaldo ($reason)")
        if (PaintCorePlaybackNative.isAvailable && nativePlayback == null) {
            nativePlayback = NativeAudioSession(appContext, ::applyNativeUpdate)
        }
        startLegacyPrefetchObserver()
    }

    suspend fun awaitPlayerReady(): Boolean = sdkInitResult.await()

    private fun observeSdkPlayback(instance: PaintCoreSdk) {
        runSdkCommand("setAutoplay") {
            it.setAutoplay(state.value.autoplayEnabled && state.value.repeatMode == RepeatModeUi.OFF)
        }
        scope.launch {
            instance.playbackState
                .filterNotNull()
                .collect(::applySdkSnapshot)
        }
        scope.launch {
            state.map { playback ->
                if (nativeAutoplayActive || !playback.isPlaying || switchingToTrackId != null ||
                    playback.upNext.size + playback.autoplayQueue.size > 8
                ) {
                    return@map null
                }
                playback.radioSeed()?.let { playback.current?.entryId to it }
            }.distinctUntilChanged().filterNotNull().collect { (_, seed) -> loadRadio(seed) }
        }
        scope.launch {
            state.map { playback ->
                if (!nativeAutoplayActive && switchingToTrackId == null && playback.upNext.isEmpty() && playback.radioSeed() != null) {
                    playback.autoplayQueue.firstOrNull()?.entryId
                } else null
            }.distinctUntilChanged().collect { id ->
                if (!nativeAutoplayActive) {
                    runSdkCommand("stageRadio") { it.syncRadio(id) }
                }
            }
        }
        scope.launch {
            instance.playbackEvents.collect(::handleSdkEvent)
        }
    }

    private suspend fun PaintCoreSdk.unstageRadio() {
        val staged = stagedRadio ?: return
        if (snapshot().queue.any { it.id == staged.nativeId }) removeQueued(staged.nativeId)
        stagedRadio = null
    }

    // PaintCore prepara automáticamente la primera entrada pendiente mientras suena la actual.
    // La sugerencia conserva su fila de radio y cede el lugar a cualquier adición manual.
    private suspend fun PaintCoreSdk.syncRadio(id: Long?) {
        if (stagedRadio?.uiId == id) return
        unstageRadio()
        val playback = state.value
        val next = playback.autoplayQueue.firstOrNull() ?: return
        if (next.entryId != id || playback.radioSeed() == null || playback.upNext.isNotEmpty()) return
        val native = snapshot()
        val nativeCurrent = native.current ?: return
        if (native.state != PlaybackState.Playing ||
            nativeCurrent.id != playback.current?.entryId ||
            native.upNext.isNotEmpty() || native.queue.isNotEmpty()
        ) return
        stagingRadio = true
        try {
            stagedRadio = StagedRadio(next.entryId, enqueueSource(next.track).id)
        } finally {
            stagingRadio = false
        }
        applySdkSnapshot(snapshot())
    }

    private fun applySdkSnapshot(snapshot: PlaybackSnapshot) {
        if (stagingRadio) return
        nativeAutoplayActive = snapshot.autoplay
        if (nativeAutoplayActive) {
            stagedRadio = null
        } else {
            stagedRadio?.let { staged ->
                if (snapshot.current?.id == staged.nativeId) stagedRadio = null
            }
        }
        if (debugPlayback && snapshot.state == PlaybackState.Playing &&
            snapshot.positionMs / 15_000 != sdkPositionMs / 15_000
        ) {
            Log.d(TAG, "Reproduciendo entrada=${snapshot.current?.id} posición=${snapshot.positionMs} ms")
        }
        sdkPositionMs = snapshot.positionMs
        sdkPositionUpdatedAtMs = SystemClock.elapsedRealtime()
        sdkIsPlayingForClock = snapshot.state == PlaybackState.Playing
        sdkSpeedForClock = snapshot.speed.coerceIn(0.5, 2.0)
        val currentEntry = snapshot.current?.let { entry ->
            toUiEntry(entry, snapshot.durationMs, snapshot.localAudio)
        }
        if (currentEntry == null && restoredPlayback != null) {
            return
        }
        if (currentEntry != null && restoredPlayback != null) {
            restoredPlayback = null
        }
        if (currentEntry != null && currentEntry.track.id == switchingToTrackId) {
            switchingToTrackId = null
        }
        val playedEntries = historyPrefix + snapshot.played.map { toUiEntry(it, null) }
        val nativeAutoplayEntries = if (nativeAutoplayActive) {
            snapshot.autoplayQueue.map { toUiEntry(it, null) }
        } else {
            emptyList()
        }
        val nativeAutoplayIds = nativeAutoplayEntries.mapTo(mutableSetOf()) { it.entryId }
        val upNextSource = if (nativeAutoplayActive) {
            snapshot.queue
        } else {
            snapshot.upNext.ifEmpty { snapshot.queue }
        }
        val upNextEntries = upNextSource
            .filterNot { it.id == stagedRadio?.nativeId || it.id in nativeAutoplayIds }
            .map { toUiEntry(it, null) }
        val upcomingIds = upNextEntries.mapTo(mutableSetOf()) { it.entryId }
        val upcomingTracks = upNextEntries.mapTo(mutableSetOf()) { it.track.id }

        val posSec = (snapshot.positionMs / 1000L).toInt().coerceAtLeast(0)
        val isSeeking = snapshot.state == PlaybackState.Seeking
        val currentVideoId = currentEntry?.track?.id
        val currentEntryId = currentEntry?.entryId
        updateLoadingWatchdog(snapshot.state, currentEntryId)
        // Usa exclusivamente la duración real del stream para no aplicar segmentos de otro corte.
        val streamDurationSec = snapshot.durationMs?.takeIf { it > 0L }?.div(1000.0) ?: 0.0
        val qualityUi = snapshot.activeQuality?.toUiQuality()
        if (currentEntryId != lastMetadataEntryId) {
            lastMetadataEntryId = currentEntryId
            lastSegmentSkipElapsedMs = 0L
        }
        val metadataChanged = currentVideoId != lastMetadataVideoId
        if (metadataChanged) {
            lastMetadataVideoId = currentVideoId
            watchInfoJob?.cancel()
            sponsorBlockJob?.cancel()
            sponsorBlockRequestedFor = null
            activeSkipSegments = emptyList()
            lastSegmentSkipElapsedMs = 0L
            val instance = sdk
            if (instance != null && currentVideoId != null && !offlineMode() && isYoutubeVideoId(currentVideoId)) {
                launchWatchInfoFetch(instance, currentVideoId)
                if (sponsorBlockEnabled) {
                    launchSponsorBlockFetch(instance, currentVideoId)
                }
            }
        }

        val normalizedSkipSegments = if (sponsorBlockEnabled && streamDurationSec > 0.0) {
            buildNormalizedSkipSegments(activeSkipSegments, streamDurationSec)
        } else {
            emptyList()
        }

        _state.update { prev ->
            val pendingSeek = prev.pendingSeekPositionSec
            val resolvedPendingSeek = if (pendingSeek != null && !isSeeking &&
                kotlin.math.abs(posSec - pendingSeek) <= 2
            ) {
                null
            } else if (!isSeeking && snapshot.state != PlaybackState.Loading) {
                null
            } else {
                pendingSeek
            }

            prev.copy(
                current = currentEntry ?: prev.current,
                played = playedEntries.distinctBy { it.entryId }.filterNot { entry ->
                    entry.entryId == (currentEntry ?: prev.current)?.entryId ||
                        entry.entryId in upcomingIds
                },
                upNext = upNextEntries,
                autoplayQueue = if (nativeAutoplayActive) {
                    nativeAutoplayEntries
                } else {
                    prev.autoplayQueue.filterNot { candidate ->
                        candidate.track.id == currentEntry?.track?.id ||
                            candidate.track.id in upcomingTracks
                    }
                },
                autoplayLoading = if (nativeAutoplayActive) snapshot.autoplayLoading else prev.autoplayLoading,
                radioChips = if (nativeAutoplayActive) {
                    snapshot.radioChips.map { RadioChipUi(it.title, it.mix, it.selected) }
                } else {
                    emptyList()
                },
                activeRadioMix = if (nativeAutoplayActive) snapshot.activeRadioMix else null,
                isPlaying = snapshot.state == PlaybackState.Playing,
                isLoading = snapshot.state == PlaybackState.Loading && resolvedPendingSeek == null,
                positionSec = posSec,
                pendingSeekPositionSec = resolvedPendingSeek,
                repeatMode = snapshot.repeatMode.toUiRepeatMode(),
                shuffleEnabled = snapshot.shuffle,
                supportsPlaybackSpeed = true,
                activeQuality = qualityUi,
                heatmap = if (metadataChanged) null else prev.heatmap,
                publicLikes = if (metadataChanged) null else prev.publicLikes,
                skipSegments = normalizedSkipSegments,
                audioSettings = prev.audioSettings.copy(
                    equalizerPreset = EqualizerPresetUi.valueOf(snapshot.equalizerPreset.name),
                    crossfadeMillis = snapshot.crossfadeMs,
                    supportsNativeEffects = true,
                    playbackSpeed = snapshot.speed.toFloat().coerceIn(0.5f, 2.0f),
                    preservePitch = snapshot.preservePitch,
                    pitchSemitones = snapshot.pitchSemitones.coerceIn(-12, 12),
                    sponsorBlockEnabled = sponsorBlockEnabled,
                    normalizationEnabled = snapshot.normalizationEnabled,
                ),
            )
        }

        if (sponsorBlockEnabled &&
            snapshot.state == PlaybackState.Playing &&
            currentEntry != null &&
            streamDurationSec > 0.0 &&
            activeSkipSegments.isNotEmpty()
        ) {
            val nowMs = SystemClock.elapsedRealtime()
            val settled = lastSegmentSkipElapsedMs == 0L || nowMs - lastSegmentSkipElapsedMs >= SKIP_SETTLE_MS
            if (settled) {
                val posSecDouble = snapshot.positionMs / 1000.0
                for (seg in activeSkipSegments) {
                    val matchesDuration = seg.videoDurationSec <= 0.0 ||
                        kotlin.math.abs(seg.videoDurationSec - streamDurationSec) < 3.0
                    if (!matchesDuration) continue
                    if (posSecDouble >= seg.startSec && posSecDouble < seg.endSec - 0.3) {
                        lastSegmentSkipElapsedMs = nowMs
                        if (seg.endSec >= streamDurationSec - 1.0) {
                            skipNext()
                        } else {
                            seekToMillis((seg.endSec * 1000.0).toLong())
                        }
                        break
                    }
                }
            }
        }
    }

    private fun updateLoadingWatchdog(playbackState: PlaybackState, entryId: Long?) {
        if (playbackState == PlaybackState.Loading && entryId != null && !offlineMode()) {
            if (lastLoadingWatchdogEntryId != entryId) {
                lastLoadingWatchdogEntryId = entryId
                loadingWatchdogJob?.cancel()
                loadingWatchdogJob = scope.launch {
                    delay(LOADING_WATCHDOG_MS)
                    val current = _state.value
                    if (current.isLoading && current.current?.entryId == entryId) {
                        _errors.tryEmit("La conexión está lenta o inestable. Vuelve a intentarlo o pasa a la siguiente canción.")
                    }
                }
            }
        } else {
            lastLoadingWatchdogEntryId = null
            loadingWatchdogJob?.cancel()
            loadingWatchdogJob = null
        }
    }

    private fun launchWatchInfoFetch(instance: PaintCoreSdk, videoId: String) {
        watchInfoJob = scope.launch {
            val info = runCatching { instance.watchInfo(videoId) }.getOrNull() ?: return@launch
            if (_state.value.current?.track?.id != videoId) return@launch
            _state.update { prev ->
                if (prev.current?.track?.id != videoId) prev
                else prev.copy(
                    heatmap = info.heatmap?.let { h ->
                        HeatmapUi(
                            points = h.points,
                            durationSec = h.durationSec,
                            peak = h.peak,
                        )
                    },
                    publicLikes = info.likes,
                )
            }
        }
    }

    private fun launchSponsorBlockFetch(instance: PaintCoreSdk, videoId: String) {
        if (!sponsorBlockEnabled || sponsorBlockRequestedFor == videoId) return
        sponsorBlockRequestedFor = videoId
        sponsorBlockCache.get(videoId)?.let { cached ->
            activeSkipSegments = cached
            val streamDurationSec = instance.playbackState.value?.durationMs
                ?.takeIf { it > 0L }?.div(1000.0) ?: 0.0
            val normalized = if (streamDurationSec > 0.0) {
                buildNormalizedSkipSegments(cached, streamDurationSec)
            } else {
                emptyList()
            }
            _state.update { prev ->
                if (prev.current?.track?.id != videoId) prev
                else prev.copy(skipSegments = normalized)
            }
            return
        }
        sponsorBlockJob?.cancel()
        sponsorBlockJob = scope.launch {
            val segments = try {
                instance.sponsorBlockSegments(videoId)
            } catch (cancelled: CancellationException) {
                if (sponsorBlockRequestedFor == videoId) sponsorBlockRequestedFor = null
                throw cancelled
            } catch (_: Throwable) {
                null
            } ?: return@launch
            sponsorBlockCache.put(videoId, segments)
            if (!sponsorBlockEnabled || _state.value.current?.track?.id != videoId) return@launch
            activeSkipSegments = segments
            val streamDurationSec = instance.playbackState.value?.durationMs
                ?.takeIf { it > 0L }?.div(1000.0) ?: 0.0
            val normalized = if (streamDurationSec > 0.0) {
                buildNormalizedSkipSegments(segments, streamDurationSec)
            } else {
                emptyList()
            }
            _state.update { prev ->
                if (prev.current?.track?.id != videoId) prev
                else prev.copy(skipSegments = normalized)
            }
        }
    }

    private fun buildNormalizedSkipSegments(
        segments: List<SponsorBlockSegment>,
        durationSec: Double,
    ): List<Pair<Float, Float>> {
        if (durationSec <= 0.0) return emptyList()
        return segments.mapNotNull { seg ->
            val matchesDuration = seg.videoDurationSec <= 0.0 ||
                kotlin.math.abs(seg.videoDurationSec - durationSec) < 3.0
            if (!matchesDuration) return@mapNotNull null
            val start = (seg.startSec / durationSec).toFloat().coerceIn(0f, 1f)
            val end = (seg.endSec / durationSec).toFloat().coerceIn(0f, 1f)
            if (end > start) start to end else null
        }
    }

    private fun handleSdkEvent(event: PlaybackEvent) {
        when (event) {
            is PlaybackEvent.SeekFailed -> {
                Log.w(TAG, "PaintCore rechazó el salto a ${event.positionMs} ms")
                if (state.value.current?.entryId == event.entry.id) {
                    _state.update { it.copy(pendingSeekPositionSec = null) }
                    _errors.tryEmit("No se pudo saltar a esa posición.")
                }
            }
            is PlaybackEvent.PrefetchFailed -> {
                Log.w(TAG, "Falló la precarga de la entrada ${event.entry.id}")
                val staged = stagedRadio
                if (staged?.nativeId == event.entry.id) {
                    stagedRadio = null
                    removeFromQueue(staged.uiId)
                }
            }
            is PlaybackEvent.Failed -> {
                val reason = event.message
                val message = when {
                    "sesión expiró" in reason || "sesión fue revocada" in reason ->
                        "Tu sesión expiró. Vuelve a iniciar sesión en Ajustes."
                    "solicita iniciar sesión" in reason ->
                        if (catalog.isAuthenticatedCatalog) {
                            "YouTube solicita iniciar sesión. Revisa tu cuenta en Ajustes."
                        } else {
                            "YouTube bloqueó temporalmente la reproducción sin cuenta (verificación antibot). Inicia sesión, espera un momento o cambia de red."
                        }
                    "no autorizó la reproducción" in reason ->
                        "YouTube no autorizó la reproducción de esta pista."
                    "HTTP 400" in reason || "HTTP 401" in reason || "HTTP 403" in reason ->
                        "YouTube rechazó la reproducción ($reason)."
                    "respuesta del reproductor de YouTube es inválida" in reason ->
                        "YouTube devolvió una respuesta inválida al preparar la pista."
                    "tiempo de espera" in reason || "no se pudo completar la solicitud" in reason ->
                        "No se pudo conectar con YouTube. Revisa tu conexión y vuelve a intentarlo."
                    "fuente AAC" in reason || "códec" in reason ->
                        "No hay un formato de audio compatible para esta pista."
                    "audio terminó antes" in reason || "no entregó todos los bytes" in reason ->
                        "El audio se interrumpió. Vuelve a intentarlo."
                    else -> "PaintCore no pudo reproducir la pista: $reason"
                }
                Log.w(
                    TAG,
                    "Evento PlaybackEvent.Failed: id=${event.entry?.id} videoId=${event.entry?.videoId} pos=${state.value.positionSec}s reason=$reason",
                )
                _errors.tryEmit(message)
            }
            is PlaybackEvent.ObservationFailed -> {
                Log.w(TAG, "Observación del SDK interrumpida: ${event.error.message}")
            }
            is PlaybackEvent.Finished -> {
                val nativeSnapshot = sdk?.playbackState?.value
                val currentEntryId = state.value.current?.entryId
                val nativeCurrentId = nativeSnapshot?.current?.id
                val alreadyTransitioned =
                    (nativeCurrentId != null && nativeCurrentId != event.entry.id) ||
                        (stagedRadio != null && nativeCurrentId == stagedRadio?.nativeId)
                val preventAdvance =
                    nativeSnapshot?.state == PlaybackState.Paused ||
                    nativeSnapshot?.state == PlaybackState.Failed ||
                        nativeSnapshot?.state == PlaybackState.Loading
                if (!alreadyTransitioned &&
                    !preventAdvance &&
                    currentEntryId == event.entry.id &&
                    state.value.upNext.isEmpty()
                ) {
                    advanceSdkRadio(event.entry.id)
                }
            }
            is PlaybackEvent.PlaylistFailed -> {
                Log.w(TAG, "Error en playlist ${event.playlistId}: ${event.message}")
            }
            is PlaybackEvent.AutoplayFailed -> {
                Log.w(TAG, "Error en autoplay ${event.seedVideoId}: ${event.message}")
            }
            is PlaybackEvent.Started, is PlaybackEvent.Unknown -> Unit
        }
    }

    private fun toUiEntry(
        entry: PlaybackEntry,
        durationMsOverride: Long?,
        localAudio: Boolean? = null,
    ): PlaybackEntryUi {
        val trackId = localIdsBySdkId[entry.videoId] ?: entry.videoId
        val cached = catalog.getTrack(trackId)
        val measured = durationMsOverride?.takeIf { it > 0 }
            ?.let { (it / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt() }
        val durationSec = measured
            ?: catalog.trackDurations[trackId]
            ?: cached?.durationSec?.takeIf { it > 0 }
            ?: entry.durationSeconds?.toInt()
            ?: 0
        if (durationSec > 0) catalog.updateTrackDuration(trackId, durationSec)

        val track = if (cached != null) {
            cached.copy(
                title = entry.title?.takeIf { it.isNotBlank() } ?: cached.title,
                artistName = entry.artists.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: cached.artistName,
                albumTitle = entry.albumTitle?.takeIf { it.isNotBlank() } ?: cached.albumTitle,
                durationSec = durationSec,
                thumbnailUrl = AndroidPaintCoreCatalogGateway.bestThumbnailUrl(entry.thumbnails) ?: cached.thumbnailUrl,
                isFavorite = trackId in catalog.favoriteTrackIds.value,
            )
        } else {
            val artists = entry.artists.map { it.trim() }.filter { it.isNotEmpty() }
            TrackUi(
                id = trackId,
                title = entry.title?.takeIf { it.isNotBlank() } ?: entry.videoId,
                artistName = artists.joinToString(", ").ifEmpty { "YouTube Music" },
                artistId = "yt_art_${entry.videoId}",
                albumTitle = entry.albumTitle?.takeIf { it.isNotBlank() } ?: "Sencillo",
                albumId = "yt_alb_${entry.videoId}",
                durationSec = durationSec,
                playCountText = "YouTube Music",
                palette = AndroidPaintCoreCatalogGateway.paletteFor(entry.videoId),
                thumbnailUrl = AndroidPaintCoreCatalogGateway.bestThumbnailUrl(entry.thumbnails),
                isFavorite = trackId in catalog.favoriteTrackIds.value,
                primaryArtistName = artists.firstOrNull(),
            ).let(catalog::cacheTrack)
        }
        return PlaybackEntryUi(
            entryId = entry.id,
            track = track,
            isLocalSource = localAudio ?: (trackId.startsWith("local-") || localPath(track) != null),
        )
    }

    private fun runSdkCommand(
        label: String,
        whenUnavailable: (() -> Unit)? = null,
        block: suspend (PaintCoreSdk) -> Unit,
    ) {
        scope.launch {
            val ready = sdkInitResult.await()
            val instance = sdk
            if (!ready || instance == null) {
                whenUnavailable?.invoke()
                return@launch
            }
            try {
                sdkCommands.withLock { block(instance) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                if (label == "playTrack" || label == "playTracks" || label == "playSource") {
                    switchingToTrackId = null
                }
                Log.w(TAG, "Comando SDK '$label' falló: ${error.code} - ${error.message}")
                _errors.tryEmit("PaintCore no pudo completar la acción de reproducción.")
            } catch (error: Exception) {
                if (label == "playTrack" || label == "playTracks" || label == "playSource") {
                    switchingToTrackId = null
                }
                Log.w(TAG, "Error ejecutando comando SDK '$label'", error)
                _errors.tryEmit("No se pudo completar la acción de reproducción.")
            }
        }
    }

    private fun localPath(track: TrackUi): String? = localFilePaths[track.id] ?: localFileFor(track)

    private fun localSdkId(track: TrackUi): String {
        if (isYoutubeVideoId(track.id)) return track.id
        return sdkIdsByLocalId.getOrPut(track.id) {
            // El puente nativo exige IDs de 11 caracteres incluso para archivos locales.
            "_loc_${sdkIdsByLocalId.size.toString(36).padStart(6, '0')}".also { localIdsBySdkId[it] = track.id }
        }
    }

    private suspend fun PaintCoreSdk.playSource(
        track: TrackUi,
        history: List<PlaybackEntryUi> = emptyList(),
    ): PlaybackEntry {
        val entry = if (offlineMode() && isYoutubeVideoId(track.id)) playById(track.id)
        else localPath(track)?.let { path -> playLocalFile(path, localSdkId(track), track.title, track.artistName) }
            ?: run {
                check(canStream(track))
                playById(track.id)
            }
        historyPrefix = history
        applySdkSnapshot(snapshot())
        return entry
    }

    private suspend fun PaintCoreSdk.enqueueSource(track: TrackUi): PlaybackEntry =
        if (offlineMode() && isYoutubeVideoId(track.id)) enqueue(track.id)
        else localPath(track)?.let { path -> enqueueLocalFile(path, localSdkId(track), track.title, track.artistName) }
            ?: run {
                check(canStream(track))
                enqueue(track.id)
            }

    /** Reproduce un archivo local/sintético vía SDK compartido o respaldo MediaPlayer si openPlayer falló. */
    suspend fun playLocalFile(path: String, track: TrackUi): Boolean {
        catalog.cacheTrack(track)
        localFilePaths[track.id] = path
        val ready = sdkInitResult.await()
        val instance = sdk
        if (ready && instance != null) {
            instance.playSource(track)
            return true
        }
        clearRadio()
        _state.update { prev ->
            val updatedPlayed = prev.current?.let { (prev.played + it) } ?: prev.played
            prev.copy(
                current = newEntry(track),
                played = updatedPlayed,
                upNext = emptyList(),
                isLoading = true,
                isPlaying = false,
                supportsPlaybackSpeed = true,
                positionSec = 0,
            )
        }
        startLocalMediaPlayer(path, track)
        return true
    }

    /** Encola un archivo local/sintético vía SDK compartido o respaldo local. */
    suspend fun enqueueLocalFile(path: String, track: TrackUi): Boolean {
        catalog.cacheTrack(track)
        localFilePaths[track.id] = path
        val ready = sdkInitResult.await()
        val instance = sdk
        if (ready && instance != null) {
            instance.enqueueSource(track)
            return true
        }
        _state.update { prev ->
            prev.copy(upNext = prev.upNext + newEntry(track))
        }
        return true
    }

    private fun startLocalMediaPlayer(path: String, track: TrackUi) {
        stopAudio()
        val request = requestSequence
        try {
            val player = MediaPlayer()
            mediaPlayer = player
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            player.setDataSource(path)
            player.setOnPreparedListener { preparedPlayer ->
                if (request != requestSequence || mediaPlayer !== preparedPlayer) return@setOnPreparedListener
                isPrepared = true
                val duration = (preparedPlayer.duration / 1000).takeIf { it > 0 } ?: track.durationSec
                catalog.updateTrackDuration(track.id, duration)
                applySpeedAndPitch(preparedPlayer)
                applyDuckGain(preparedPlayer)
                preparedPlayer.start()
                _state.update { prev ->
                    val current = prev.current ?: return@update prev
                    prev.copy(
                        current = current.copy(track = current.track.copy(durationSec = duration)),
                        isLoading = false,
                        isPlaying = true,
                        positionSec = 0,
                    )
                }
            }
            player.setOnCompletionListener { completedPlayer ->
                if (request != requestSequence || mediaPlayer !== completedPlayer) return@setOnCompletionListener
                if (_state.value.repeatMode == RepeatModeUi.TRACK) {
                    runCatching {
                        completedPlayer.seekTo(0)
                        completedPlayer.start()
                    }
                    _state.update { it.copy(positionSec = 0, isPlaying = true) }
                } else {
                    skipNext()
                }
            }
            player.setOnSeekCompleteListener { preparedPlayer ->
                if (request != requestSequence || mediaPlayer !== preparedPlayer) return@setOnSeekCompleteListener
                mediaSeekInFlight = null
                pendingMediaSeekMillis = null
                val position = runCatching { preparedPlayer.currentPosition / 1000 }.getOrDefault(0)
                _state.update { it.copy(positionSec = position, pendingSeekPositionSec = null) }
            }
            player.setOnErrorListener { failedPlayer, _, _ ->
                if (request == requestSequence && mediaPlayer === failedPlayer) {
                    releasePlayer()
                    _state.update { it.copy(isLoading = false, isPlaying = false) }
                    _errors.tryEmit("No se pudo reproducir el archivo local.")
                }
                true
            }
            player.prepareAsync()
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo reproducir el archivo local", error)
            releasePlayer()
            _state.update { it.copy(isLoading = false, isPlaying = false) }
            _errors.tryEmit("No se pudo reproducir el archivo local.")
        }
    }

    private fun advanceSdkRadio(entryId: Long) {
        val playback = state.value
        val seed = playback.radioSeed() ?: return
        val next = playback.autoplayQueue.firstOrNull()
        if (next == null) {
            pendingRadioEntry = entryId
            loadRadio(seed)
        } else {
            playSdkRadio(next.entryId, entryId)
        }
    }

    private fun playSdkRadio(radioId: Long, afterEntry: Long? = null) {
        pendingRadioEntry = null
        runSdkCommand("playRadio") { instance ->
            if (state.value.autoplayQueue.none { it.entryId == radioId }) return@runSdkCommand
            val staged = stagedRadio
            if (staged != null && staged.uiId == radioId) {
                val native = instance.snapshot()
                if (native.current?.id == staged.nativeId) return@runSdkCommand
                if (native.current != null && native.upNext.ifEmpty { native.queue }.firstOrNull()?.id == staged.nativeId) {
                    instance.skip()
                    return@runSdkCommand
                }
            }
            instance.unstageRadio()
            val snapshot = instance.snapshot()
            if (afterEntry != null) {
                val currentId = snapshot.current?.id
                if (snapshot.upNext.isNotEmpty() || snapshot.queue.isNotEmpty()) return@runSdkCommand
                if (currentId != null && currentId != afterEntry) return@runSdkCommand
            }
            val queue = state.value.autoplayQueue
            val index = queue.indexOfFirst { it.entryId == radioId }
            if (index < 0) return@runSdkCommand
            val consumed = queue.take(index + 1).mapTo(mutableSetOf()) { it.entryId }
            val playback = state.value
            val before = playback.played + listOfNotNull(playback.current)
            instance.playSource(queue[index].track, before + queue.take(index))
            _state.update { it.copy(autoplayQueue = it.autoplayQueue.filterNot { e -> e.entryId in consumed }) }
        }
    }

    private fun PlaybackUiState.radioSeed(): String? =
        current?.track?.takeIf {
            autoplayEnabled && repeatMode == RepeatModeUi.OFF && canStream(it) && localPath(it) == null
        }?.id

    private fun clearRadio() {
        radioGeneration++
        radioJob?.cancel()
        radioJob = null
        radioJobSeed = null
        radioCursor = 0L
        pendingRadioEntry = null
        radioSeen.clear()
        waitingForRadio = false
        _state.update { it.copy(autoplayQueue = emptyList(), autoplayLoading = false) }
    }

    private fun loadRadio(seed: String) {
        if (switchingToTrackId != null && switchingToTrackId != seed) return
        if (radioJob?.isActive == true) {
            if (radioJobSeed == seed) return
            radioJob?.cancel()
            radioJob = null
        }
        val generation = ++radioGeneration
        radioJobSeed = seed
        radioSeen.clear()
        radioSeen.add(seed)
        state.value.played.forEach { radioSeen.add(it.track.id) }
        state.value.upNext.forEach { radioSeen.add(it.track.id) }
        _state.update { it.copy(autoplayLoading = true) }
        radioJob = scope.launch {
            try {
                var pageSeed = seed
                // Una página puede estar vacía tras filtrar duplicados y aun tener continuación.
                for (pageIndex in 1..6) {
                    val page = fetchRadio(pageSeed, radioCursor)
                    if (!isActive || generation != radioGeneration || state.value.radioSeed() != seed) {
                        return@launch
                    }
                    val previous = radioCursor
                    radioCursor = page.cursor
                    val playback = state.value
                    playback.current?.let { radioSeen.add(it.track.id) }
                    playback.upNext.forEach { radioSeen.add(it.track.id) }
                    val entries = page.tracks.filter { radioSeen.add(it.id) }.map { track ->
                        // Los identificadores positivos pertenecen a la cola nativa.
                        PlaybackEntryUi(entryId = -(nextEntryId++), track = catalog.cacheTrack(track))
                    }
                    _state.update { current ->
                        if (generation != radioGeneration || current.radioSeed() != seed) {
                            current
                        } else {
                            current.copy(autoplayQueue = current.autoplayQueue + entries)
                        }
                    }
                    val pending = pendingRadioEntry
                    if (pending != null && entries.isNotEmpty()) {
                        pendingRadioEntry = null
                        if (state.value.current?.entryId == pending && state.value.upNext.isEmpty()) {
                            playSdkRadio(entries.first().entryId, pending)
                        }
                    }
                    if (radioCursor == previous) radioCursor = 0L
                    if (state.value.autoplayQueue.size >= 20) break
                    if (radioCursor == 0L) {
                        // Una radio corta sin continuación puede ampliarse desde su última sugerencia.
                        pageSeed = entries.lastOrNull()?.track?.id ?: break
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == radioGeneration) {
                    radioCursor = 0L
                    Log.w(TAG, "No se pudo cargar la radio", error)
                }
            } finally {
                if (generation == radioGeneration) {
                    radioJob = null
                    radioJobSeed = null
                    _state.update { it.copy(autoplayLoading = false) }
                    pendingRadioEntry = null
                    if (waitingForRadio) {
                        waitingForRadio = false
                        if (state.value.autoplayQueue.isNotEmpty()) skipNext() else endQueue()
                    }
                }
            }
        }
    }

    private fun endQueue() {
        stopAudio()
        clearRadio()
        _state.update { it.copy(isLoading = false, isPlaying = false, positionSec = 0) }
    }

    private fun startLegacyPrefetchObserver() {
        scope.launch {
            state.map { playback ->
                if (playback.current == null) return@map null
                val nativeActive = nativePlayback != null && (nativePaused || playback.isLoading)
                if (!playback.isPlaying && !nativeActive) return@map null
                val repeatTrack = playback.repeatMode == RepeatModeUi.TRACK
                val seed = playback.radioSeed()
                val next = playback.upNext.firstOrNull()
                    ?: playback.autoplayQueue.firstOrNull()?.takeIf { seed != null }
                QueueHead(
                    requestSequence,
                    next?.track.takeUnless { repeatTrack },
                    seed.takeIf { playback.autoplayQueue.size <= 2 },
                )
            }.distinctUntilChanged().collect { head ->
                if (head == null) return@collect
                if (head.radioSeed != null) loadRadio(head.radioSeed)
                val id = head.next?.takeIf { canStream(it) && localPath(it) == null }?.id
                val session = nativePlayback
                if (session != null) {
                    session.prepareNext(id, head.request)
                } else if (id != null) {
                    streams.prefetch(id)
                }
            }
        }
    }

    private fun canStream(track: TrackUi): Boolean =
        !offlineMode() && (sdk != null || PaintCoreNative.isLoaded) && isYoutubeVideoId(track.id) && track.id !in localIdsBySdkId

    private fun isPlayable(track: TrackUi): Boolean =
        if (offlineMode()) isYoutubeVideoId(track.id) && localPath(track) != null
        else localPath(track) != null || canStream(track)

    private fun requirePlayable(track: TrackUi): Boolean =
        isPlayable(track).also { playable ->
            if (!playable) _errors.tryEmit(
                when {
                    offlineMode() && track.id.startsWith("local-") -> "Desactiva el modo sin conexión para abrir archivos importados."
                    offlineMode() -> "Esta pista no está descargada."
                    else -> "No hay una fuente de audio disponible para esta pista."
                }
            )
        }

    private fun PlaybackUiState.startingTrack(): PlaybackUiState {
        val local = current?.track?.let(::localPath) != null
        val loading = local || current?.track?.let(::canStream) == true
        return copy(
            isLoading = loading,
            isPlaying = !loading,
            supportsPlaybackSpeed = local || !loading || isUsingSdkPlayer || nativePlayback == null,
            pendingSeekPositionSec = null,
        )
    }

    private fun releasePlayer() {
        isPrepared = false
        mediaSeekInFlight = null
        pendingMediaSeekMillis = null
        val previous = mediaPlayer
        mediaPlayer = null
        runCatching { previous?.release() }
    }

    private fun stopAudio(stopNative: Boolean = true) {
        requestSequence++
        nativePaused = false
        resolveJob?.cancel()
        resolveJob = null
        releasePlayer()
        _state.update { it.copy(pendingSeekPositionSec = null) }
        if (stopNative) nativePlayback?.stop()
    }

    private fun startAudioFor(
        track: TrackUi,
        allowCached: Boolean = true,
        start: NativeStart = NativeStart.PLAY,
        resumeMillis: Long = 0L,
    ) {
        recoveryAttempted = start == NativeStart.RECOVER
        failedPositionMillis = 0L
        localPath(track)?.let { localPath ->
            startLocalMediaPlayer(localPath, track)
            return
        }
        if (!canStream(track)) {
            stopAudio()
            return
        }
        nativePlayback?.let { session ->
            stopAudio(stopNative = false)
            session.play(track.id, requestSequence, start, resumeMillis)
            return
        }
        stopAudio()

        val request = requestSequence
        val targetId = track.id
        resolveJob = scope.launch {
            val cached = if (allowCached) streams.cached(targetId) else null
            val source = cached ?: streams.resolve(targetId)
            if (request != requestSequence) return@launch

            if (source == null) {
                _state.update { it.copy(isLoading = false, isPlaying = false) }
                return@launch
            }

            fun onPlaybackError() {
                if (request != requestSequence) return
                streams.invalidate(targetId)
                if (cached != null && _state.value.isLoading) {
                    startAudioFor(track, allowCached = false)
                } else {
                    stopAudio()
                    _state.update { it.copy(isLoading = false, isPlaying = false) }
                }
            }

            try {
                val player = MediaPlayer()
                mediaPlayer = player
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                val headers = if (source.userAgent.isNotBlank()) {
                    mapOf("User-Agent" to source.userAgent)
                } else {
                    emptyMap()
                }
                player.setDataSource(appContext, Uri.parse(source.url), headers)
                player.setOnPreparedListener { preparedPlayer ->
                    if (request != requestSequence || mediaPlayer !== preparedPlayer) {
                        return@setOnPreparedListener
                    }
                    try {
                        val duration = (preparedPlayer.duration / 1000)
                            .takeIf { it > 0 }
                            ?: source.durationSec.takeIf { it > 0 }
                            ?: track.durationSec
                        catalog.updateTrackDuration(track.id, duration)
                        isPrepared = true
                        applySpeedAndPitch(preparedPlayer)
                        applyDuckGain(preparedPlayer)
                        val resumeAtMs = if (resumeMillis > 0L) {
                            val maxResumeMs = if (duration > 1) (duration - 1) * 1000L else resumeMillis
                            resumeMillis.coerceAtMost(maxResumeMs)
                        } else {
                            0L
                        }
                        if (resumeAtMs > 0L) {
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    preparedPlayer.seekTo(resumeAtMs, MediaPlayer.SEEK_CLOSEST)
                                } else {
                                    preparedPlayer.seekTo(resumeAtMs.toInt())
                                }
                            }
                        }
                        preparedPlayer.start()
                        _state.update { prev ->
                            val current = prev.current ?: return@update prev
                            prev.copy(
                                current = current.copy(track = current.track.copy(durationSec = duration)),
                                isLoading = false,
                                isPlaying = true,
                                positionSec = (resumeAtMs / 1000L).toInt(),
                            )
                        }
                    } catch (error: IllegalStateException) {
                        Log.w(TAG, "No se pudo iniciar el audio de $targetId")
                        onPlaybackError()
                    }
                }
                player.setOnCompletionListener { completedPlayer ->
                    if (request != requestSequence || mediaPlayer !== completedPlayer) {
                        return@setOnCompletionListener
                    }
                    val currentPosMs = runCatching { completedPlayer.currentPosition.toLong() }
                        .getOrDefault(_state.value.positionSec * 1000L)
                    val knownDurationSec = _state.value.current?.track?.durationSec?.takeIf { it > 0 }
                        ?: runCatching { completedPlayer.duration / 1000 }.getOrDefault(0)
                    val prematureCutoff = knownDurationSec > PREMATURE_DURATION_MIN_SEC &&
                        currentPosMs in 1L until ((knownDurationSec - PREMATURE_TOLERANCE_SEC) * 1000L)
                    if (prematureCutoff) {
                        Log.w(
                            TAG,
                            "Corte prematuro de stream para $targetId en ${currentPosMs / 1000}s / ${knownDurationSec}s",
                        )
                        streams.invalidate(targetId)
                        if (!recoveryAttempted) {
                            _state.update {
                                it.copy(
                                    isLoading = true,
                                    isPlaying = false,
                                    positionSec = (currentPosMs / 1000L).toInt(),
                                    pendingSeekPositionSec = null,
                                )
                            }
                            startAudioFor(
                                track = track,
                                allowCached = false,
                                start = NativeStart.RECOVER,
                                resumeMillis = currentPosMs,
                            )
                        } else {
                            failedPositionMillis = currentPosMs
                            stopAudio()
                            _state.update {
                                it.copy(
                                    isLoading = false,
                                    isPlaying = false,
                                    positionSec = (currentPosMs / 1000L).toInt(),
                                )
                            }
                            _errors.tryEmit("La conexión de audio se interrumpió antes de terminar la pista.")
                        }
                        return@setOnCompletionListener
                    }
                    if (_state.value.repeatMode == RepeatModeUi.TRACK) {
                        runCatching {
                            completedPlayer.seekTo(0)
                            completedPlayer.start()
                        }.onSuccess {
                            _state.update { it.copy(positionSec = 0, isPlaying = true) }
                        }.onFailure { onPlaybackError() }
                    } else {
                        skipNext()
                    }
                }
                player.setOnSeekCompleteListener { preparedPlayer ->
                    if (request != requestSequence || mediaPlayer !== preparedPlayer) {
                        return@setOnSeekCompleteListener
                    }
                    val completed = mediaSeekInFlight ?: return@setOnSeekCompleteListener
                    mediaSeekInFlight = null
                    val target = pendingMediaSeekMillis ?: return@setOnSeekCompleteListener
                    if (target != completed) {
                        seekMediaPlayer(preparedPlayer, target)
                    } else {
                        pendingMediaSeekMillis = null
                        val position = runCatching { preparedPlayer.currentPosition / 1000 }
                            .getOrDefault((target / 1000L).toInt())
                        _state.update { it.copy(positionSec = position, pendingSeekPositionSec = null) }
                    }
                }
                player.setOnErrorListener { failedPlayer, what, extra ->
                    if (mediaPlayer === failedPlayer) {
                        Log.w(TAG, "Error de audio ($what, $extra) para $targetId")
                        onPlaybackError()
                    }
                    true
                }
                player.prepareAsync()
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo preparar el audio de $targetId")
                onPlaybackError()
            }
        }
    }

    private fun applyNativeUpdate(update: NativePlaybackUpdate) {
        if (update.request != requestSequence) return
        val track = _state.value.current?.track ?: return
        nativePaused = update.state == "paused"
        when (update.state) {
            "unavailable" -> {
                nativePlayback?.release()
                nativePlayback = null
                _state.update { it.startingTrack() }
                startAudioFor(track)
            }
            "finished" -> {
                if (_state.value.repeatMode == RepeatModeUi.TRACK) {
                    _state.update { it.copy(positionSec = 0).startingTrack() }
                    startAudioFor(track)
                } else {
                    advanceQueue(NativeStart.FOLLOW)
                }
            }
            "failed" -> {
                val position = update.failedPositionMillis
                val retry = !recoveryAttempted && position > 0 && state.value.isPlaying
                _state.update {
                    it.copy(
                        isLoading = retry,
                        isPlaying = false,
                        positionSec = (position / 1000).toInt(),
                        pendingSeekPositionSec = null,
                    )
                }
                if (retry) {
                    startAudioFor(track, start = NativeStart.RECOVER, resumeMillis = position)
                } else {
                    failedPositionMillis = position
                }
            }
            "idle" -> _state.update {
                it.copy(isLoading = false, isPlaying = false, pendingSeekPositionSec = null)
            }
            else -> _state.update { state ->
                val current = state.current ?: return@update state
                val duration = update.durationSec.takeIf { it > 0 } ?: current.track.durationSec
                if (duration > 0) catalog.updateTrackDuration(current.track.id, duration)
                val pending = state.pendingSeekPositionSec
                val seekSettled = update.seekRequest == seekRequestSequence &&
                    (update.seekStatus == "confirmed" || update.seekStatus == "failed")
                state.copy(
                    current = if (duration == current.track.durationSec) current else {
                        current.copy(track = current.track.copy(durationSec = duration))
                    },
                    isLoading = update.state == "loading" && pending == null,
                    isPlaying = when (update.state) {
                        "playing" -> true
                        "seeking" -> state.isPlaying
                        "loading" -> pending != null && state.isPlaying
                        else -> false
                    },
                    positionSec = update.positionSec,
                    pendingSeekPositionSec = if (seekSettled) null else pending,
                )
            }
        }
    }

    private fun applySpeedAndPitch(mp: MediaPlayer) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && isPrepared) {
            val settings = _state.value.audioSettings
            runCatching {
                val params = mp.playbackParams
                params.speed = settings.playbackSpeed.coerceIn(0.5f, 2.0f)
                params.pitch = if (settings.preservePitch) 1.0f else settings.playbackSpeed.coerceIn(0.5f, 2.0f)
                mp.playbackParams = params
            }.onFailure { error ->
                Log.w(TAG, "La salida de respaldo rechazó los parámetros de audio", error)
                _state.update { current ->
                    current.copy(
                        supportsPlaybackSpeed = false,
                        audioSettings = current.audioSettings.copy(playbackSpeed = 1f, preservePitch = true),
                    )
                }
                _errors.tryEmit("La salida de audio actual no permite cambiar velocidad ni tono.")
            }
        }
    }

    private suspend fun PaintCoreSdk.clearPendingQueue() {
        unstageRadio()
        val pending = snapshot().queue
        if (pending.isNotEmpty()) {
            stop()
            pending.forEach { removeQueued(it.id) }
        }
    }

    override fun playTrack(track: TrackUi, queueAfter: List<TrackUi>) {
        if (!requirePlayable(track)) return
        catalog.cacheTrack(track)
        val queue = queueAfter.filter(::isPlayable)
        queue.forEach(catalog::cacheTrack)

        if (sdk != null) {
            restoredPlayback = null
            val snapshot = _state.value
            if (isUsingSdkPlayer && snapshot.current?.track?.id == track.id && queue.isEmpty()) {
                togglePlayPause()
                return
            }
            switchingToTrackId = track.id
            clearRadio()
            runSdkCommand("playTrack", whenUnavailable = {
                switchingToTrackId = null
                playTrackLegacy(track, queue)
            }) { instance ->
                // Limpia siempre la cola previa para que no queden pistas de un álbum/playlist anterior.
                instance.clearPendingQueue()
                instance.playSource(track)
                queue.forEach { instance.enqueueSource(it) }
            }
            return
        }

        playTrackLegacy(track, queue)
    }

    private fun playTrackLegacy(track: TrackUi, queueAfter: List<TrackUi>) {
        val snapshot = _state.value
        if (snapshot.isLoading && snapshot.current?.track?.id == track.id) return
        if (nativePlayback != null && canStream(track) &&
            snapshot.current?.track?.id == track.id && queueAfter.isEmpty()
        ) {
            togglePlayPause()
            return
        }

        clearRadio()
        _state.update { prev ->
            val updatedPlayed = prev.current?.let { (prev.played + it) } ?: prev.played
            prev.copy(
                current = newEntry(track),
                played = updatedPlayed,
                upNext = queueAfter.map(::newEntry),
                positionSec = 0,
            ).startingTrack()
        }
        startAudioFor(track)
    }

    override fun playTracks(tracks: List<TrackUi>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        tracks.forEach(catalog::cacheTrack)
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val (selected, remainingRaw) = if (shuffle) {
            if (startIndex == 0) {
                val shuffled = tracks.shuffled()
                shuffled.first() to shuffled.drop(1)
            } else {
                val picked = tracks[safeIndex]
                val rest = tracks.filterIndexed { i, _ -> i != safeIndex }.shuffled()
                picked to rest
            }
        } else {
            tracks[safeIndex] to tracks.drop(safeIndex + 1)
        }
        if (!requirePlayable(selected)) return
        val remaining = remainingRaw.filter(::isPlayable)
        val queue = listOf(selected) + remaining

        if (sdk != null) {
            restoredPlayback = null
            switchingToTrackId = selected.id
            clearRadio()
            runSdkCommand("playTracks", whenUnavailable = {
                switchingToTrackId = null
                playTracksLegacy(queue, shuffle)
            }) { instance ->
                instance.clearPendingQueue()
                instance.setShuffle(shuffle)
                instance.playSource(selected)
                remaining.forEach { instance.enqueueSource(it) }
            }
            return
        }

        playTracksLegacy(queue, shuffle)
    }

    private fun playTracksLegacy(queue: List<TrackUi>, shuffle: Boolean) {
        clearRadio()
        val selected = queue.first()
        _state.update { prev ->
            prev.copy(
                current = newEntry(selected),
                played = emptyList(),
                upNext = queue.drop(1).map(::newEntry),
                positionSec = 0,
                shuffleEnabled = shuffle,
            ).startingTrack()
        }
        startAudioFor(selected)
    }

    private fun manualQueueAdded(tracks: List<TrackUi>) {
        val ids = tracks.mapTo(mutableSetOf()) { it.id }
        radioSeen.addAll(ids)
        _state.update { prev ->
            prev.copy(autoplayQueue = prev.autoplayQueue.filterNot { it.track.id in ids })
        }
        if (waitingForRadio) {
            waitingForRadio = false
            skipNext()
        }
    }

    override fun playNext(track: TrackUi) {
        if (!requirePlayable(track)) return
        catalog.cacheTrack(track)
        if (sdk != null) {
            runSdkCommand("playNext", whenUnavailable = { enqueueLegacy(track, next = true) }) { instance ->
                instance.unstageRadio()
                val snapshot = instance.snapshot()
                val queue = snapshot.upNext.ifEmpty { snapshot.queue }
                when {
                    snapshot.current == null && queue.isEmpty() -> instance.playSource(track)
                    localPath(track) != null -> {
                        val entry = instance.enqueueSource(track)
                        val updated = instance.snapshot()
                        val anchor = updated.queue.firstOrNull()
                        if (anchor != null && anchor.id != entry.id && updated.current?.id != entry.id) {
                            instance.moveQueued(entry.id, anchor.id)
                        }
                    }
                    canStream(track) -> instance.playNext(track.id)
                    else -> error("La fuente de audio dejó de estar disponible")
                }
            }
            return
        }

        enqueueLegacy(track, next = true)
    }

    override fun enqueue(track: TrackUi) {
        if (!requirePlayable(track)) return
        catalog.cacheTrack(track)
        if (sdk != null) {
            runSdkCommand("enqueue", whenUnavailable = { enqueueLegacy(track, next = false) }) { instance ->
                instance.unstageRadio()
                val snapshot = instance.snapshot()
                if (snapshot.current == null && snapshot.upNext.isEmpty() && snapshot.queue.isEmpty()) {
                    instance.playSource(track)
                } else {
                    instance.enqueueSource(track)
                }
            }
            return
        }

        enqueueLegacy(track, next = false)
    }

    private fun enqueueLegacy(track: TrackUi, next: Boolean) {
        var startedImmediately = false
        _state.update { prev ->
            if (prev.current == null) {
                startedImmediately = true
                prev.copy(current = newEntry(track), positionSec = 0).startingTrack()
            } else {
                val entry = newEntry(track)
                prev.copy(upNext = if (next) listOf(entry) + prev.upNext else prev.upNext + entry)
            }
        }
        if (startedImmediately) startAudioFor(track) else manualQueueAdded(listOf(track))
    }

    override fun enqueueAll(tracks: List<TrackUi>) {
        val queue = tracks.filter(::isPlayable)
        if (queue.isEmpty()) return
        queue.forEach(catalog::cacheTrack)
        if (sdk != null) {
            runSdkCommand("enqueueAll", whenUnavailable = { enqueueAllLegacy(queue) }) { instance ->
                instance.unstageRadio()
                val snapshot = instance.snapshot()
                if (snapshot.current == null && snapshot.upNext.isEmpty() && snapshot.queue.isEmpty()) {
                    instance.playSource(queue.first())
                    queue.drop(1).forEach { instance.enqueueSource(it) }
                } else {
                    queue.forEach { instance.enqueueSource(it) }
                }
            }
            return
        }

        enqueueAllLegacy(queue)
    }

    private fun enqueueAllLegacy(tracks: List<TrackUi>) {
        var startedTrack: TrackUi? = null
        _state.update { prev ->
            if (prev.current == null) {
                startedTrack = tracks.first()
                prev.copy(
                    current = newEntry(tracks.first()),
                    upNext = tracks.drop(1).map(::newEntry),
                    positionSec = 0,
                ).startingTrack()
            } else {
                prev.copy(upNext = prev.upNext + tracks.map(::newEntry))
            }
        }
        startedTrack?.let { startAudioFor(it) } ?: manualQueueAdded(tracks)
    }

    override fun togglePlayPause() {
        val snapshot = _state.value
        val current = snapshot.current?.track ?: return

        val restored = restoredPlayback
        if (restored != null) {
            restoredPlayback = null
            if (!requirePlayable(restored.track)) return
            val targetPosMs = restored.positionMs
            val queue = restored.upNext.filter(::isPlayable)
            if (isUsingSdkPlayer) {
                switchingToTrackId = restored.track.id
                clearRadio()
                runSdkCommand("resumeRestored", whenUnavailable = {
                    switchingToTrackId = null
                    playRestoredLegacy(restored.track, queue, targetPosMs)
                }) { instance ->
                    instance.clearPendingQueue()
                    instance.setRepeatMode(restored.repeatMode.toSdkRepeatMode())
                    instance.setShuffle(restored.shuffleEnabled)
                    instance.playSource(restored.track)
                    queue.forEach { instance.enqueueSource(it) }
                    if (targetPosMs >= 1_000L) {
                        runCatching { instance.seekMs(targetPosMs) }
                    }
                }
            } else {
                playRestoredLegacy(restored.track, queue, targetPosMs)
            }
            return
        }

        if (isUsingSdkPlayer) {
            val sdkState = sdk?.playbackState?.value?.state
            when (sdkState) {
                PlaybackState.Playing -> runSdkCommand("pause") {
                    it.pause()
                    persistPlaybackState()
                }
                PlaybackState.Paused -> runSdkCommand("resume") { it.resume() }
                PlaybackState.Loading, PlaybackState.Seeking -> stop()
                else -> if (requirePlayable(current)) {
                    runSdkCommand("playSource") { it.playSource(current, state.value.played) }
                }
            }
            return
        }

        if (snapshot.isLoading) {
            clearRadio()
            stopAudio()
            _state.update { it.copy(isLoading = false) }
            return
        }
        if (canStream(current) && localPath(current) == null && nativePlayback != null) {
            val session = nativePlayback ?: return
            if (snapshot.isPlaying) {
                session.pause()
            } else if (nativePaused) {
                session.resume()
            } else if (failedPositionMillis > 0L) {
                _state.update { it.startingTrack() }
                startAudioFor(current, start = NativeStart.RECOVER, resumeMillis = failedPositionMillis)
            } else {
                _state.update { it.startingTrack() }
                startAudioFor(current)
            }
            return
        }
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            runCatching {
                val playing = mp.isPlaying
                if (playing) mp.pause() else mp.start()
                !playing
            }.onSuccess { playing ->
                _state.update { it.copy(isPlaying = playing) }
            }
        } else if (requirePlayable(current)) {
            _state.update { it.startingTrack() }
            startAudioFor(current)
        }
    }

    private fun playRestoredLegacy(track: TrackUi, queue: List<TrackUi>, positionMs: Long) {
        clearRadio()
        _state.update { prev ->
            prev.copy(
                current = newEntry(track),
                upNext = queue.map(::newEntry),
                positionSec = (positionMs / 1000L).toInt().coerceAtLeast(0),
            ).startingTrack()
        }
        startAudioFor(track, resumeMillis = positionMs)
    }

    override fun stop() {
        restoredPlayback = null
        playbackStore.clear()
        clearRadio()
        if (isUsingSdkPlayer) {
            runSdkCommand("stop") { instance ->
                instance.unstageRadio()
                instance.stop()
                historyPrefix = emptyList()
                clearStoppedState()
            }
        } else {
            stopAudio()
            clearStoppedState()
        }
    }

    private fun clearStoppedState() {
        sleepTimer.set(null)
        _state.update { previous ->
            previous.copy(
                current = null,
                played = emptyList(),
                isPlaying = false,
                isLoading = false,
                positionSec = 0,
                pendingSeekPositionSec = null,
            )
        }
    }

    override fun skipNext() {
        if (isUsingSdkPlayer) {
            if (nativeAutoplayActive) {
                runSdkCommand("skip") { it.skip() }
                return
            }
            val snapshot = _state.value
            val seed = snapshot.radioSeed()
            if (snapshot.upNext.isEmpty() && seed != null) {
                advanceSdkRadio(snapshot.current?.entryId ?: return)
                return
            }
            runSdkCommand("skip") { it.skip() }
            return
        }
        advanceQueue(NativeStart.ADVANCE)
    }

    private fun advanceQueue(start: NativeStart) {
        val snapshot = state.value
        val seed = snapshot.radioSeed()
        if (snapshot.upNext.isEmpty() && seed != null && snapshot.autoplayQueue.isEmpty()) {
            if (waitingForRadio) return
            waitingForRadio = true
            stopAudio()
            _state.update { it.copy(isPlaying = false, isLoading = true, positionSec = 0) }
            loadRadio(seed)
            return
        }
        if (seed == null) clearRadio()
        var nextToPlay: TrackUi? = null
        _state.update { prev ->
            val current = prev.current ?: return@update prev
            val next = prev.upNext.firstOrNull()
            if (next != null) {
                nextToPlay = next.track
                val updatedQueue = if (prev.repeatMode == RepeatModeUi.QUEUE) {
                    prev.upNext.drop(1) + newEntry(current.track)
                } else {
                    prev.upNext.drop(1)
                }
                prev.copy(
                    current = next,
                    played = (prev.played + current),
                    upNext = updatedQueue,
                    positionSec = 0,
                ).startingTrack()
            } else if (seed != null) {
                val recommended = prev.autoplayQueue.first()
                nextToPlay = recommended.track
                prev.copy(
                    current = recommended,
                    autoplayQueue = prev.autoplayQueue.drop(1),
                    played = (prev.played + current),
                    positionSec = 0,
                ).startingTrack()
            } else if (prev.repeatMode == RepeatModeUi.QUEUE) {
                nextToPlay = current.track
                prev.copy(positionSec = 0).startingTrack()
            } else {
                prev.copy(isLoading = false, isPlaying = false, positionSec = 0)
            }
        }
        val next = nextToPlay
        if (next != null) startAudioFor(next, start = start) else stopAudio()
    }

    override fun skipPrevious() {
        val snapshot = _state.value
        if (isUsingSdkPlayer) {
            if (snapshot.positionSec > 3 || snapshot.played.isEmpty()) {
                seekToMillis(0L)
            } else {
                playQueueEntry(snapshot.played.last().entryId)
            }
            return
        }

        val current = snapshot.current ?: return
        if (snapshot.positionSec > 3 || snapshot.played.isEmpty()) {
            seekTo(0)
            return
        }

        val previous = snapshot.played.last()
        _state.update {
            it.copy(
                current = previous,
                played = it.played.dropLast(1),
                upNext = listOf(current) + it.upNext,
                positionSec = 0,
            ).startingTrack()
        }
        startAudioFor(previous.track)
    }

    override fun seekTo(seconds: Int) {
        val durationSec = _state.value.current?.track?.durationSec?.coerceAtLeast(0) ?: return
        seekToMillis(seconds.coerceIn(0, durationSec) * 1000L)
    }

    override fun seekToMillis(positionMillis: Long) {
        val snapshot = _state.value
        val current = snapshot.current ?: return
        val track = current.track
        if (snapshot.isLoading) return
        val targetMillis = positionMillis.coerceIn(0L, Int.MAX_VALUE * 1000L)
        val targetSec = (targetMillis / 1000L).toInt()

        if (isUsingSdkPlayer) {
            _state.update { it.copy(pendingSeekPositionSec = targetSec) }
            // El SDK serializa cada llamada. No esperar al lote completo de una playlist.
            val entryId = current.entryId
            val request = ++seekRequestSequence
            scope.launch {
                val instance = sdk ?: return@launch
                try {
                    val native = instance.snapshot()
                    if (request == seekRequestSequence && native.current?.id == entryId &&
                        state.value.current?.entryId == entryId
                    ) {
                        val end = native.durationMs?.takeIf { it > 0L }
                        instance.seekMs(if (end == null) targetMillis else targetMillis.coerceAtMost(end - 1))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: PaintCoreException) {
                    Log.w(TAG, "No se pudo adelantar la pista: ${error.code}")
                    if (request == seekRequestSequence) _state.update { it.copy(pendingSeekPositionSec = null) }
                }
            }
            return
        }

        val isLocal = localPath(track) != null
        if (!canStream(track) && !isLocal) {
            _state.update { it.copy(positionSec = targetSec.coerceAtMost(track.durationSec.coerceAtLeast(0))) }
            return
        }
        if (!isLocal) {
            nativePlayback?.let { session ->
                if (!snapshot.isPlaying && !nativePaused && snapshot.pendingSeekPositionSec == null) return
                val request = ++seekRequestSequence
                _state.update { it.copy(pendingSeekPositionSec = targetSec) }
                session.seek(targetMillis, request)
                return
            }
        }
        val player = mediaPlayer?.takeIf { isPrepared } ?: return
        val mediaDurationMillis = runCatching { player.duration }.getOrNull()
            ?.takeIf { it > 0 } ?: Int.MAX_VALUE
        val mediaTargetMillis = targetMillis.coerceAtMost(mediaDurationMillis.toLong())
        pendingMediaSeekMillis = mediaTargetMillis
        _state.update { it.copy(pendingSeekPositionSec = (mediaTargetMillis / 1000L).toInt()) }
        if (mediaSeekInFlight == null) seekMediaPlayer(player, mediaTargetMillis)
    }

    private fun seekMediaPlayer(player: MediaPlayer, targetMillis: Long) {
        mediaSeekInFlight = targetMillis
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                player.seekTo(targetMillis, MediaPlayer.SEEK_CLOSEST)
            } else {
                player.seekTo(targetMillis.toInt())
            }
        }.onFailure {
            mediaSeekInFlight = null
            pendingMediaSeekMillis = null
            _state.update { it.copy(pendingSeekPositionSec = null) }
        }
    }

    override fun cycleRepeatMode() {
        setRepeatMode(
            when (state.value.repeatMode) {
                RepeatModeUi.OFF -> RepeatModeUi.QUEUE
                RepeatModeUi.QUEUE -> RepeatModeUi.TRACK
                RepeatModeUi.TRACK -> RepeatModeUi.OFF
            },
        )
    }

    override fun setRepeatMode(mode: RepeatModeUi) {
        if (mode != RepeatModeUi.OFF) disableRadio()
        _state.update { it.copy(repeatMode = mode) }
        if (isUsingSdkPlayer) {
            runSdkCommand("setRepeatMode") { it.setRepeatMode(mode.toSdkRepeatMode()) }
            runSdkCommand("setAutoplay") { it.setAutoplay(state.value.autoplayEnabled && mode == RepeatModeUi.OFF) }
        }
    }

    override fun toggleShuffle() {
        val nextEnabled = !state.value.shuffleEnabled
        if (isUsingSdkPlayer) {
            runSdkCommand("setShuffle") { it.setShuffle(nextEnabled) }
            return
        }
        _state.update { prev ->
            prev.copy(
                shuffleEnabled = nextEnabled,
                upNext = if (nextEnabled) prev.upNext.shuffled() else prev.upNext,
            )
        }
    }

    override fun setAutoplay(enabled: Boolean) {
        if (!enabled) disableRadio()
        _state.update { it.copy(autoplayEnabled = enabled) }
        if (isUsingSdkPlayer) {
            runSdkCommand("setAutoplay") { it.setAutoplay(enabled && state.value.repeatMode == RepeatModeUi.OFF) }
        }
    }

    override fun setRadioMix(mixId: String?) {
        if (!isUsingSdkPlayer) return
        val normalized = mixId?.trim()?.takeIf { it.isNotEmpty() }
        runSdkCommand("setRadioMix") { it.setRadioMix(normalized) }
    }

    private fun disableRadio() {
        if (waitingForRadio) endQueue() else clearRadio()
    }

    override fun removeFromQueue(entryId: Long) {
        if (isUsingSdkPlayer && entryId >= 0) {
            runSdkCommand("removeQueued") { it.removeQueued(entryId) }
            return
        }
        _state.update { prev ->
            prev.copy(
                upNext = prev.upNext.filterNot { it.entryId == entryId },
                autoplayQueue = prev.autoplayQueue.filterNot { it.entryId == entryId },
            )
        }
    }

    override fun moveQueueItem(entryId: Long, moveUp: Boolean) {
        val list = state.value.upNext
        val idx = list.indexOfFirst { it.entryId == entryId }
        if (idx == -1) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in list.indices) return

        if (isUsingSdkPlayer) {
            val beforeEntryId = if (moveUp) {
                list[targetIdx].entryId
            } else {
                list.getOrNull(targetIdx + 1)?.entryId
            }
            runSdkCommand("moveQueued") { it.moveQueued(entryId, beforeEntryId) }
            return
        }

        _state.update { prev ->
            val mutable = prev.upNext.toMutableList()
            val currentIdx = mutable.indexOfFirst { it.entryId == entryId }
            if (currentIdx == -1) return@update prev
            val destIdx = if (moveUp) currentIdx - 1 else currentIdx + 1
            if (destIdx !in mutable.indices) return@update prev
            val item = mutable.removeAt(currentIdx)
            mutable.add(destIdx, item)
            prev.copy(upNext = mutable)
        }
    }

    /**
     * `PaintCoreSdk` aún no expone `playQueued(entryId)`. Se conserva la selección de una
     * entrada específica promoviéndola al frente de la cola y ejecutando `skip()`.
     */
    override fun playQueueEntry(entryId: Long) {
        val playback = state.value
        val previousIndex = playback.played.indexOfFirst { it.entryId == entryId }
        if (previousIndex >= 0) {
            val selected = playback.played[previousIndex]
            val before = playback.played.take(previousIndex)
            val following = playback.played.drop(previousIndex + 1) + listOfNotNull(playback.current) + playback.upNext
            if (isUsingSdkPlayer) {
                runSdkCommand("playPreviousEntry") { instance ->
                    instance.unstageRadio()
                    val snapshot = instance.snapshot()
                    if (snapshot.current != null && snapshot.current?.id != playback.current?.entryId) {
                        return@runSdkCommand
                    }
                    if (snapshot.played.any { it.id == entryId }) {
                        // previous() conserva las pistas desplazadas en upNext.
                        var cursor = snapshot
                        while (cursor.current?.id != entryId && cursor.played.any { it.id == entryId }) {
                            instance.previous()
                            val next = instance.snapshot()
                            if (next.current?.id == cursor.current?.id) break
                            cursor = next
                        }
                        if (cursor.state == PlaybackState.Paused) instance.resume()
                    } else {
                        // La entrada pertenece a una sesión anterior de la radio.
                        instance.playSource(selected.track, before)
                        val anchor = instance.snapshot().queue.firstOrNull()?.id
                        val pendingIds = snapshot.queue.mapTo(mutableSetOf()) { it.id }
                        following.filterNot { it.entryId in pendingIds }.forEach { item ->
                            val restored = instance.enqueueSource(item.track)
                            if (anchor != null) instance.moveQueued(restored.id, anchor)
                        }
                    }
                }
            } else {
                _state.update {
                    it.copy(current = selected, played = before, upNext = following, positionSec = 0).startingTrack()
                }
                startAudioFor(selected.track)
            }
            return
        }
        if (isUsingSdkPlayer) {
            if (entryId < 0) {
                playSdkRadio(entryId)
                return
            }
            if (nativeAutoplayActive) {
                val autoplayTarget = state.value.autoplayQueue.firstOrNull { it.entryId == entryId }
                if (autoplayTarget != null) {
                    runSdkCommand("playAutoplayEntry") { it.playById(autoplayTarget.track.id) }
                    return
                }
            }
            val list = state.value.upNext
            val target = list.firstOrNull { it.entryId == entryId } ?: return
            val firstId = list.firstOrNull()?.entryId
            runSdkCommand("playQueueEntry") { instance ->
                if (firstId != null && firstId != target.entryId) {
                    instance.moveQueued(target.entryId, firstId)
                }
                instance.skip()
            }
            return
        }

        val radioIndex = state.value.autoplayQueue.indexOfFirst { it.entryId == entryId }
        if (radioIndex >= 0) {
            val selected = state.value.autoplayQueue[radioIndex]
            _state.update { prev ->
                prev.copy(
                    current = selected,
                    played = prev.played + listOfNotNull(prev.current) + prev.autoplayQueue.take(radioIndex),
                    autoplayQueue = prev.autoplayQueue.drop(radioIndex + 1),
                    positionSec = 0,
                ).startingTrack()
            }
            startAudioFor(selected.track, start = NativeStart.ADVANCE)
            return
        }
        if (state.value.upNext.none { it.entryId == entryId }) return
        var chosenTrack: TrackUi? = null
        _state.update { prev ->
            val idx = prev.upNext.indexOfFirst { it.entryId == entryId }
            if (idx == -1) return@update prev
            val chosen = prev.upNext[idx]
            chosenTrack = chosen.track
            val remaining = prev.upNext.drop(idx + 1)
            val updatedPlayed = prev.current?.let { (prev.played + it) } ?: prev.played
            prev.copy(
                current = chosen,
                played = updatedPlayed + prev.upNext.take(idx),
                upNext = remaining,
                positionSec = 0,
            ).startingTrack()
        }
        chosenTrack?.let { startAudioFor(it, start = NativeStart.ADVANCE) }
    }

    override fun updateEqualizer(equalizer: EqualizerUi) {
        when (equalizer) {
            EqualizerUi() -> setEqualizerPreset(EqualizerPresetUi.Flat)
            EqualizerUi(6f, 0f, 2f) -> setEqualizerPreset(EqualizerPresetUi.BassBoost)
            EqualizerUi(-2f, 5f, 3f) -> setEqualizerPreset(EqualizerPresetUi.Vocal)
            EqualizerUi(5f, -1f, 4f) -> setEqualizerPreset(EqualizerPresetUi.Electronic)
        }
    }

    override fun setEqualizerPreset(preset: EqualizerPresetUi) {
        if (isUsingSdkPlayer && preset != EqualizerPresetUi.Custom) {
            runSdkCommand("setEqualizerPreset") { it.setEqualizerPreset(EqualizerPreset.valueOf(preset.name)) }
        }
    }

    override fun refreshVolume() {
        val volume = mediaVolume?.read() ?: return
        if (_state.value.audioSettings.volume == volume) return
        _state.update { it.copy(audioSettings = it.audioSettings.copy(volume = volume)) }
    }

    override fun showVolumePanel() {
        val control = mediaVolume ?: return
        try {
            control.showPanel()
        } catch (_: SecurityException) {
            _errors.tryEmit("Android no permite abrir el control de volumen multimedia en este momento.")
        }
    }

    /**
     * Atenúa o restaura la ganancia interna del reproductor (p. ej. al recibir
     * notificaciones con `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`) sin alterar el
     * volumen global `STREAM_MUSIC`.
     */
    fun setDucked(ducked: Boolean) {
        if (isDucked == ducked) return
        val wasDucked = isDucked
        isDucked = ducked

        val wasRamping = duckJob?.isActive == true
        if (ducked && !wasDucked && !wasRamping) {
            val currentSdkVolume = sdk?.playbackState?.value?.volume
                ?.takeIf { it.isFinite() && it > 0.0 && it <= 1.0 }
            duckBaseVolume = currentSdkVolume ?: 1.0
            currentDuckGain = duckBaseVolume
        }

        val targetGain = if (ducked) duckBaseVolume * DUCK_FACTOR else duckBaseVolume
        val targetMediaGain = (if (ducked) DUCK_FACTOR else 1.0).toFloat()
        val steps = if (ducked) DUCK_DOWN_STEPS else DUCK_UP_STEPS
        val stepDelayMs = if (ducked) DUCK_DOWN_STEP_MS else DUCK_UP_STEP_MS

        duckJob?.cancel()

        if (isUsingSdkPlayer) {
            val startGain = currentDuckGain.coerceIn(0.0, 1.0)
            duckJob = scope.launch {
                for (step in 1..steps) {
                    val gain = if (step == steps) {
                        targetGain
                    } else {
                        startGain + (targetGain - startGain) * (step.toDouble() / steps)
                    }.coerceIn(0.0, 1.0)
                    val instance = sdk ?: break
                    try {
                        // Solo se retiene sdkCommands durante la escritura instantánea, nunca en el delay.
                        sdkCommands.withLock { instance.setVolume(gain) }
                        currentDuckGain = gain
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "No se pudo ajustar ganancia temporal (ducking=$ducked)", error)
                        break
                    }
                    if (step < steps) delay(stepDelayMs)
                }
            }
            return
        }

        val startMediaGain = currentDuckGain.toFloat().coerceIn(0f, 1f)
        if (mediaPlayer != null) {
            duckJob = scope.launch {
                for (step in 1..steps) {
                    val gain = if (step == steps) {
                        targetMediaGain
                    } else {
                        startMediaGain + (targetMediaGain - startMediaGain) * (step.toFloat() / steps)
                    }.coerceIn(0f, 1f)
                    val player = mediaPlayer ?: break
                    runCatching { player.setVolume(gain, gain) }
                    currentDuckGain = gain.toDouble()
                    if (step < steps) delay(stepDelayMs)
                }
            }
        } else {
            currentDuckGain = targetGain.coerceIn(0.0, 1.0)
        }
    }

    private fun applyDuckGain(player: MediaPlayer) {
        val gain = (if (isDucked) DUCK_FACTOR else 1.0).toFloat()
        runCatching { player.setVolume(gain, gain) }
    }

    override fun setCrossfadeMillis(durationMillis: Long) {
        if (isUsingSdkPlayer) {
            runSdkCommand("setCrossfadeMs") { it.setCrossfadeMs(durationMillis.coerceIn(0L, 12_000L)) }
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        if (isUsingSdkPlayer) {
            runSdkCommand("setPlaybackSpeed") { it.setPlaybackSpeed(clamped.toDouble()) }
        } else if (_state.value.supportsPlaybackSpeed) {
            _state.update { prev ->
                prev.copy(audioSettings = prev.audioSettings.copy(playbackSpeed = clamped))
            }
            mediaPlayer?.let(::applySpeedAndPitch)
        }
    }

    override fun setPreservePitch(enabled: Boolean) {
        if (isUsingSdkPlayer) {
            runSdkCommand("setPreservePitch") { it.setPreservePitch(enabled) }
        } else if (_state.value.supportsPlaybackSpeed) {
            _state.update { prev ->
                prev.copy(audioSettings = prev.audioSettings.copy(preservePitch = enabled))
            }
            mediaPlayer?.let(::applySpeedAndPitch)
        }
    }

    override fun setPitchSemitones(semitones: Int) {
        val clamped = semitones.coerceIn(-12, 12)
        if (isUsingSdkPlayer) {
            _state.update { prev ->
                prev.copy(audioSettings = prev.audioSettings.copy(pitchSemitones = clamped))
            }
            runSdkCommand("setPitchSemitones") { it.setPitchSemitones(clamped) }
        }
    }

    override fun setSponsorBlockEnabled(enabled: Boolean) {
        sponsorBlockEnabled = enabled
        if (!enabled) {
            sponsorBlockJob?.cancel()
            sponsorBlockJob = null
            sponsorBlockRequestedFor = null
            lastSegmentSkipElapsedMs = 0L
            _state.update { prev ->
                prev.copy(
                    skipSegments = emptyList(),
                    audioSettings = prev.audioSettings.copy(sponsorBlockEnabled = false),
                )
            }
            return
        }
        val instance = sdk
        val currentVideoId = _state.value.current?.track?.id
        val streamDurationSec = instance?.playbackState?.value?.durationMs
            ?.takeIf { it > 0L }?.div(1000.0) ?: 0.0
        val normalized = if (streamDurationSec > 0.0) {
            buildNormalizedSkipSegments(activeSkipSegments, streamDurationSec)
        } else {
            emptyList()
        }
        _state.update { prev ->
            prev.copy(
                skipSegments = normalized,
                audioSettings = prev.audioSettings.copy(sponsorBlockEnabled = true),
            )
        }
        if (instance != null && currentVideoId != null && !offlineMode() && isYoutubeVideoId(currentVideoId)) {
            launchSponsorBlockFetch(instance, currentVideoId)
        }
    }

    override fun setNormalization(enabled: Boolean) {
        if (isUsingSdkPlayer) {
            runSdkCommand("setNormalization") { it.setNormalization(enabled) }
        }
    }

    override fun setSleepTimer(minutes: Int?) = sleepTimer.set(minutes)

    private fun pauseForSleepTimer() {
        pendingRadioEntry = null
        waitingForRadio = false
        if (isUsingSdkPlayer) {
            // La pausa explícita también cubre la carga y los saltos en curso.
            runSdkCommand("sleepTimer") { it.pause() }
            return
        }

        val snapshot = state.value
        val player = mediaPlayer
        when {
            snapshot.isLoading -> {
                // Invalida onPrepared y cualquier resolución de audio pendiente.
                stopAudio()
                _state.update { it.copy(isPlaying = false, isLoading = false) }
            }
            player != null && isPrepared -> {
                runCatching { player.pause() }.onFailure { stopAudio() }
                _state.update { it.copy(isPlaying = false) }
            }
            snapshot.isPlaying -> nativePlayback?.pause()
        }
    }

    override fun tickOneSecond() {
        if (isUsingSdkPlayer) return

        val snapshot = _state.value
        if (!snapshot.isPlaying) return
        val current = snapshot.current ?: return

        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            val realPosSec = runCatching { mp.currentPosition / 1000 }.getOrNull() ?: snapshot.positionSec
            _state.update { it.copy(positionSec = realPosSec.coerceIn(0, current.track.durationSec)) }
            return
        }

        if (canStream(current.track)) return

        val nextSec = snapshot.positionSec + 1
        if (nextSec >= current.track.durationSec) {
            if (snapshot.repeatMode == RepeatModeUi.TRACK) {
                _state.update { it.copy(positionSec = 0) }
            } else {
                skipNext()
            }
        } else {
            _state.update { it.copy(positionSec = nextSec) }
        }
    }

    fun release() {
        stopAudio()
        nativePlayback?.release()
        nativePlayback = null
        scope.cancel()
    }

    companion object {
        private const val TAG = "PaintCorePlayer"
        private const val PREMATURE_DURATION_MIN_SEC = 10
        private const val PREMATURE_TOLERANCE_SEC = 5
        private const val SKIP_SETTLE_MS = 1_500L
        private const val LOADING_WATCHDOG_MS = 18_000L
        private const val DUCK_FACTOR = 0.25
        private const val DUCK_DOWN_STEPS = 4
        private const val DUCK_DOWN_STEP_MS = 25L
        private const val DUCK_UP_STEPS = 6
        private const val DUCK_UP_STEP_MS = 40L
    }
}

private fun StreamQualityInfo.toUiQuality(): StreamQualityUi {
    val label = buildString {
        append(codec)
        if (kbps != null && kbps > 0) {
            append(" · ")
            append(kbps)
            append(" kbps")
        } else if (origin == "downloaded") {
            append(" · Local")
        }
    }
    return StreamQualityUi(
        label = label,
        codec = codec,
        kbps = kbps,
        sampleRate = sampleRate,
        itag = itag,
        origin = origin,
    )
}

private fun systemMediaVolume(context: Context): MediaVolumeControl? {
    val audio = context.getSystemService(AudioManager::class.java) ?: return null
    if (audio.isVolumeFixed) return null
    val stream = AudioManager.STREAM_MUSIC
    val minimum = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(stream) else 0
    val maximum = audio.getStreamMaxVolume(stream)
    if (maximum <= minimum) return null
    return MediaVolumeControl(
        minimum = minimum,
        maximum = maximum,
        readIndex = { audio.getStreamVolume(stream) },
        showPanel = {
            audio.adjustStreamVolume(stream, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        },
    )
}

private fun RepeatMode.toUiRepeatMode(): RepeatModeUi = when (this) {
    RepeatMode.Off -> RepeatModeUi.OFF
    RepeatMode.Track -> RepeatModeUi.TRACK
    RepeatMode.Queue -> RepeatModeUi.QUEUE
}

private fun RepeatModeUi.toSdkRepeatMode(): RepeatMode = when (this) {
    RepeatModeUi.OFF -> RepeatMode.Off
    RepeatModeUi.TRACK -> RepeatMode.Track
    RepeatModeUi.QUEUE -> RepeatMode.Queue
}

