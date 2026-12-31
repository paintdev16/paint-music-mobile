package com.example.paintmusic.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.StatFs
import com.example.paintmusic.bridge.AndroidPaintMusicLibrary
import com.example.paintmusic.bridge.PaintCoreDiag
import com.example.paintmusic.bridge.isYoutubeVideoId
import com.example.paintmusic.core.model.DownloadItemUi
import com.example.paintmusic.core.model.DownloadPauseReason
import com.example.paintmusic.core.model.DownloadQualityUi
import com.example.paintmusic.core.model.DownloadRecoveryPolicy
import com.example.paintmusic.core.model.DownloadStatusUi
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.TrackUi
import com.paintcore.DownloadEventModel
import com.paintcore.DownloadItemModel
import com.paintcore.DownloadStateModel
import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Puente Android sobre `paint-core::DownloadManager`. No duplica cola, transferencia,
 * reintentos, verificación ni indexación: únicamente sincroniza estado, conectividad Wi-Fi,
 * espacio libre y ciclo de vida de [PaintMusicDownloadService].
 */
internal class AndroidDownloadController(
    context: Context,
    private val sdk: PaintCoreSdk?,
    private val library: AndroidPaintMusicLibrary,
    private val scope: CoroutineScope,
    private val offlineDir: File,
    private val maxOfflineBytes: Long,
    private val isOfflineMode: () -> Boolean,
    private val onMessage: (String) -> Unit,
    private val onStoreChanged: suspend () -> Unit,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val storeLock = Mutex()
    private val tracksById = ConcurrentHashMap<String, TrackUi>()
    private val wifiPausedIds = ConcurrentHashMap.newKeySet<String>()
    private val manualPausedIds = ConcurrentHashMap.newKeySet<String>()
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)

    @Volatile private var storeOpened = false
    @Volatile private var verifiedPaths: Map<String, String> = emptyMap()
    private var pollJob: Job? = null
    private var networkCallbackRegistered = false

    private val _state = MutableStateFlow(
        DownloadsUiState(
            quality = loadQuality(),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            availableBytes = computeAvailableBytes(),
            isSupported = sdk != null,
        ),
    )
    val state: StateFlow<DownloadsUiState> = _state.asStateFlow()

    init {
        manualPausedIds.addAll(prefs.getStringSet(KEY_MANUAL_PAUSED_IDS, emptySet()).orEmpty())
        library.downloadedTracks().forEach { tracksById[it.id] = it }
        registerNetworkCallback()
        if (sdk != null) {
            scope.launch { refreshFromCore() }
        }
    }

    fun pathFor(mediaId: String): String? = verifiedPaths[mediaId]?.takeIf { File(it).isFile }

    fun verifiedPaths(): Map<String, String> = verifiedPaths

    suspend fun refreshFromCore() {
        val instance = sdk ?: return
        if (!ensureStoreOpen(instance)) return
        syncIndexAndSnapshot(instance)
        syncRecoveryWorker()
        startPollingIfNeeded(instance)
    }

    suspend fun recoverEligible(): DownloadRecoveryOutcome {
        val instance = sdk ?: return DownloadRecoveryOutcome.NOTHING_TO_DO
        if (isOfflineMode()) {
            DownloadRecoveryWorker.cancel(appContext)
            return DownloadRecoveryOutcome.NOTHING_TO_DO
        }
        val available = computeAvailableBytes()
        _state.update { it.copy(availableBytes = available) }
        if (available != null && available < MIN_FREE_STORAGE_BYTES) {
            PaintCoreDiag.warn("disk", "Recuperación pospuesta: espacio bajo ($available)", errorKind = "insufficient_storage")
            return DownloadRecoveryOutcome.RETRY_DEFERRED
        }
        if (_state.value.wifiOnly && !isUnmeteredNetworkAvailable()) {
            _state.update { it.copy(waitingForWifi = true) }
            return DownloadRecoveryOutcome.RETRY_DEFERRED
        }
        if (!ensureStoreOpen(instance)) return DownloadRecoveryOutcome.RETRY_DEFERRED
        syncIndexAndSnapshot(instance)
        val eligible = DownloadRecoveryPolicy.eligibleForRecovery(
            items = _state.value.items.values,
            manualPausedIds = manualPausedIds,
            offlineModeEnabled = isOfflineMode(),
        )
        if (eligible.isEmpty()) {
            DownloadRecoveryWorker.cancel(appContext)
            return DownloadRecoveryOutcome.NOTHING_TO_DO
        }
        var resumed = 0
        for (item in eligible) {
            if (item.status == DownloadStatusUi.PAUSED) {
                val ok = runCatching { instance.resumeDownload(item.mediaId) }
                    .onFailure {
                        PaintCoreDiag.warn("jni", it.message ?: "Error reanudando desde worker", mediaId = item.mediaId)
                    }
                    .isSuccess
                if (ok) {
                    wifiPausedIds.remove(item.mediaId)
                    resumed++
                }
            } else {
                resumed++
            }
        }
        if (resumed == 0) return DownloadRecoveryOutcome.RETRY_DEFERRED
        syncSnapshotOnly(instance)
        _state.update { it.copy(waitingForWifi = false) }
        val startedService = PaintMusicDownloadService.ensureStarted(appContext)
        startPollingIfNeeded(instance)
        return if (startedService) {
            DownloadRecoveryOutcome.STARTED
        } else {
            DownloadRecoveryOutcome.RETRY_DEFERRED
        }
    }

    fun onOfflineModeChanged(enabled: Boolean) {
        if (enabled) {
            DownloadRecoveryWorker.cancel(appContext)
            pauseAll(reason = DownloadPauseReason.SYSTEM)
        } else {
            scope.launch { refreshFromCore() }
        }
    }

    fun enqueue(track: TrackUi) = enqueueAll(listOf(track))

    fun enqueueAll(tracks: List<TrackUi>) {
        val instance = sdk ?: return
        if (isOfflineMode()) {
            onMessage("Desactiva el modo sin conexión para descargar música.")
            return
        }
        val candidates = tracks.filter { isYoutubeVideoId(it.id) }.distinctBy { it.id }
        if (candidates.isEmpty()) return

        val available = computeAvailableBytes()
        _state.update { it.copy(availableBytes = available) }
        if (available != null && available < MIN_FREE_STORAGE_BYTES) {
            PaintCoreDiag.warn("disk", "Espacio insuficiente disponible=$available", errorKind = "insufficient_storage")
            onMessage("No hay espacio suficiente en el dispositivo para descargar.")
            return
        }

        val wifiOnly = _state.value.wifiOnly
        if (wifiOnly && !isUnmeteredNetworkAvailable()) {
            _state.update { it.copy(waitingForWifi = true) }
            DownloadRecoveryWorker.schedule(appContext, requiresUnmeteredWifi = true)
            PaintCoreDiag.info("network", "Descarga bloqueada temporalmente: solo Wi-Fi activo sin red no medida")
            onMessage("Solo Wi-Fi está activo. Conéctate a Wi-Fi para descargar.")
            return
        }

        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            val quality = _state.value.quality.wireValue
            var enqueuedCount = 0
            var failedCount = 0
            for (track in candidates) {
                if (track.id in verifiedPaths) continue
                tracksById[track.id] = track
                manualPausedIds.remove(track.id)
                persistManualPausedIds()
                try {
                    val snapshot = instance.enqueueDownload(
                        mediaId = track.id,
                        title = track.title,
                        quality = quality,
                        allowOpus = true,
                        automatic = false,
                    )
                    applySnapshotItem(snapshot)
                    enqueuedCount++
                    PaintCoreDiag.info("jni", "Encolada descarga calidad=$quality", mediaId = track.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: PaintCoreException) {
                    failedCount++
                    PaintCoreDiag.warn(
                        phase = "jni",
                        message = error.message,
                        mediaId = track.id,
                        errorKind = error.code,
                        error = error,
                    )
                } catch (error: Exception) {
                    failedCount++
                    PaintCoreDiag.warn("jni", error.message ?: "Error inesperado", mediaId = track.id, error = error)
                }
            }
            if (enqueuedCount > 0) {
                _state.update { it.copy(waitingForWifi = false) }
                syncRecoveryWorker()
                PaintMusicDownloadService.ensureStarted(appContext)
                startPollingIfNeeded(instance)
                onMessage(
                    if (enqueuedCount == 1) "Descarga añadida a la cola"
                    else "$enqueuedCount descargas añadidas a la cola",
                )
            } else if (failedCount > 0) {
                onMessage("No se pudo iniciar la descarga. Comprueba tu conexión.")
            }
        }
    }

    fun pause(mediaId: String) {
        val instance = sdk ?: return
        wifiPausedIds.remove(mediaId)
        manualPausedIds.add(mediaId)
        persistManualPausedIds()
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            runCatching { instance.pauseDownload(mediaId) }
                .onSuccess {
                    PaintCoreDiag.info("transfer", "Descarga pausada manualmente", mediaId = mediaId)
                    syncSnapshotOnly(instance)
                    syncRecoveryWorker()
                }
                .onFailure { error ->
                    PaintCoreDiag.warn("jni", error.message ?: "No se pudo pausar", mediaId = mediaId, error = error)
                }
        }
    }

    fun resume(mediaId: String) {
        val instance = sdk ?: return
        if (isOfflineMode()) {
            onMessage("Desactiva el modo sin conexión para reanudar descargas.")
            return
        }
        manualPausedIds.remove(mediaId)
        persistManualPausedIds()
        if (_state.value.wifiOnly && !isUnmeteredNetworkAvailable()) {
            wifiPausedIds.add(mediaId)
            _state.update { it.copy(waitingForWifi = true) }
            syncRecoveryWorker()
            onMessage("Esperando Wi-Fi para reanudar la descarga.")
            return
        }
        wifiPausedIds.remove(mediaId)
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            runCatching { instance.resumeDownload(mediaId) }
                .onSuccess {
                    _state.update { it.copy(waitingForWifi = false) }
                    PaintCoreDiag.info("transfer", "Descarga reanudada", mediaId = mediaId)
                    syncSnapshotOnly(instance)
                    syncRecoveryWorker()
                    PaintMusicDownloadService.ensureStarted(appContext)
                    startPollingIfNeeded(instance)
                }
                .onFailure { error ->
                    PaintCoreDiag.warn("jni", error.message ?: "No se pudo reanudar", mediaId = mediaId, error = error)
                    onMessage("No se pudo reanudar la descarga.")
                }
        }
    }

    fun retry(mediaId: String) {
        val instance = sdk ?: return
        if (isOfflineMode()) {
            onMessage("Desactiva el modo sin conexión para reintentar.")
            return
        }
        manualPausedIds.remove(mediaId)
        persistManualPausedIds()
        if (_state.value.wifiOnly && !isUnmeteredNetworkAvailable()) {
            _state.update { it.copy(waitingForWifi = true) }
            syncRecoveryWorker()
            onMessage("Esperando Wi-Fi para reintentar la descarga.")
            return
        }
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            runCatching { instance.retryDownload(mediaId) }
                .onSuccess {
                    _state.update { it.copy(waitingForWifi = false) }
                    PaintCoreDiag.info("transfer", "Reintentando descarga", mediaId = mediaId)
                    syncSnapshotOnly(instance)
                    syncRecoveryWorker()
                    PaintMusicDownloadService.ensureStarted(appContext)
                    startPollingIfNeeded(instance)
                }
                .onFailure { error ->
                    PaintCoreDiag.warn("jni", error.message ?: "No se pudo reintentar", mediaId = mediaId, error = error)
                    onMessage("No se pudo reintentar la descarga.")
                }
        }
    }

    fun cancel(mediaId: String) {
        val instance = sdk ?: return
        wifiPausedIds.remove(mediaId)
        manualPausedIds.remove(mediaId)
        persistManualPausedIds()
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            runCatching { instance.cancelDownload(mediaId) }
                .onSuccess {
                    PaintCoreDiag.info("transfer", "Descarga cancelada", mediaId = mediaId)
                    syncSnapshotOnly(instance)
                    syncRecoveryWorker()
                }
                .onFailure { error ->
                    PaintCoreDiag.warn("jni", error.message ?: "No se pudo cancelar", mediaId = mediaId, error = error)
                }
        }
    }

    fun remove(track: TrackUi) {
        val instance = sdk ?: return
        wifiPausedIds.remove(track.id)
        manualPausedIds.remove(track.id)
        persistManualPausedIds()
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            try {
                instance.removeDownload(track.id)
                withContext(Dispatchers.IO) { library.setDownloaded(track, saved = false) }
                tracksById.remove(track.id)
                PaintCoreDiag.info("index", "Descarga eliminada", mediaId = track.id)
                syncIndexAndSnapshot(instance)
                syncRecoveryWorker()
                onMessage("Descarga eliminada")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PaintCoreDiag.warn("disk", error.message ?: "Error al eliminar", mediaId = track.id, error = error)
                onMessage("No se pudo eliminar la descarga.")
            }
        }
    }

    fun pauseAll(reason: DownloadPauseReason = DownloadPauseReason.MANUAL) {
        val instance = sdk ?: return
        val targets = _state.value.items.values.filter { it.status.isActive }.map { it.mediaId }
        if (targets.isEmpty()) {
            if (reason == DownloadPauseReason.MANUAL) {
                syncRecoveryWorker()
            }
            return
        }
        if (reason == DownloadPauseReason.MANUAL) {
            manualPausedIds.addAll(targets)
            wifiPausedIds.removeAll(targets.toSet())
            persistManualPausedIds()
        } else if (reason == DownloadPauseReason.NETWORK) {
            manualPausedIds.removeAll(targets.toSet())
            wifiPausedIds.addAll(targets)
            persistManualPausedIds()
        }
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            for (id in targets) {
                runCatching { instance.pauseDownload(id) }
                    .onFailure { PaintCoreDiag.warn("jni", it.message ?: "Error al pausar", mediaId = id) }
            }
            if (reason == DownloadPauseReason.NETWORK) {
                _state.update { it.copy(waitingForWifi = true) }
            }
            syncSnapshotOnly(instance)
            syncRecoveryWorker()
        }
    }

    fun resumeAll(onlyWifiPaused: Boolean = false) {
        val instance = sdk ?: return
        if (isOfflineMode()) return
        if (_state.value.wifiOnly && !isUnmeteredNetworkAvailable()) {
            _state.update { it.copy(waitingForWifi = true) }
            syncRecoveryWorker()
            onMessage("Esperando Wi-Fi para reanudar descargas.")
            return
        }
        val targets = if (onlyWifiPaused) {
            wifiPausedIds.toList()
        } else {
            _state.value.items.values
                .filter { it.status == DownloadStatusUi.PAUSED || it.status == DownloadStatusUi.FAILED }
                .map { it.mediaId }
        }
        if (targets.isEmpty()) return
        manualPausedIds.removeAll(targets.toSet())
        persistManualPausedIds()
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            var resumed = 0
            for (id in targets) {
                val item = _state.value.items[id]
                val ok = if (item?.status == DownloadStatusUi.FAILED) {
                    runCatching { instance.retryDownload(id) }.isSuccess
                } else {
                    runCatching { instance.resumeDownload(id) }.isSuccess
                }
                if (ok) {
                    wifiPausedIds.remove(id)
                    resumed++
                }
            }
            if (resumed > 0) {
                _state.update { it.copy(waitingForWifi = false) }
                syncSnapshotOnly(instance)
                syncRecoveryWorker()
                PaintMusicDownloadService.ensureStarted(appContext)
                startPollingIfNeeded(instance)
            }
        }
    }

    fun cancelAll() {
        val instance = sdk ?: return
        val targets = _state.value.items.values.filter { it.status.isPendingOrFailed }.map { it.mediaId }
        wifiPausedIds.clear()
        manualPausedIds.clear()
        persistManualPausedIds()
        DownloadRecoveryWorker.cancel(appContext)
        if (targets.isEmpty()) return
        scope.launch {
            if (!ensureStoreOpen(instance)) return@launch
            for (id in targets) {
                runCatching { instance.cancelDownload(id) }
            }
            _state.update { it.copy(waitingForWifi = false) }
            syncSnapshotOnly(instance)
            syncRecoveryWorker()
        }
    }

    fun setQuality(quality: DownloadQualityUi) {
        prefs.edit().putString(KEY_QUALITY, quality.name).apply()
        _state.update { it.copy(quality = quality) }
        PaintCoreDiag.info("ui", "Calidad de descarga cambiada a ${quality.wireValue}")
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
        val waiting = wifiOnly && !isUnmeteredNetworkAvailable() && _state.value.isActive
        _state.update { it.copy(wifiOnly = wifiOnly, waitingForWifi = waiting) }
        if (wifiOnly && !isUnmeteredNetworkAvailable() && _state.value.isActive) {
            pauseAll(reason = DownloadPauseReason.NETWORK)
            onMessage("Solo Wi-Fi activado: descargas en pausa hasta conectar a Wi-Fi.")
        } else if (!wifiOnly && wifiPausedIds.isNotEmpty()) {
            resumeAll(onlyWifiPaused = true)
        } else {
            syncRecoveryWorker()
        }
    }

    private suspend fun ensureStoreOpen(instance: PaintCoreSdk): Boolean = storeLock.withLock {
        if (storeOpened) return true
        return try {
            withContext(Dispatchers.IO) {
                if (!offlineDir.exists()) offlineDir.mkdirs()
            }
            instance.openOfflineStore(offlineDir.absolutePath, maxOfflineBytes)
            storeOpened = true
            PaintCoreDiag.info("index", "Almacén y DownloadManager inicializados")
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PaintCoreDiag.warn("index", error.message ?: "No se pudo abrir offline_media", error = error)
            onMessage("No se pudo inicializar el almacenamiento de descargas.")
            false
        }
    }

    private suspend fun syncIndexAndSnapshot(instance: PaintCoreSdk) {
        try {
            val items = instance.listOfflineMediaItems()
            val resolvedPaths = withContext(Dispatchers.IO) {
                items.mapNotNull { item ->
                    val file = File(offlineDir, item.fileName)
                    if (file.isFile) item.mediaId to file.absolutePath else null
                }.toMap()
            }
            verifiedPaths = resolvedPaths
            val snapshots = instance.downloadsSnapshot()
            publishSnapshots(snapshots, resolvedPaths)
            _state.update { it.copy(availableBytes = computeAvailableBytes()) }
            onStoreChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PaintCoreDiag.warn("index", error.message ?: "Error sincronizando índice", error = error)
        }
    }

    private suspend fun syncSnapshotOnly(instance: PaintCoreSdk) {
        try {
            val snapshots = instance.downloadsSnapshot()
            publishSnapshots(snapshots, verifiedPaths)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PaintCoreDiag.warn("jni", error.message ?: "Error leyendo snapshot", error = error)
        }
    }

    private fun startPollingIfNeeded(instance: PaintCoreSdk) {
        if (!_state.value.isActive) return
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive) {
                val events = runCatching { instance.pollDownloadEvents() }.getOrElse { error ->
                    PaintCoreDiag.warn("jni", error.message ?: "Error leyendo eventos", error = error)
                    emptyList()
                }
                var indexChanged = false
                for (event in events) {
                    when (event) {
                        is DownloadEventModel.Completed -> {
                            indexChanged = true
                            manualPausedIds.remove(event.mediaId)
                            persistManualPausedIds()
                            PaintCoreDiag.info("verify", "Descarga completada bytes=${event.bytes}", mediaId = event.mediaId)
                            tracksById[event.mediaId]?.let { track ->
                                withContext(Dispatchers.IO) { library.setDownloaded(track, saved = true) }
                            }
                        }
                        is DownloadEventModel.Failed -> {
                            PaintCoreDiag.warn(
                                phase = phaseForErrorKind(event.errorKind),
                                message = event.message,
                                mediaId = event.mediaId,
                                errorKind = event.errorKind,
                            )
                        }
                        is DownloadEventModel.Removed -> {
                            indexChanged = true
                            PaintCoreDiag.info("index", "Elemento eliminado", mediaId = event.mediaId)
                        }
                        is DownloadEventModel.StateChanged -> {
                            PaintCoreDiag.info("transfer", "Estado -> ${event.state.wireValue}", mediaId = event.mediaId)
                        }
                        is DownloadEventModel.Progress, is DownloadEventModel.Unknown -> Unit
                    }
                }
                if (indexChanged) {
                    syncIndexAndSnapshot(instance)
                    syncRecoveryWorker()
                } else {
                    syncSnapshotOnly(instance)
                }
                if (!_state.value.isActive) {
                    syncRecoveryWorker()
                    break
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun applySnapshotItem(model: DownloadItemModel) {
        val ui = model.toUi()
        _state.update { current ->
            current.copy(items = current.items + (ui.mediaId to ui))
        }
    }

    private fun publishSnapshots(snapshots: List<DownloadItemModel>, paths: Map<String, String>) {
        val mapped = LinkedHashMap<String, DownloadItemUi>(snapshots.size + paths.size)
        for (snapshot in snapshots) {
            val ui = snapshot.toUi()
            mapped[ui.mediaId] = ui
        }
        for (mediaId in paths.keys) {
            if (mediaId !in mapped) {
                val track = tracksById[mediaId] ?: library.getTrack(mediaId)
                mapped[mediaId] = DownloadItemUi(
                    mediaId = mediaId,
                    title = track?.title ?: mediaId,
                    artistName = track?.artistName.orEmpty(),
                    status = DownloadStatusUi.COMPLETED,
                    track = track,
                )
            }
        }
        _state.update { current -> current.copy(items = mapped) }
    }

    private fun DownloadItemModel.toUi(): DownloadItemUi {
        val track = tracksById[mediaId] ?: library.getTrack(mediaId)
        val status = when (state) {
            DownloadStateModel.Queued -> DownloadStatusUi.QUEUED
            DownloadStateModel.Resolving -> DownloadStatusUi.RESOLVING
            DownloadStateModel.Downloading -> DownloadStatusUi.DOWNLOADING
            DownloadStateModel.Paused -> DownloadStatusUi.PAUSED
            DownloadStateModel.Retrying -> DownloadStatusUi.RETRYING
            DownloadStateModel.Verifying -> DownloadStatusUi.VERIFYING
            DownloadStateModel.Completed -> DownloadStatusUi.COMPLETED
            DownloadStateModel.Failed -> DownloadStatusUi.FAILED
            DownloadStateModel.Cancelled -> DownloadStatusUi.CANCELLED
        }
        return DownloadItemUi(
            mediaId = mediaId,
            title = title?.takeIf(String::isNotBlank) ?: track?.title ?: mediaId,
            artistName = track?.artistName.orEmpty(),
            status = status,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedBytesPerSec = speedBytesPerSec,
            etaSeconds = etaSeconds,
            attempts = attempts,
            automatic = automatic,
            contentType = contentType,
            errorKind = errorKind,
            errorMessage = errorMessage?.let(::humanErrorMessage),
            track = track,
        )
    }

    private fun phaseForErrorKind(kind: String): String = when {
        kind.contains("resolve", true) || kind.contains("source", true) || kind.contains("auth", true) -> "resolve"
        kind.contains("http", true) -> "http"
        kind.contains("storage", true) || kind.contains("disk", true) || kind.contains("io", true) || kind.contains("perm", true) -> "disk"
        kind.contains("verify", true) || kind.contains("sha", true) || kind.contains("incomplete", true) -> "verify"
        else -> "transfer"
    }

    private fun humanErrorMessage(raw: String): String {
        val clean = PaintCoreDiag.sanitize(raw)
        return when {
            clean.contains("espacio", true) || clean.contains("insufficient", true) ->
                "Espacio insuficiente en el dispositivo."
            clean.contains("autorización", true) || clean.contains("auth", true) ->
                "Inicia sesión o renueva tu cuenta para descargar esta pista."
            clean.contains("tiempo de espera", true) || clean.contains("timeout", true) ->
                "Tiempo de espera agotado. Reintenta cuando tengas mejor conexión."
            clean.contains("formato", true) -> "Formato de audio no compatible."
            clean.isBlank() -> "No se pudo completar la descarga."
            else -> clean
        }
    }

    private fun registerNetworkCallback() {
        val cm = connectivityManager ?: return
        if (networkCallbackRegistered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = handleNetworkChange()
                    override fun onLost(network: Network) = handleNetworkChange()
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                        handleNetworkChange()
                },
            )
            networkCallbackRegistered = true
        }
    }

    private fun handleNetworkChange() {
        if (!_state.value.wifiOnly) return
        val unmetered = isUnmeteredNetworkAvailable()
        if (!unmetered && _state.value.isActive) {
            PaintCoreDiag.info("network", "Se perdió Wi-Fi; pausando descargas activas")
            pauseAll(reason = DownloadPauseReason.NETWORK)
        } else if (unmetered && wifiPausedIds.isNotEmpty()) {
            PaintCoreDiag.info("network", "Wi-Fi disponible; reanudando ${wifiPausedIds.size} descargas")
            resumeAll(onlyWifiPaused = true)
        } else {
            _state.update { it.copy(waitingForWifi = !unmetered && it.pausedCount > 0 && wifiPausedIds.isNotEmpty()) }
        }
    }

    private fun isUnmeteredNetworkAvailable(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun computeAvailableBytes(): Long? = runCatching {
        if (!offlineDir.exists()) offlineDir.mkdirs()
        StatFs(offlineDir.absolutePath).availableBytes
    }.getOrNull()

    private fun syncRecoveryWorker() {
        val current = _state.value
        val plan = DownloadRecoveryPolicy.buildSchedulePlan(
            items = current.items.values,
            manualPausedIds = manualPausedIds,
            offlineModeEnabled = isOfflineMode(),
            wifiOnly = current.wifiOnly,
        )
        if (plan.shouldSchedule) {
            DownloadRecoveryWorker.schedule(appContext, plan.requiresUnmeteredWifi)
        } else {
            DownloadRecoveryWorker.cancel(appContext)
        }
    }

    private fun persistManualPausedIds() {
        prefs.edit().putStringSet(KEY_MANUAL_PAUSED_IDS, manualPausedIds.toSet()).apply()
    }

    private fun loadQuality(): DownloadQualityUi {
        val raw = prefs.getString(KEY_QUALITY, null) ?: return DownloadQualityUi.HIGH
        return DownloadQualityUi.entries.firstOrNull { it.name == raw } ?: DownloadQualityUi.HIGH
    }

    companion object {
        private const val PREFS_NAME = "paint_music_downloads"
        private const val KEY_QUALITY = "download_quality"
        private const val KEY_WIFI_ONLY = "download_wifi_only"
        private const val KEY_MANUAL_PAUSED_IDS = "download_manual_paused_ids"
        private const val POLL_INTERVAL_MS = 300L
        private const val MIN_FREE_STORAGE_BYTES = 20L * 1024L * 1024L
    }
}
