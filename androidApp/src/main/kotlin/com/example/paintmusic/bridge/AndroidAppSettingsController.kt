package com.example.paintmusic.bridge

import android.content.Context
import android.util.Log
import com.example.paintmusic.auth.AndroidUserSourcesStore
import com.example.paintmusic.auth.StoredUserSources
import com.example.paintmusic.core.bridge.AppSettingsController
import com.example.paintmusic.core.model.AppSettingsUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.UserSourceUi
import com.example.paintmusic.core.model.UserSourcesUiState
import com.paintcore.PaintCoreSdk
import com.paintcore.UserSourceEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Administra preferencias persistentes de la app (tema claro/oscuro/sistema),
 * conmutación del modo sin conexión vía [PaintCoreSdk.openOfflinePlayer] y tamaño de caché.
 */
internal class AndroidAppSettingsController(
    context: Context,
    private val library: AndroidPaintMusicLibrary,
    private val sdk: PaintCoreSdk?,
    private val scope: CoroutineScope,
    private val offlineDir: File = File(context.applicationContext.filesDir, OFFLINE_DIR_NAME),
    private val localTracksProvider: () -> List<TrackUi> = { emptyList() },
) : AppSettingsController {

    private val appContext = context.applicationContext
    private val imageCacheDir = File(appContext.cacheDir, "image_cache")
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sourcesStore = AndroidUserSourcesStore(appContext)
    private val sourcesLock = Mutex()
    private val initialSources = sourcesStore.load()
    private var rawUserSources: List<UserSourceEntry> = initialSources.sources
    private val storageLock = Mutex()
    private val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val downloadMessages = messages.asSharedFlow()
    private val updateManager = AndroidAppUpdateManager(
        context = appContext,
        scope = scope,
        onMessage = { messages.tryEmit(it) },
    )
    @Volatile private var verifiedPaths = emptyMap<String, String>()

    fun downloadPath(track: TrackUi): String? = verifiedPaths[track.id]

    private fun media(action: String, id: String = ""): JSONObject {
        val result = JSONObject(PaintCorePlaybackNative.offlineMedia(
            offlineDir.absolutePath, MAX_OFFLINE_BYTES, action, id,
        ))
        check(!result.has("error")) { result.optString("error") }
        return result
    }

    override fun download(track: TrackUi) = changeDownload(track, save = true)

    override fun removeDownload(track: TrackUi) = changeDownload(track, save = false)

    private fun changeDownload(track: TrackUi, save: Boolean) {
        val offline = state.value.offline
        if (!offline.isSupported || !isYoutubeVideoId(track.id)) return
        if (offline.isBusy || offline.offlineModeEnabled) {
            messages.tryEmit(if (offline.isBusy) "Espera a que termine la operación." else "Desactiva el modo sin conexión.")
            return
        }
        _state.update { it.copy(offline = it.offline.copy(isBusy = true, pendingDownloadId = track.id)) }
        scope.launch {
            try {
                storageLock.withLock {
                    withContext(Dispatchers.IO) {
                        verifiedPaths = if (save) {
                            verifiedPaths + (track.id to media("download", track.id).getString("path"))
                        } else {
                            media("remove", track.id)
                            verifiedPaths - track.id
                        }
                        library.setDownloaded(track, save)
                    }
                    publishStorage()
                }
                messages.tryEmit(if (save) "Disponible en Biblioteca · Descargas" else "Descarga eliminada")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                messages.tryEmit(when {
                    !save -> "No se pudo eliminar la descarga."
                    error.message?.contains("espacio") == true -> "No hay espacio suficiente para descargar la pista."
                    else -> "No se pudo descargar esta pista. Comprueba la conexión y la disponibilidad del audio."
                })
            } finally {
                _state.update { it.copy(offline = it.offline.copy(isBusy = false, pendingDownloadId = null)) }
            }
        }
    }

    private val _state = MutableStateFlow(
        AppSettingsUiState(
            themeMode = loadSavedTheme(),
            offline = OfflineStorageUiState(
                offlineModeEnabled = false,
                cachedBytes = 0L,
                offlineTracks = emptyList(),
                isSupported = sdk != null && PaintCorePlaybackNative.isAvailable,
                isBusy = false,
            ),
            userSources = UserSourcesUiState(
                enabled = initialSources.enabled,
                sources = initialSources.sources.map(::toRedactedUi),
                isSupported = sdk != null,
            ),
            sponsorBlockEnabled = prefs.getBoolean(KEY_SPONSORBLOCK_ENABLED, true),
            appUpdate = updateManager.state.value,
        ),
    )
    override val state: StateFlow<AppSettingsUiState> = _state.asStateFlow()

    init {
        refreshStorage()
        scope.launch {
            updateManager.state.collect { updateState ->
                _state.update { it.copy(appUpdate = updateState) }
            }
        }
        scope.launch {
            delay(STARTUP_UPDATE_CHECK_DELAY_MS)
            updateManager.checkForUpdates(manual = false)
        }
    }

    override fun checkForUpdates(manual: Boolean) = updateManager.checkForUpdates(manual)

    override fun downloadAndInstallUpdate() = updateManager.downloadAndInstall()

    override fun openUpdateReleasePage() = updateManager.openReleasePage()

    override fun openInstallPermissionSettings() = updateManager.openInstallPermissionSettings()

    override fun dismissUpdateBanner() = updateManager.dismissBanner()

    fun onAppResumed() = updateManager.onAppResumed()

    override fun setThemeMode(mode: ThemeModeUi) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _state.update { it.copy(themeMode = mode) }
    }

    override fun setSponsorBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SPONSORBLOCK_ENABLED, enabled).apply()
        _state.update { it.copy(sponsorBlockEnabled = enabled) }
    }

    override fun setOfflineMode(enabled: Boolean) {
        val instance = sdk
        if (instance == null) {
            _state.update {
                it.copy(offline = it.offline.copy(offlineModeEnabled = false, isBusy = false))
            }
            return
        }
        if (_state.value.offline.isBusy) return
        _state.update { it.copy(offline = it.offline.copy(isBusy = true)) }

        scope.launch {
            val switched = try {
                withContext(Dispatchers.IO) {
                    if (!offlineDir.exists()) offlineDir.mkdirs()
                }
                if (enabled) {
                    instance.openOfflinePlayer(offlineDir.absolutePath, MAX_OFFLINE_BYTES)
                } else {
                    instance.openPlayer()
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "No se pudo cambiar el modo sin conexión a $enabled", error)
                false
            }
            _state.update { prev ->
                prev.copy(
                    offline = prev.offline.copy(
                        offlineModeEnabled = if (switched) enabled else prev.offline.offlineModeEnabled,
                        isBusy = false,
                    ),
                )
            }
            refreshStorage()
        }
    }

    override fun clearOfflineCache() {
        if (!_state.value.offline.canClearImageCache) return
        _state.update { it.copy(offline = it.offline.copy(isBusy = true)) }
        scope.launch {
            try {
                val cleared = storageLock.withLock {
                    val success = withContext(Dispatchers.IO) {
                        !imageCacheDir.exists() || imageCacheDir.deleteRecursively()
                    }
                    publishStorage()
                    success
                }
                messages.tryEmit(if (cleared) "Caché de imágenes eliminada" else "No se pudo limpiar toda la caché")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo limpiar la caché de imágenes", error)
                messages.tryEmit("No se pudo limpiar la caché de imágenes.")
            } finally {
                _state.update { it.copy(offline = it.offline.copy(isBusy = false)) }
            }
        }
    }

    override fun refreshStorage() {
        scope.launch {
            storageLock.withLock {
                if (state.value.offline.isSupported) {
                    try {
                        verifiedPaths = withContext(Dispatchers.IO) {
                            val paths = media("list").getJSONObject("paths")
                            paths.keys().asSequence().associateWith { paths.getString(it) }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "No se pudo verificar el índice de descargas", error)
                        messages.tryEmit("No se pudieron verificar las descargas.")
                    }
                }
                publishStorage()
            }
        }
    }

    private suspend fun publishStorage() {
        val local = localTracksProvider().filter { it.id.startsWith("local-") }
        val (audioBytes, imageBytes, tracks) = withContext(Dispatchers.IO) {
            val audio = AndroidLocalAudio(appContext)
            val available = (library.downloadedTracks() + local).distinctBy { it.id }
                .filter { it.id in verifiedPaths || audio.pathFor(it) != null }
            val audioBytes = directorySizeBytes(offlineDir) +
                directorySizeBytes(File(appContext.noBackupFilesDir, "local-audio"))
            Triple(audioBytes, directorySizeBytes(imageCacheDir), available)
        }
        _state.update { current ->
            // openOfflinePlayer solo admite entradas del almacén propio de PaintCore.
            val playable = if (current.offline.offlineModeEnabled) tracks.filter { it.id in verifiedPaths } else tracks
            current.copy(
                offline = current.offline.copy(
                    cachedBytes = audioBytes + imageBytes,
                    imageCacheBytes = imageBytes,
                    offlineTracks = playable,
                ),
            )
        }
    }

    override fun clearUserSourceError() {
        _state.update { it.copy(userSources = it.userSources.copy(errorMessage = null)) }
    }

    override fun setUserSourcesEnabled(enabled: Boolean) {
        val instance = sdk ?: return
        scope.launch {
            sourcesLock.withLock {
                val applied = persistAndApplySources(instance, enabled, rawUserSources)
                if (applied) {
                    _state.update {
                        it.copy(userSources = it.userSources.copy(enabled = enabled, errorMessage = null))
                    }
                } else {
                    _state.update {
                        it.copy(
                            userSources = it.userSources.copy(
                                errorMessage = "No se pudo actualizar el estado de las fuentes externas.",
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun setUserSourceEnabled(id: String, enabled: Boolean) {
        val instance = sdk ?: return
        scope.launch {
            sourcesLock.withLock {
                val updated = rawUserSources.map {
                    if (it.id == id) it.copy(enabled = enabled) else it
                }
                val masterEnabled = _state.value.userSources.enabled
                if (persistAndApplySources(instance, masterEnabled, updated)) {
                    rawUserSources = updated
                    _state.update {
                        it.copy(
                            userSources = it.userSources.copy(
                                sources = updated.map(::toRedactedUi),
                                errorMessage = null,
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun removeUserSource(id: String) {
        val instance = sdk ?: return
        scope.launch {
            sourcesLock.withLock {
                val updated = rawUserSources.filterNot { it.id == id }
                val masterEnabled = _state.value.userSources.enabled && updated.isNotEmpty()
                if (persistAndApplySources(instance, masterEnabled, updated)) {
                    rawUserSources = updated
                    _state.update {
                        it.copy(
                            userSources = it.userSources.copy(
                                enabled = masterEnabled,
                                sources = updated.map(::toRedactedUi),
                                errorMessage = null,
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun addUserSource(url: String) {
        val instance = sdk ?: return
        val normalized = url.trim().trimEnd('/').removeSuffix("/manifest.json")
        if (normalized.isBlank() || _state.value.userSources.isBusy) return
        _state.update {
            it.copy(userSources = it.userSources.copy(isBusy = true, errorMessage = null))
        }
        scope.launch {
            try {
                val probed = instance.probeUserSource(normalized)
                sourcesLock.withLock {
                    val entry = UserSourceEntry(
                        id = probed.id,
                        name = probed.name,
                        url = normalized,
                        enabled = true,
                        allowDownloads = false,
                    )
                    val updated = rawUserSources.filterNot { it.id == entry.id } + entry
                    val masterEnabled = true
                    if (!persistAndApplySources(instance, masterEnabled, updated)) {
                        error("No se pudo guardar la fuente externa.")
                    }
                    rawUserSources = updated
                    _state.update {
                        it.copy(
                            userSources = it.userSources.copy(
                                enabled = masterEnabled,
                                sources = updated.map(::toRedactedUi),
                                isBusy = false,
                                errorMessage = null,
                            ),
                        )
                    }
                }
                messages.tryEmit("Fuente añadida: ${probed.name}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: "No se pudo validar la fuente externa."
                _state.update {
                    it.copy(
                        userSources = it.userSources.copy(
                            isBusy = false,
                            errorMessage = message,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun persistAndApplySources(
        instance: PaintCoreSdk,
        enabled: Boolean,
        sources: List<UserSourceEntry>,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            instance.configureUserSources(enabled, sources)
            sourcesStore.save(StoredUserSources(enabled = enabled, sources = sources))
        }.onFailure { error ->
            Log.w(TAG, "No se pudieron aplicar las fuentes externas: ${error.message}")
        }.getOrDefault(false)
    }

    private fun toRedactedUi(entry: UserSourceEntry): UserSourceUi {
        val host = runCatching { java.net.URI(entry.url).host.orEmpty() }.getOrDefault("")
        return UserSourceUi(
            id = entry.id,
            name = entry.name,
            host = host,
            enabled = entry.enabled,
        )
    }

    private fun loadSavedTheme(): ThemeModeUi {
        val raw = prefs.getString(KEY_THEME_MODE, null) ?: return ThemeModeUi.SYSTEM
        return ThemeModeUi.entries.firstOrNull { it.name == raw } ?: ThemeModeUi.SYSTEM
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown()
            .filter(File::isFile)
            .sumOf { it.length() }
    }

    companion object {
        private const val TAG = "PaintMusicSettings"
        private const val PREFS_NAME = "paint_music_settings"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SPONSORBLOCK_ENABLED = "sponsorblock_enabled"
        private const val OFFLINE_DIR_NAME = "offline_media"
        private const val MAX_OFFLINE_BYTES = 1024L * 1024L * 1024L // 1 GiB
        private const val STARTUP_UPDATE_CHECK_DELAY_MS = 2_500L
    }
}
