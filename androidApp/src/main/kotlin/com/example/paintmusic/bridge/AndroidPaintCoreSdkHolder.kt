package com.example.paintmusic.bridge

import android.content.Context
import android.os.Build
import android.util.Log
import com.paintcore.NativeBridge
import com.paintcore.PaintCoreSdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Administra una única instancia compartida de [PaintCoreSdk] para catálogo y reproductor.
 *
 * `libpaint_core.so` está compilado para API 26 (Android 8.0, `libaaudio.so`), por lo que
 * en dispositivos API 24-25 [isAvailable] devuelve `false` y la app conserva los puentes
 * compatibles anteriores sin romper el arranque.
 */
internal class AndroidPaintCoreSdkHolder(
    context: Context,
    baseUrl: String = "https://music.youtube.com",
    clientVersion: String = "1.20250101.01.00",
    language: String = "es",
    region: String = "PE",
) {
    val sdk: PaintCoreSdk? = if (isNativeLibrarySupported()) {
        runCatching {
            check(NativeBridge.nativeInitializeAndroidContext(context.applicationContext)) {
                "PaintCore no pudo inicializar el contexto de audio de Android"
            }
            PaintCoreSdk(
                baseUrl = baseUrl,
                clientVersion = clientVersion,
                language = language,
                region = region,
            ).also { instance ->
                val cacheRoot = context.applicationContext.cacheDir
                instance.configureJscCacheDir(java.io.File(cacheRoot, "paint_core_ejs").absolutePath)
                instance.configureAudioCache(
                    directory = java.io.File(cacheRoot, "audio_cache").absolutePath,
                    enabled = true,
                    maxBytes = 512L * 1024L * 1024L,
                )
                val storedSources = com.example.paintmusic.auth.AndroidUserSourcesStore(
                    context.applicationContext,
                ).load()
                runCatching {
                    instance.configureUserSources(storedSources.enabled, storedSources.sources)
                }.onFailure { error ->
                    Log.w(TAG, "No se pudieron aplicar las fuentes externas guardadas", error)
                }
                val offsetsPath = java.io.File(context.applicationContext.filesDir, "lyrics_offsets.json").absolutePath
                closingScope.launch {
                    runCatching { instance.openLyricsOffsetStore(offsetsPath) }
                        .onFailure { error -> Log.w(TAG, "No se pudo abrir el almacén de offsets de letras", error) }
                }
            }
        }.onFailure { error ->
            Log.w(TAG, "No se pudo instanciar PaintCoreSdk", error)
        }.getOrNull()
    } else {
        null
    }

    val isAvailable: Boolean
        get() = sdk != null

    /** Cierra el SDK fuera del hilo principal para no bloquear `MainActivity.onDestroy()`. */
    fun closeAsync() {
        val instance = sdk ?: return
        closingScope.launch {
            runCatching { instance.close() }
                .onFailure { error -> Log.w(TAG, "Error al cerrar PaintCoreSdk", error) }
        }
    }

    companion object {
        private const val TAG = "PaintCoreSdkHolder"
        private val closingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val nativeLoaded: Boolean by lazy {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                false
            } else {
                try {
                    System.loadLibrary("paint_core")
                    true
                } catch (error: UnsatisfiedLinkError) {
                    Log.w(TAG, "libpaint_core.so no está disponible en este dispositivo", error)
                    false
                }
            }
        }

        fun isNativeLibrarySupported(): Boolean = nativeLoaded
    }
}
