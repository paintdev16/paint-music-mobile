package com.example.paintmusic.bridge

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

object PaintCoreNative {
    val isLoaded: Boolean = try {
        System.loadLibrary("paint_core_android")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun searchSuggestionsJson(query: String): String
    external fun searchCatalogJson(query: String, category: String): String
    external fun radioJson(seed: String, cursor: Long): String
    external fun lyricsJson(title: String, artist: String, durationSec: Int): String
    external fun resolveStreamJson(videoId: String): String
}

internal fun isYoutubeVideoId(id: String): Boolean =
    id.length == 11 && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }

internal suspend fun resolveYoutubeStream(videoId: String): ResolvedStream? =
    withContext(Dispatchers.IO) {
        try {
            val result = JSONObject(PaintCoreNative.resolveStreamJson(videoId))
            val url = result.optString("url")
            if (result.optBoolean("ok") && url.isNotBlank()) {
                ResolvedStream(url, result.optString("user_agent"), result.optInt("duration_sec"))
            } else {
                Log.w("PaintCorePlayer", "El resolvedor no devolvió una fuente para $videoId")
                null
            }
        } catch (_: JSONException) {
            Log.w("PaintCorePlayer", "Respuesta de audio inválida para $videoId")
            null
        }
    }
