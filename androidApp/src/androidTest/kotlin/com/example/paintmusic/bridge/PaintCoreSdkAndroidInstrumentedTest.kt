package com.example.paintmusic.bridge

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.auth.AndroidPaintCoreAuthController
import com.example.paintmusic.core.bridge.MediaVolumeControl
import com.paintcore.SessionState
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PaintCoreSdkAndroidInstrumentedTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun verifiesSearchPlaybackQueueAndAudioBackendOnDevice(): Unit = runBlocking {
        val wav1 = writeSyntheticWav(File(context.cacheDir, "test_tone_1.wav"), freqHz = 440.0, durationSec = 4)
        val wav2 = writeSyntheticWav(File(context.cacheDir, "test_tone_2.wav"), freqHz = 660.0, durationSec = 4)

        val server = startMockInnerTubeServer()
        val holder = AndroidPaintCoreSdkHolder(
            context = context,
            baseUrl = "http://127.0.0.1:${server.localPort}",
            clientVersion = "1.test",
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val streams = AndroidStreamResolver(scope, fetch = { null })
        val catalog = AndroidPaintCoreCatalogGateway(holder.sdk, streams)
        val controller = AndroidPaintCorePlaybackController(context, holder.sdk, catalog, streams)

        try {
            controller.setAutoplay(false)
            assertTrue(holder.isAvailable, "libpaint_core.so debe cargarse en arm64-v8a API 26+")
            val sdk = assertNotNull(holder.sdk)

            // 1. Verificar búsqueda tipada con PaintCoreSdk + AndroidPaintCoreCatalogGateway
            val searchHits = withTimeout(10_000L) {
                catalog.searchCatalogAsync("Pista Sintética", SearchCategory.ALL)
            }
            assertTrue(
                searchHits.any { it is SearchHitUi.TrackHit && it.track.id == "Kr4EQDVETuA" },
                "La búsqueda debe devolver la pista del servidor local a través de PaintCoreSdk",
            )
            assertEquals(4, searchHits.filterIsInstance<SearchHitUi.TrackHit>().single().track.durationSec)

            // 2. Verificar apertura del backend de audio en PaintCoreSdk
            assertTrue(
                withTimeout(10_000L) { controller.awaitPlayerReady() },
                "Debe abrir el reproductor nativo de PaintCore: ${controller.sdkOpenError}",
            )

            val track1 = syntheticTrack("Kr4EQDVETuA", "Tono Uno 440Hz")
            val track2 = syntheticTrack("lYBUbBu4W08", "Tono Dos 660Hz")

            // 3. Reproducción + cola con dos pistas sintéticas locales
            assertTrue(controller.playLocalFile(wav1.absolutePath, track1))
            assertTrue(controller.enqueueLocalFile(wav2.absolutePath, track2))

            withTimeout(8_000L) {
                controller.state.first {
                    it.current?.track?.id == track1.id &&
                        it.isPlaying &&
                        it.upNext.any { entry -> entry.track.id == track2.id }
                }
            }

            // 4. La cola y el avance deben provenir del reproductor nativo.
            val coreSnapshot = sdk.snapshot()
            val uiState = controller.state.value
            assertEquals(track1.id, coreSnapshot.current?.videoId)
            assertEquals(
                coreSnapshot.upNext.ifEmpty { coreSnapshot.queue }.map { it.videoId },
                uiState.upNext.map { it.track.id },
                "La cola visible debe coincidir exactamente con la cola del core",
            )
            withTimeout(5_000L) {
                sdk.playbackState.first { it != null && it.positionMs > 0L }
            }

            // 5. Pausa y reanudación
            controller.togglePlayPause()
            withTimeout(5_000L) {
                controller.state.first { !it.isPlaying }
            }
            assertFalse(controller.state.value.isPlaying)

            controller.togglePlayPause()
            withTimeout(5_000L) {
                controller.state.first { it.isPlaying }
            }
            assertTrue(controller.state.value.isPlaying)

            // 6. Seek
            controller.seekToMillis(2_000L)
            withTimeout(5_000L) {
                controller.state.first { it.positionSec >= 1 }
            }
            assertTrue(controller.state.value.positionSec >= 1, "El seek debe actualizar la posición")

            // 7. Repetición y aleatorio
            controller.setRepeatMode(RepeatModeUi.QUEUE)
            withTimeout(5_000L) {
                controller.state.first { it.repeatMode == RepeatModeUi.QUEUE }
            }
            assertEquals(RepeatModeUi.QUEUE, controller.state.value.repeatMode)

            // 8. Avance a la segunda pista y verificación de played/current
            controller.skipNext()
            withTimeout(8_000L) {
                controller.state.first {
                    it.current?.track?.id == track2.id &&
                        it.played.any { p -> p.track.id == track1.id }
                }
            }
            assertEquals(track2.id, sdk.snapshot().current?.videoId)
            assertEquals(2, controller.state.value.queueSize)

            // 9. Regreso a la pista anterior
            delay(300L)
            controller.skipPrevious()
            withTimeout(8_000L) {
                controller.state.first { it.current?.track?.id == track1.id }
            }
            Log.i(TAG, "ANDROID_SDK_INSTRUMENTED_OK: reproducción nativa verificada")
        } finally {
            controller.release()
            holder.closeAsync()
            scope.cancel()
            runCatching { server.close() }
            wav1.delete()
            wav2.delete()
        }
    }

    @Test
    fun reopensPlaysAndRemovesDownload(): Unit = runBlocking {
        val name = "download_test_${UUID.randomUUID()}"
        val root = File(context.cacheDir, name).apply { mkdirs() }
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val track = syntheticTrack("tone0000001", "Tono descargado")
        // Nombre estable de PaintCore para tone0000001 en el índice offline.
        val fileName = "m-7a6e5ada5a1993f0dbe1d02eafbee09ae61d8073821be51522e369615e7402e5.media"
        val wav = writeSyntheticWav(File(root, fileName), 330.0, 5)
        val index = File(root, "index.json")
        index.writeText("""{"${track.id}":{"media_id":"${track.id}","file_name":"$fileName","bytes":${wav.length()},"content_type":"audio/wav"}}""")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val holder = AndroidPaintCoreSdkHolder(context, baseUrl = "http://127.0.0.1:1")
        AndroidPaintMusicLibrary(prefs).setDownloaded(track, true)
        val library = AndroidPaintMusicLibrary(prefs)
        val settings = AndroidAppSettingsController(context, library, holder.sdk, scope, offlineDir = root)
        val streams = AndroidStreamResolver(scope, fetch = { null })
        val catalog = AndroidPaintCoreCatalogGateway(holder.sdk, streams, library = library)
        val controller = AndroidPaintCorePlaybackController(
            context, holder.sdk, catalog, streams, localFileFor = settings::downloadPath,
            offlineMode = { settings.state.value.offline.offlineModeEnabled },
        )
        try {
            val sdk = assertNotNull(holder.sdk)
            controller.setAutoplay(false)
            withTimeout(10_000L) {
                assertTrue(controller.awaitPlayerReady())
                settings.state.first { it.offline.offlineTracks.singleOrNull()?.id == track.id }
                assertEquals(wav.absolutePath, settings.downloadPath(track))
                controller.playTracks(listOf(track))
                controller.state.first { it.current?.track?.id == track.id && it.isPlaying }
                sdk.playbackState.first { it != null && it.positionMs > 0L }
                controller.stop()
                controller.state.first { !it.isPlaying }
                settings.removeDownload(track)
                settings.state.first { !it.offline.isBusy && it.offline.offlineTracks.isEmpty() }
            }
            assertFalse(wav.exists())
            assertTrue(AndroidPaintMusicLibrary(prefs).downloadedTracks().isEmpty())
        } finally {
            controller.release()
            holder.closeAsync()
            scope.cancel()
            wav.delete()
            index.delete()
            root.delete()
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun importsAndReopensLocalAudioThroughPaintCore(): Unit = runBlocking {
        val name = "library_test_${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val library = AndroidPaintMusicLibrary(preferences)
        val localAudio = AndroidLocalAudio(context)
        val wav = writeSyntheticWav(File(context.cacheDir, "$name.wav"), freqHz = 523.0, durationSec = 6)
        val secondWav = writeSyntheticWav(File(context.cacheDir, "${name}_next.wav"), freqHz = 587.0, durationSec = 6)
        val holder = AndroidPaintCoreSdkHolder(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val streams = AndroidStreamResolver(scope, fetch = { null })
        val catalog = AndroidPaintCoreCatalogGateway(holder.sdk, streams, library = library)
        var systemIndex = 6
        var volumePanelRequests = 0
        val controller = AndroidPaintCorePlaybackController(
            context, holder.sdk, catalog, streams, localFileFor = localAudio::pathFor,
            mediaVolume = MediaVolumeControl(0, 10, { systemIndex }) { volumePanelRequests++ },
        )
        var importedFile: File? = null
        var secondImportedFile: File? = null

        try {
            controller.setAutoplay(false)
            assertTrue(withTimeout(10_000L) { controller.awaitPlayerReady() })
            val sdk = assertNotNull(holder.sdk)
            val track = localAudio.import(Uri.fromFile(wav))
            assertEquals(0, track.durationSec)
            catalog.cacheTrack(track)
            assertTrue(catalog.toggleFavorite(track.id))
            val playlist = catalog.createPlaylist("Prueba local", "")
            assertTrue(catalog.appendToPlaylist(playlist.id, track))
            library.recordPlayback(track)
            importedFile = File(assertNotNull(localAudio.pathFor(track)))
            val secondTrack = localAudio.import(Uri.fromFile(secondWav))
            secondImportedFile = File(assertNotNull(localAudio.pathFor(secondTrack)))
            assertTrue(controller.enqueueLocalFile(secondImportedFile.absolutePath, secondTrack))
            assertEquals(1, sdk.snapshot().queue.size)
            controller.playTracks(listOf(track, secondTrack))
            withTimeout(8_000L) {
                controller.state.first {
                    it.current?.track?.id == track.id && it.isPlaying &&
                        it.upNext.any { entry -> entry.track.id == secondTrack.id }
                }
                sdk.playbackState.first { it != null && it.positionMs > 0L }
            }
            assertEquals(1, sdk.snapshot().queue.size)

            assertEquals(0.6f, controller.state.value.audioSettings.volume)
            val initialGain = sdk.snapshot().volume
            controller.showVolumePanel()
            assertEquals(1, volumePanelRequests)
            assertEquals(6, systemIndex)
            systemIndex = 3
            controller.refreshVolume()
            controller.setCrossfadeMillis(2_000L)
            withTimeout(5_000L) {
                controller.state.first { it.audioSettings.crossfadeMillis == 2_000L }
            }
            assertEquals(initialGain, sdk.snapshot().volume)
            assertEquals(0.3f, controller.state.value.audioSettings.volume)

            withTimeout(5_000L) {
                controller.state.first { it.current?.track?.durationSec == 6 }
            }
            catalog.cacheTrack(track.copy(durationSec = 3))
            assertEquals(6, catalog.getTrack(track.id)?.durationSec)
            assertEquals(6, catalog.trackDurations[track.id])
            assertFalse(catalog.appendToPlaylist(playlist.id, track))
            library.recordPlayback(track)
            library.recordSearch("Música de prueba")
            assertTrue(preferences.edit().commit())

            val reopened = AndroidPaintMusicLibrary(context.getSharedPreferences(name, Context.MODE_PRIVATE))
            val reopenedCatalog = AndroidPaintCoreCatalogGateway(holder.sdk, streams, library = reopened)
            assertEquals(setOf(track.id), reopened.favoriteTrackIds.value)
            assertEquals(6, reopened.favoriteTracks().single().durationSec)
            assertEquals(6, reopened.listeningHistory.value.single().durationSec)
            assertEquals(6, reopenedCatalog.loadPlaylistDetail(playlist.id)?.tracks?.single()?.durationSec)
            assertEquals(track.id, reopened.listeningHistory.value.single().id)
            assertEquals(listOf("Música de prueba"), reopened.recentSearches.value)
            assertEquals(track.id, reopenedCatalog.loadPlaylistDetail(playlist.id)?.tracks?.single()?.id)
            assertEquals(importedFile.absolutePath, localAudio.pathFor(assertNotNull(reopened.getTrack(track.id))))

            controller.stop()
            withTimeout(5_000L) { controller.state.first { !it.isPlaying } }
        } finally {
            controller.release()
            holder.closeAsync()
            scope.cancel()
            wav.delete()
            secondWav.delete()
            importedFile?.delete()
            secondImportedFile?.delete()
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun fillsShortRadioPagesAndAdvancesOnNativeFinish(): Unit = runBlocking {
        val wav = writeSyntheticWav(File(context.cacheDir, "queue_test.wav"), freqHz = 330.0, durationSec = 4)
        val holder = AndroidPaintCoreSdkHolder(context = context, baseUrl = "http://127.0.0.1:1", clientVersion = "1.test")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val streams = AndroidStreamResolver(scope, fetch = { null })
        val catalog = AndroidPaintCoreCatalogGateway(holder.sdk, streams)
        val tracks = (0..22).map { syntheticTrack(it.toString().padStart(11, '0'), "Tono $it") }
        var restoreLocal = false
        val controller = AndroidPaintCorePlaybackController(
            context, holder.sdk, catalog, streams,
            localFileFor = { if (!restoreLocal && it.id == tracks.first().id) null else wav.absolutePath },
            fetchRadio = { _, cursor ->
                when (cursor) {
                    0L -> AndroidPaintCoreCatalogGateway.RadioPage(tracks.take(5), 1L)
                    1L -> AndroidPaintCoreCatalogGateway.RadioPage(emptyList(), 2L)
                    2L -> AndroidPaintCoreCatalogGateway.RadioPage(tracks.subList(5, 11), 3L)
                    else -> AndroidPaintCoreCatalogGateway.RadioPage(tracks.drop(10), 0L)
                }
            },
        )
        try {
            assertTrue(controller.awaitPlayerReady())
            val sdk = assertNotNull(holder.sdk)
            sdk.playLocalFile(wav.absolutePath, tracks.first().id, "Inicio")
            val loaded = withTimeout(3500L) {
                controller.state.first { it.isPlaying && it.autoplayQueue.size == 22 }
            }
            assertEquals(tracks.drop(1).map { it.id }, loaded.autoplayQueue.map { it.track.id })
            controller.removeFromQueue(loaded.autoplayQueue.first().entryId)
            withTimeout(3000L) {
                sdk.playbackState.first { it?.queue?.firstOrNull()?.videoId == tracks[2].id }
            }
            withTimeout(8000L) {
                controller.state.first { it.isPlaying && it.current?.track?.id == tracks[2].id }
            }
            assertEquals(tracks[2].id, sdk.snapshot().current?.videoId)
            val advanced = withTimeout(3000L) {
                controller.state.first { it.played.singleOrNull()?.track?.id == tracks[0].id && it.queueSize == 22 }
            }
            controller.setAutoplay(false)
            assertTrue(controller.state.value.autoplayQueue.isEmpty())
            // El archivo inicial se registró directamente en el SDK. Usar una fuente local
            // también al volver a esa entrada, sin resolver audio externo.
            restoreLocal = true
            controller.playQueueEntry(advanced.played.single().entryId)
            withTimeout(5000L) {
                controller.state.first {
                    it.isPlaying && it.current?.track?.id == tracks[0].id &&
                        it.upNext.singleOrNull()?.track?.id == tracks[2].id && it.queueSize == 2
                }
            }
        } finally {
            controller.release()
            holder.closeAsync()
            scope.cancel()
            wav.delete()
        }
    }

    @Test
    fun measuresNativePlaybackAfterSessionActivation(): Unit = runBlocking {
        val realSession = InstrumentationRegistry.getArguments().getString("useSavedSession") == "true"
        val holder = if (realSession) AndroidPaintCoreSdkHolder(context) else
            AndroidPaintCoreSdkHolder(context, baseUrl = "http://127.0.0.1:1")
        val sdk = assertNotNull(holder.sdk)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val streams = AndroidStreamResolver(scope, fetch = { null })
        val catalog = AndroidPaintCoreCatalogGateway(sdk, streams)
        val wav = writeSyntheticWav(File(context.cacheDir, "latency_test.wav"), 330.0, 181)
        val controller = AndroidPaintCorePlaybackController(
            context, sdk, catalog, streams, localFileFor = { wav.absolutePath },
        )
        try {
            assertTrue(controller.awaitPlayerReady())
            if (realSession) {
                val restored = kotlinx.coroutines.CompletableDeferred<Boolean>()
                AndroidPaintCoreAuthController(context, sdk, scope) { restored.complete(it) }
                assertTrue(withTimeout(5000L) { restored.await() })
            } else {
                sdk.activateSession("test", "SAPISID=test-only; SID=fixture", System.currentTimeMillis() + 60000)
            }
            assertEquals(SessionState.Authenticated, sdk.sessionStatus().status)
            val first = syntheticTrack("tone0000001", "Tono A").copy(durationSec = 181)
            val second = first.copy(id = "tone0000002", title = "Tono B")
            suspend fun measure(id: String, position: Long, action: () -> Unit): Long {
                val start = System.nanoTime()
                action()
                withTimeout(5000L) {
                    sdk.playbackState.first { snapshot ->
                        snapshot?.current?.videoId == id && snapshot.state == com.paintcore.PlaybackState.Playing &&
                            snapshot.positionMs in (position + 1)..(position + 1000)
                    }
                }
                return (System.nanoTime() - start) / 1_000_000
            }
            val startMs = measure(first.id, 0) { controller.playTracks(listOf(first, second)) }
            withTimeout(3000L) { controller.state.first { it.isPlaying && it.upNext.isNotEmpty() } }
            val entryId = assertNotNull(sdk.snapshot().current).id
            val targets = listOf(112000L, 18000L, 45000L, 90500L, 136000L, 172000L, 112000L)
            val jumps = targets.map { target ->
                val elapsed = measure(first.id, target) { controller.seekToMillis(target) }
                delay(if (target == 112000L) 1200L else 300L)
                val after = sdk.snapshot()
                assertEquals(entryId, after.current?.id, "Cambio inesperado tras saltar a $target")
                assertTrue(after.positionMs > target + 100, "La posición no avanzó tras saltar a $target")
                elapsed
            }
            assertEquals(SessionState.Authenticated, sdk.sessionStatus().status)
            val nextMs = measure(second.id, 0) { controller.skipNext() }
            val report = "savedSession=$realSession startMs=$startMs jumpsMs=${targets.zip(jumps)} nextMs=$nextMs"
            Log.i(TAG, report)
            InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply {
                putString("stream", report)
            })
            assertTrue(maxOf(startMs, jumps.max(), nextMs) < 1000, report)
        } finally {
            controller.release()
            holder.closeAsync()
            scope.cancel()
            wav.delete()
        }
    }

    @Test
    fun continuousPlaybackPassesOneMinuteWithoutSeeking(): Unit = runBlocking {
        val holder = AndroidPaintCoreSdkHolder(context, baseUrl = "http://127.0.0.1:1")
        val wav = writeSyntheticWav(File(context.cacheDir, "continuous_test.wav"), 0.0, 85)
        try {
            val sdk = assertNotNull(holder.sdk)
            sdk.openPlayer()
            sdk.playLocalFile(wav.absolutePath, "tone0000064", "Continuidad")
            val playing = withTimeout(10_000L) {
                sdk.playbackState.first { it?.state == com.paintcore.PlaybackState.Playing }
            }
            val entry = assertNotNull(playing?.current).id
            withTimeout(90_000L) {
                sdk.playbackState.first { snapshot ->
                    val current = assertNotNull(snapshot)
                    assertEquals(entry, current.current?.id)
                    assertEquals(com.paintcore.PlaybackState.Playing, current.state)
                    current.positionMs >= 75_000
                }
            }
        } finally {
            holder.closeAsync()
            wav.delete()
        }
    }

    private fun syntheticTrack(id: String, title: String): TrackUi = TrackUi(
        id = id,
        title = title,
        artistName = "Sintetizador Test",
        artistId = "art_test",
        albumTitle = "Pruebas Android",
        albumId = "alb_test",
        durationSec = 4,
        playCountText = "Local",
        palette = CoverPalette(Color(0xFF4C1D95), Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF22D3EE)),
    )

    private fun writeSyntheticWav(file: File, freqHz: Double, durationSec: Int): File {
        val sampleRate = 44100
        val numSamples = sampleRate * durationSec
        val dataSize = numSamples * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }
        val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until numSamples) {
            val sample = (sin(2.0 * PI * freqHz * i / sampleRate) * 0.25 * Short.MAX_VALUE).toInt().toShort()
            pcm.putShort(sample)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcm.array())
        }
        return file
    }

    private fun startMockInnerTubeServer(): ServerSocket {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val body = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "title": { "runs": [{ "text": "Canciones" }] },
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "Kr4EQDVETuA" },
                                  "flexColumns": [
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {
                                          "runs": [{
                                            "text": "Pista Sintética",
                                            "navigationEndpoint": {
                                              "watchEndpoint": { "videoId": "Kr4EQDVETuA" }
                                            }
                                          }]
                                        }
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {
                                          "runs": [
                                            { "text": "Canción" },
                                            { "text": " • " },
                                            { "text": "Artista Test" },
                                            { "text": " • " },
                                            { "text": "0:04" }
                                          ]
                                        }
                                      }
                                    }
                                  ]
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                Thread {
                    socket.use { s ->
                        val input = s.getInputStream()
                        val headerBuf = StringBuilder()
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerBuf.append(b.toChar())
                            val len = headerBuf.length
                            if (len >= 4 &&
                                headerBuf[len - 4] == '\r' &&
                                headerBuf[len - 3] == '\n' &&
                                headerBuf[len - 2] == '\r' &&
                                headerBuf[len - 1] == '\n'
                            ) {
                                break
                            }
                        }
                        val contentLength = headerBuf.toString()
                            .lineSequence()
                            .firstOrNull { it.lowercase().startsWith("content-length:") }
                            ?.substringAfter(":")
                            ?.trim()
                            ?.toIntOrNull()
                            ?: 0
                        if (contentLength > 0) {
                            val discard = ByteArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val r = input.read(discard, read, contentLength - read)
                                if (r <= 0) break
                                read += r
                            }
                        }
                        val out = s.getOutputStream()
                        val headers = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        out.write(body)
                        out.flush()
                    }
                }.start()
            }
        }.start()
        return server
    }

    companion object {
        private const val TAG = "PaintCoreSdkTest"
    }
}
