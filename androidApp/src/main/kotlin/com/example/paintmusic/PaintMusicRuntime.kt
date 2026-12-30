package com.example.paintmusic

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.paintmusic.auth.AndroidPaintCoreAuthController
import com.example.paintmusic.bridge.AndroidAppSettingsController
import com.example.paintmusic.bridge.AndroidLocalAudio
import com.example.paintmusic.bridge.AndroidPaintCoreCatalogGateway
import com.example.paintmusic.bridge.AndroidPaintCorePlaybackController
import com.example.paintmusic.bridge.AndroidPaintCoreSdkHolder
import com.example.paintmusic.bridge.AndroidPaintMusicLibrary
import com.example.paintmusic.bridge.AndroidStreamResolver
import com.example.paintmusic.bridge.resolveYoutubeStream
import com.example.paintmusic.playback.PaintMusicPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Runtime compartido a nivel de aplicación para que `MainActivity` y
 * [PaintMusicPlaybackService] compartan el mismo reproductor y catálogo,
 * permitiendo que el audio y la notificación sobrevivan en segundo plano.
 */
internal class PaintMusicRuntime private constructor(val appContext: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val sdkHolder = AndroidPaintCoreSdkHolder(appContext)
    val streams = AndroidStreamResolver(scope, ::resolveYoutubeStream)
    val library = AndroidPaintMusicLibrary(
        appContext.getSharedPreferences("paint_music_library", Context.MODE_PRIVATE),
    )
    val localAudio = AndroidLocalAudio(appContext)
    val catalogGateway = AndroidPaintCoreCatalogGateway(
        sdk = sdkHolder.sdk,
        streams = streams,
        library = library,
        scope = scope,
    )
    val authController = AndroidPaintCoreAuthController(
        context = appContext,
        sdk = sdkHolder.sdk,
        scope = scope,
        onSessionChanged = { authenticated -> catalogGateway.onAuthStateChanged(authenticated) },
    )
    val appSettingsController = AndroidAppSettingsController(
        context = appContext,
        library = library,
        sdk = sdkHolder.sdk,
        scope = scope,
        localTracksProvider = { library.listeningHistory.value + library.favoriteTracks() },
    )
    val playbackController = AndroidPaintCorePlaybackController(
        context = appContext,
        sdk = sdkHolder.sdk,
        catalog = catalogGateway,
        streams = streams,
        localFileFor = { track -> localAudio.pathFor(track) ?: appSettingsController.downloadPath(track) },
        offlineMode = { appSettingsController.state.value.offline.offlineModeEnabled },
    )

    init {
        catalogGateway.onAuthError = authController::notifyAuthError
        registerNetworkResetCallback()
        playbackController.setSponsorBlockEnabled(appSettingsController.state.value.sponsorBlockEnabled)
        scope.launch {
            appSettingsController.state
                .map { it.sponsorBlockEnabled }
                .distinctUntilChanged()
                .collect(playbackController::setSponsorBlockEnabled)
        }
        scope.launch {
            playbackController.state
                .map { state -> if (state.isPlaying) state.current else null }
                .filterNotNull()
                .distinctUntilChangedBy { it.entryId to it.track.id }
                .collect { entry ->
                    library.recordPlayback(entry.track)
                    if (!entry.track.id.startsWith("local-")) {
                        catalogGateway.recordRemotePlayback(entry.track)
                    }
                }
        }
        scope.launch {
            playbackController.state
                .map { state ->
                    Triple(
                        state.current?.entryId,
                        state.isPlaying,
                        state.isLoading,
                    )
                }
                .distinctUntilChanged()
                .collect { (entryId, isPlaying, isLoading) ->
                    if (entryId != null && (isPlaying || isLoading)) {
                        PaintMusicPlaybackService.ensureRunning(appContext)
                    }
                }
        }
    }

    private fun registerNetworkResetCallback() {
        val sdk = sdkHolder.sdk ?: return
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        var lastNetworkId: Long? = null
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val id = network.networkHandle
                        val previous = lastNetworkId
                        lastNetworkId = id
                        if (previous != null && previous != id) {
                            sdk.resetNetworkClients()
                        }
                    }

                    override fun onLost(network: Network) {
                        if (lastNetworkId == network.networkHandle) {
                            sdk.resetNetworkClients()
                        }
                    }
                },
            )
        }
    }

    companion object {
        @Volatile
        private var instance: PaintMusicRuntime? = null

        fun get(context: Context): PaintMusicRuntime {
            return instance ?: synchronized(this) {
                instance ?: PaintMusicRuntime(context.applicationContext as Application)
                    .also { instance = it }
            }
        }
    }
}
