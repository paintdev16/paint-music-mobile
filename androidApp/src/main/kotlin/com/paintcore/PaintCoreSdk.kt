package com.paintcore

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Exception raised when the native SDK reports an error. */
class PaintCoreException(
    val code: String,
    override val message: String,
) : RuntimeException("$code: $message")

/**
 * Coroutine-based Kotlin SDK for the shared Rust player and catalog.
 *
 * JNI calls run on the I/O dispatcher. Call [close] when the owning
 * ViewModel or playback service is done with this SDK.
 */
class PaintCoreSdk(
    private val baseUrl: String = "https://music.youtube.com",
    private val clientVersion: String = "1.20250101.01.00",
    private val language: String = "es",
    private val region: String = "PE",
) {
    private val nativeAccess = ReentrantReadWriteLock()
    private val initialization = Any()
    private var handle = 0L
    private var closed = false

    private val playerAccess = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val observationWake = Channel<Unit>(Channel.CONFLATED)
    private var observer: Job? = null

    private val mutableState = MutableStateFlow<PlaybackSnapshot?>(null)
    private val mutableEvents = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 64)

    /** Null until an open player publishes its first snapshot, and after closing. */
    val playbackState = mutableState.asStateFlow()

    /** Events published to current collectors, with no replay after collection restarts. */
    val playbackEvents = mutableEvents.asSharedFlow()

    // Native handles are raw pointers. Destruction needs exclusive access until all calls return.
    private fun <T> native(request: (Long) -> T): T = nativeAccess.read {
        if (closed) throw PaintCoreException("closed", "el SDK ya está cerrado")
        val current = synchronized(initialization) {
            if (handle == 0L) {
                handle = NativeBridge.nativeCreate(baseUrl, clientVersion, language, region)
                if (handle == 0L) throw PaintCoreException("init", "no se pudo inicializar paint-core")
            }
            handle
        }
        request(current)
    }

    private suspend fun <T> catalog(parse: (JSONObject) -> T, request: (Long) -> String): T =
        withContext(Dispatchers.IO) {
            PaintCoreJson.decode(native(request), parse)
        }

    private suspend fun <T> player(parse: (JSONObject) -> T, request: (Long) -> String): T =
        withContext(Dispatchers.IO) {
            playerAccess.withLock {
                PaintCoreJson.decode(native(request), parse).also { observationWake.trySend(Unit) }
            }
        }

    private suspend fun command(request: (Long) -> String): Unit = player({ Unit }, request)

    private suspend fun changePlayer(observe: Boolean, request: (Long) -> String) {
        playerAccess.withLock {
            withContext(Dispatchers.IO + NonCancellable) {
                val wasObserving = observer?.isActive == true
                stopObservation()
                try {
                    PaintCoreJson.data(native(request))
                } catch (error: PaintCoreException) {
                    if (wasObserving) startObservation()
                    throw error
                }
                mutableState.value = null
                if (observe) startObservation()
            }
        }
    }

    private fun startObservation() {
        observer = scope.launch {
            try {
                var fastPolls = 0
                while (isActive) {
                    val (snapshot, events) = native { id ->
                        Pair(
                            PaintCoreJson.decode(NativeBridge.nativeSnapshot(id), PaintCoreJson::snapshot),
                            PaintCoreJson.decode(NativeBridge.nativePollEvents(id), PaintCoreJson::events),
                        )
                    }
                    mutableState.value = snapshot
                    for (event in events) mutableEvents.emit(event)
                    val interval = if (fastPolls > 0) 25L else 100L
                    if (withTimeoutOrNull(interval) { observationWake.receive() } != null) {
                        fastPolls = 16
                    } else if (fastPolls > 0) {
                        fastPolls--
                    }
                }
            } catch (error: PaintCoreException) {
                mutableState.value = null
                mutableEvents.emit(PlaybackEvent.ObservationFailed(error))
            }
        }
    }

    private suspend fun stopObservation() {
        observer?.cancelAndJoin()
        observer = null
    }

    suspend fun openPlayer() = changePlayer(observe = true, request = NativeBridge::nativeOpenPlayer)

    suspend fun openOfflinePlayer(directory: String, maxBytes: Long) =
        changePlayer(observe = true) { NativeBridge.nativeOpenOfflinePlayer(it, directory, maxBytes) }

    suspend fun closePlayer() = changePlayer(observe = false, request = NativeBridge::nativeClosePlayer)

    suspend fun searchSongs(query: String) =
        catalog(PaintCoreJson::songSearch) { NativeBridge.nativeSearchSongs(it, query) }

    suspend fun searchCatalog(query: String, category: SearchCategory = SearchCategory.All) =
        catalog(PaintCoreJson::catalogSearch) { NativeBridge.nativeSearchCatalog(it, query, category.wireValue) }

    suspend fun searchSuggestions(prefix: String) =
        catalog(PaintCoreJson::suggestions) { NativeBridge.nativeSearchSuggestions(it, prefix) }

    suspend fun publicHomeFeed() =
        catalog(PaintCoreJson::publicHomeFeed, NativeBridge::nativePublicHomeFeed)

    suspend fun publicHomeFeedRich() =
        catalog(PaintCoreJson::richHomeFeed, NativeBridge::nativePublicHomeFeedRich)

    suspend fun album(browseId: String) =
        catalog(PaintCoreJson::album) { NativeBridge.nativeAlbum(it, browseId) }

    suspend fun artist(browseId: String) =
        catalog(PaintCoreJson::artist) { NativeBridge.nativeArtist(it, browseId) }

    suspend fun playlist(playlistId: String) =
        catalog(PaintCoreJson::playlist) { NativeBridge.nativePlaylist(it, playlistId) }

    suspend fun nextPlaylistPage(continuation: PlaylistContinuation) =
        catalog(PaintCoreJson::playlistPage) { NativeBridge.nativeNextPlaylistPage(it, continuation.token) }

    suspend fun playLocalFile(path: String, videoId: String, title: String, artist: String = "") =
        player(PaintCoreJson::entry) { NativeBridge.nativePlayLocalFile(it, path, videoId, title, artist) }

    suspend fun enqueueLocalFile(path: String, videoId: String, title: String, artist: String = "") =
        player(PaintCoreJson::entry) { NativeBridge.nativeEnqueueLocalFile(it, path, videoId, title, artist) }

    suspend fun playById(videoId: String) =
        player(PaintCoreJson::entry) { NativeBridge.nativePlayById(it, videoId) }

    suspend fun enqueue(videoId: String) =
        player(PaintCoreJson::entry) { NativeBridge.nativeEnqueue(it, videoId) }

    suspend fun playNext(videoId: String) =
        player(PaintCoreJson::entry) { NativeBridge.nativePlayNext(it, videoId) }

    suspend fun removeQueued(entryId: Long) =
        command { NativeBridge.nativeRemoveQueued(it, entryId) }

    suspend fun moveQueued(entryId: Long, beforeEntryId: Long? = null) =
        command { NativeBridge.nativeMoveQueued(it, entryId, beforeEntryId ?: -1L) }

    suspend fun pause() =
        command(NativeBridge::nativePause)

    suspend fun resume() =
        command(NativeBridge::nativeResume)

    suspend fun stop() =
        command(NativeBridge::nativeStop)

    suspend fun skip() =
        command(NativeBridge::nativeSkip)

    suspend fun previous() =
        command(NativeBridge::nativePrevious)

    suspend fun seekMs(positionMs: Long) =
        command { NativeBridge.nativeSeekMs(it, positionMs) }

    suspend fun setVolume(volume: Double) =
        command { NativeBridge.nativeSetVolume(it, volume) }

    suspend fun setRepeatMode(mode: RepeatMode) =
        command { NativeBridge.nativeSetRepeatMode(it, mode.wireValue) }

    suspend fun setShuffle(enabled: Boolean) =
        command { NativeBridge.nativeSetShuffle(it, enabled) }

    suspend fun setAutoplay(enabled: Boolean) =
        command { NativeBridge.nativeSetAutoplay(it, enabled) }

    suspend fun setRadioMix(mixId: String?) =
        command { NativeBridge.nativeSetRadioMix(it, mixId ?: "") }

    fun configureJscCacheDir(directory: String) {
        NativeBridge.nativeConfigureJscCacheDir(directory)
    }

    fun configureAudioCache(directory: String, enabled: Boolean, maxBytes: Long) {
        NativeBridge.nativeConfigureAudioCache(directory, enabled, maxBytes)
    }

    fun configureNetwork(proxyMode: String = "system", proxyUrl: String? = null, dohProvider: String = "off") {
        NativeBridge.nativeConfigureNetwork(proxyMode, proxyUrl ?: "", dohProvider)
    }

    fun resetNetworkClients() {
        runCatching { NativeBridge.nativeResetNetworkClients() }
    }

    fun configureUserSources(enabled: Boolean, sources: List<UserSourceEntry>) {
        val array = org.json.JSONArray()
        for (source in sources) {
            array.put(
                org.json.JSONObject()
                    .put("id", source.id)
                    .put("name", source.name)
                    .put("url", source.url)
                    .put("enabled", source.enabled)
                    .put("allow_downloads", source.allowDownloads),
            )
        }
        PaintCoreJson.data(NativeBridge.nativeConfigureUserSources(enabled, array.toString()))
    }

    suspend fun probeUserSource(url: String): UserSourceSummary = withContext(Dispatchers.IO) {
        PaintCoreJson.decode(NativeBridge.nativeProbeUserSource(url), PaintCoreJson::userSourceSummary)
    }

    suspend fun takeRotatedCookie(): String? = withContext(Dispatchers.IO) {
        val raw = native(NativeBridge::nativeTakeRotatedCookie)
        val obj = org.json.JSONObject(raw)
        if (!obj.optBoolean("ok")) return@withContext null
        val data = obj.optJSONObject("data") ?: return@withContext null
        if (data.isNull("cookie")) null else data.optString("cookie").takeIf { it.isNotBlank() }
    }

    suspend fun setPlaybackSpeed(speed: Double) =
        command { NativeBridge.nativeSetPlaybackSpeed(it, speed) }

    suspend fun setPreservePitch(enabled: Boolean) =
        command { NativeBridge.nativeSetPreservePitch(it, enabled) }

    suspend fun setPitchSemitones(semitones: Int) =
        command { NativeBridge.nativeSetPitchSemitones(it, semitones.coerceIn(-12, 12)) }

    suspend fun sponsorBlockSegments(videoId: String): List<SponsorBlockSegment> =
        withContext(Dispatchers.IO) {
            PaintCoreJson.decode(
                NativeBridge.nativeSponsorBlockSegments(videoId),
                PaintCoreJson::sponsorBlockSegments,
            )
        }

    suspend fun watchInfo(videoId: String): WatchInfoModel =
        withContext(Dispatchers.IO) {
            PaintCoreJson.decode(
                NativeBridge.nativeWatchInfo(videoId),
                PaintCoreJson::watchInfo,
            )
        }

    suspend fun setNormalization(enabled: Boolean) =
        command { NativeBridge.nativeSetNormalization(it, enabled) }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        if (preset == EqualizerPreset.Custom) {
            throw PaintCoreException("invalid_arg", "Custom identifica una curva de ecualización personalizada")
        }
        command { NativeBridge.nativeSetEqualizerPreset(it, preset.wireValue) }
    }

    suspend fun setCrossfadeMs(durationMs: Long) =
        command { NativeBridge.nativeSetCrossfadeMs(it, durationMs) }

    suspend fun snapshot() =
        player(PaintCoreJson::snapshot, NativeBridge::nativeSnapshot)

    // --- Authenticated Session & Account Endpoints ---

    suspend fun activateSession(
        accountId: String,
        cookie: String,
        expiresAtEpochMs: Long,
        sessionIndex: Int = 0,
        pageId: String? = null,
    ) = catalog(PaintCoreJson::sessionInfo) {
        NativeBridge.nativeActivateSession(it, accountId, cookie, expiresAtEpochMs, sessionIndex, pageId)
    }

    suspend fun signOut() =
        catalog(PaintCoreJson::sessionInfo, NativeBridge::nativeSignOut)

    suspend fun sessionStatus() =
        catalog(PaintCoreJson::sessionInfo, NativeBridge::nativeSessionStatus)

    suspend fun setSessionVisitorData(visitorData: String?) =
        command { NativeBridge.nativeSetSessionVisitorData(it, visitorData) }

    suspend fun rotateCookies(force: Boolean = false): Boolean =
        catalog({ obj -> obj.optBoolean("rotated", false) }) {
            NativeBridge.nativeRotateCookies(it, force)
        }

    suspend fun accountChannels(): AccountChannelsResult =
        catalog(PaintCoreJson::accountChannels, NativeBridge::nativeAccountChannels)

    suspend fun accountProfile(): AccountProfileModel =
        catalog(PaintCoreJson::accountProfile, NativeBridge::nativeAccountProfile)

    suspend fun switchChannel(pageId: String?): SessionInfo =
        catalog(PaintCoreJson::sessionInfo) {
            NativeBridge.nativeSwitchChannel(it, pageId)
        }

    suspend fun authenticatedHomeFeed() =
        catalog(PaintCoreJson::publicHomeFeed, NativeBridge::nativeAuthenticatedHomeFeed)

    suspend fun authenticatedHomeFeedFiltered(
        params: String? = null,
        mode: String = "original",
        forceRefresh: Boolean = false,
        seed: Long = 0L,
    ) = catalog(PaintCoreJson::richHomeFeed) {
        NativeBridge.nativeAuthenticatedHomeFeedFiltered(it, params, mode, forceRefresh, seed)
    }

    suspend fun authenticatedHomeFeedNextPage(continuation: String) =
        catalog(PaintCoreJson::richHomeFeed) {
            NativeBridge.nativeAuthenticatedHomeFeedNextPage(it, continuation)
        }

    suspend fun setSpeedDialPins(ids: List<String>) =
        command { NativeBridge.nativeSetSpeedDialPins(it, org.json.JSONArray(ids).toString()) }

    suspend fun favoriteTracks(continuation: String? = null) =
        catalog(PaintCoreJson::trackPage) { NativeBridge.nativeFavoriteTracks(it, continuation) }

    suspend fun setFavorite(videoId: String, saved: Boolean) =
        command { NativeBridge.nativeSetFavorite(it, videoId, saved) }

    suspend fun savedPlaylists() =
        catalog(PaintCoreJson::savedPlaylists, NativeBridge::nativeSavedPlaylists)

    suspend fun editablePlaylists(videoId: String) =
        catalog(PaintCoreJson::savedPlaylists) { NativeBridge.nativeEditablePlaylists(it, videoId) }

    suspend fun createPlaylist(title: String) =
        catalog(PaintCoreJson::savedPlaylistSummary) { NativeBridge.nativeCreatePlaylist(it, title) }

    suspend fun renamePlaylist(playlistId: String, title: String) =
        catalog(PaintCoreJson::savedPlaylistSummary) { NativeBridge.nativeRenamePlaylist(it, playlistId, title) }

    suspend fun deletePlaylist(playlistId: String) =
        command { NativeBridge.nativeDeletePlaylist(it, playlistId) }

    suspend fun addTrackToPlaylist(playlistId: String, videoId: String) =
        command { NativeBridge.nativeAddTrackToPlaylist(it, playlistId, videoId) }

    suspend fun removePlaylistEntry(playlistId: String, videoId: String, entryId: String) =
        command { NativeBridge.nativeRemovePlaylistEntry(it, playlistId, videoId, entryId) }

    suspend fun libraryCollection(kind: LibraryKind, cursorId: Long? = null) =
        catalog(PaintCoreJson::libraryCollection) {
            NativeBridge.nativeLibraryCollection(it, kind.wireValue, cursorId ?: -1L)
        }

    suspend fun playbackHistory(continuation: String? = null) =
        catalog(PaintCoreJson::historyPage) { NativeBridge.nativePlaybackHistory(it, continuation) }

    suspend fun personalRadio(seedVideoId: String, cursorId: Long? = null) =
        catalog(PaintCoreJson::personalRadio) {
            NativeBridge.nativePersonalRadio(it, seedVideoId, cursorId ?: -1L)
        }

    // --- Extended Audio, Version Switch, Lyrics & Offline ---

    suspend fun setEqualizer10(bandsDb: FloatArray) = command {
        require(bandsDb.size == 10) { "Se requieren exactamente 10 bandas dB" }
        val json = bandsDb.joinToString(prefix = "[", postfix = "]")
        NativeBridge.nativeSetEqualizer10(it, json)
    }

    suspend fun setSkipSilence(enabled: Boolean) =
        command { NativeBridge.nativeSetSkipSilence(it, enabled) }

    suspend fun setAbRepeatMs(startMs: Long?, endMs: Long?) = command {
        NativeBridge.nativeSetAbRepeatMs(it, startMs ?: -1L, endMs ?: -1L)
    }

    suspend fun setSmartShuffle(enabled: Boolean) =
        command { NativeBridge.nativeSetSmartShuffle(it, enabled) }

    suspend fun switchVersion(
        currentVideoId: String,
        counterpartVideoId: String,
        counterpartKind: String,
        offsetMs: Long? = null,
    ) = catalog(PaintCoreJson::versionSwitchOutcome) {
        NativeBridge.nativeSwitchVersion(
            it,
            currentVideoId,
            counterpartVideoId,
            counterpartKind,
            offsetMs ?: 0L,
            offsetMs != null,
        )
    }

    suspend fun lyricsWithFallback(
        videoId: String,
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Long? = null,
        romanize: Boolean = false,
    ): SongLyricsResult? = withContext(Dispatchers.IO) {
        val raw = native {
            NativeBridge.nativeLyricsWithFallback(
                it,
                videoId,
                title,
                artist,
                album,
                durationSeconds ?: -1L,
                romanize,
            )
        }
        PaintCoreJson.decodeNullable(raw, PaintCoreJson::lyrics)
    }

    suspend fun openLyricsOffsetStore(filePath: String) =
        command { NativeBridge.nativeOpenLyricsOffsetStore(it, filePath) }

    suspend fun setLyricOffset(videoId: String, offsetMs: Long) =
        command { NativeBridge.nativeSetLyricOffset(it, videoId, offsetMs) }

    suspend fun getLyricOffset(videoId: String): Long =
        catalog({ it.getLong("offsetMs") }) { NativeBridge.nativeGetLyricOffset(it, videoId) }

    suspend fun openOfflineStore(directory: String, maxBytes: Long) =
        command { NativeBridge.nativeOpenOfflineStore(it, directory, maxBytes) }

    suspend fun enqueueDownload(
        mediaId: String,
        title: String? = null,
        url: String? = null,
        quality: String = "high",
        allowOpus: Boolean = true,
        automatic: Boolean = false,
    ): DownloadItemModel = catalog(PaintCoreJson::downloadItem) {
        NativeBridge.nativeEnqueueDownload(it, mediaId, url, title, quality, allowOpus, automatic)
    }

    suspend fun pauseDownload(mediaId: String) =
        command { NativeBridge.nativePauseDownload(it, mediaId) }

    suspend fun resumeDownload(mediaId: String) =
        command { NativeBridge.nativeResumeDownload(it, mediaId) }

    suspend fun cancelDownload(mediaId: String) =
        command { NativeBridge.nativeCancelDownload(it, mediaId) }

    suspend fun retryDownload(mediaId: String) =
        command { NativeBridge.nativeRetryDownload(it, mediaId) }

    suspend fun removeDownload(mediaId: String): Boolean =
        catalog({ it.optBoolean("removed", false) }) {
            NativeBridge.nativeRemoveDownload(it, mediaId)
        }

    suspend fun downloadsSnapshot(): List<DownloadItemModel> = withContext(Dispatchers.IO) {
        val raw = native(NativeBridge::nativeDownloadsSnapshot)
        PaintCoreJson.decodeArray(raw, PaintCoreJson::downloadItem)
    }

    suspend fun pollDownloadEvents(): List<DownloadEventModel> = withContext(Dispatchers.IO) {
        val raw = native(NativeBridge::nativePollDownloadEvents)
        PaintCoreJson.decodeArray(raw, PaintCoreJson::downloadEvent)
    }

    suspend fun listOfflineMediaItems(): List<OfflineMediaItemModel> = withContext(Dispatchers.IO) {
        val raw = native(NativeBridge::nativeListOfflineMedia)
        PaintCoreJson.decodeArray(raw, PaintCoreJson::offlineMediaItem)
    }

    suspend fun listOfflineMediaJson(): String = withContext(Dispatchers.IO) {
        native(NativeBridge::nativeListOfflineMedia)
    }

    suspend fun exportOfflineCollectionJson(
        outputDir: String,
        title: String,
        itemsJson: String,
        format: String = "m4a",
    ): String = withContext(Dispatchers.IO) {
        native { NativeBridge.nativeExportOfflineCollection(it, outputDir, title, itemsJson, format) }
    }

    /** Cancels observation and releases the Rust SDK after in-flight native calls have returned. */
    suspend fun close() {
        withContext(Dispatchers.IO + NonCancellable) {
            playerAccess.withLock {
                stopObservation()
                mutableState.value = null
                scope.cancel()
                nativeAccess.write {
                    if (!closed) {
                        closed = true
                        if (handle != 0L) {
                            NativeBridge.nativeDestroy(handle)
                            handle = 0L
                        }
                    }
                }
            }
        }
    }
}
