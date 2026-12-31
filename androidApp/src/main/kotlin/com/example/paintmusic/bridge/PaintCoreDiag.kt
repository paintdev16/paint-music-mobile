package com.example.paintmusic.bridge

import android.util.Log

/**
 * Registro estructurado para diagnóstico del subsistema de descargas sin exponer
 * credenciales, cookies ni URLs firmadas.
 */
internal object PaintCoreDiag {
    private const val TAG = "PaintCoreDiag"
    private val urlRegex = Regex("""https?://\S+""")
    private val sensitiveParamRegex = Regex("""(?i)(sapisid|sid|cookie|authorization|token|sig|signature|expire)=[^\s&;]+""")

    fun info(phase: String, message: String, mediaId: String? = null) {
        Log.i(TAG, format(phase, mediaId, null, message))
    }

    fun warn(phase: String, message: String, mediaId: String? = null, errorKind: String? = null, error: Throwable? = null) {
        val formatted = format(phase, mediaId, errorKind, message)
        if (error != null) Log.w(TAG, formatted, error) else Log.w(TAG, formatted)
    }

    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(urlRegex, "<url>")
            .replace(sensitiveParamRegex, "$1=<redacted>")
            .take(300)
    }

    private fun format(phase: String, mediaId: String?, errorKind: String?, message: String): String = buildString {
        append("phase=").append(phase)
        if (!mediaId.isNullOrBlank()) append(" media=").append(mediaId)
        if (!errorKind.isNullOrBlank()) append(" kind=").append(errorKind)
        append(" msg=").append(sanitize(message))
    }
}
