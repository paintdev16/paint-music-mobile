package com.example.paintmusic.bridge

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.TrackUi
import org.json.JSONArray
import org.json.JSONObject

internal data class SavedPlaybackSession(
    val current: TrackUi,
    val positionMs: Long,
    val upNext: List<TrackUi> = emptyList(),
    val repeatMode: RepeatModeUi = RepeatModeUi.OFF,
    val shuffleEnabled: Boolean = false,
    val autoplayEnabled: Boolean = true,
)

/**
 * Persiste la última pista, posición y cola manual en `SharedPreferences` para
 * restaurarla en pausa al reabrir la app (mismo patrón que YouTube Music).
 */
internal class AndroidPlaybackStateStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun save(session: SavedPlaybackSession) {
        runCatching {
            val root = JSONObject()
                .put("current", encodeTrack(session.current))
                .put("positionMs", session.positionMs.coerceAtLeast(0L))
                .put("upNext", JSONArray(session.upNext.take(MAX_UP_NEXT).map(::encodeTrack)))
                .put("repeatMode", session.repeatMode.name)
                .put("shuffleEnabled", session.shuffleEnabled)
                .put("autoplayEnabled", session.autoplayEnabled)
            prefs.edit().putString(KEY_STATE, root.toString()).apply()
        }
    }

    @Synchronized
    fun load(): SavedPlaybackSession? {
        val raw = prefs.getString(KEY_STATE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val current = decodeTrack(root.getJSONObject("current"))
            val positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L)
            val upNextArr = root.optJSONArray("upNext") ?: JSONArray()
            val upNext = buildList {
                for (i in 0 until upNextArr.length()) {
                    val obj = upNextArr.optJSONObject(i) ?: continue
                    runCatching { decodeTrack(obj) }.getOrNull()?.let(::add)
                }
            }
            val repeatMode = root.optString("repeatMode", RepeatModeUi.OFF.name)
                .let { name -> RepeatModeUi.entries.firstOrNull { it.name == name } ?: RepeatModeUi.OFF }
            SavedPlaybackSession(
                current = current,
                positionMs = positionMs,
                upNext = upNext,
                repeatMode = repeatMode,
                shuffleEnabled = root.optBoolean("shuffleEnabled", false),
                autoplayEnabled = root.optBoolean("autoplayEnabled", true),
            )
        }.onFailure {
            clear()
        }.getOrNull()
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_STATE).apply()
    }

    private fun encodeTrack(track: TrackUi): JSONObject = JSONObject()
        .put("id", track.id)
        .put("title", track.title)
        .put("artistName", track.artistName)
        .put("artistId", track.artistId)
        .put("albumTitle", track.albumTitle)
        .put("albumId", track.albumId)
        .put("durationSec", track.durationSec.coerceAtLeast(0))
        .put("playCountText", track.playCountText)
        .put("thumbnailUrl", track.thumbnailUrl ?: JSONObject.NULL)
        .put("isFavorite", track.isFavorite)
        .put("isExplicit", track.isExplicit)
        .put("moodTag", track.moodTag)
        .put("primaryArtistName", track.primaryArtistName ?: JSONObject.NULL)
        .put("start", track.palette.start.toArgb())
        .put("middle", track.palette.middle.toArgb())
        .put("end", track.palette.end.toArgb())
        .put("accent", track.palette.accent.toArgb())

    private fun decodeTrack(json: JSONObject): TrackUi = TrackUi(
        id = json.getString("id"),
        title = json.getString("title"),
        artistName = json.optString("artistName", ""),
        artistId = json.optString("artistId", ""),
        albumTitle = json.optString("albumTitle", ""),
        albumId = json.optString("albumId", ""),
        durationSec = json.optInt("durationSec", 0).coerceAtLeast(0),
        playCountText = json.optString("playCountText", ""),
        palette = CoverPalette(
            start = Color(json.optInt("start", Color(0xFF4C1D95).toArgb())),
            middle = Color(json.optInt("middle", Color(0xFF8B5CF6).toArgb())),
            end = Color(json.optInt("end", Color(0xFFEC4899).toArgb())),
            accent = Color(json.optInt("accent", Color(0xFF22D3EE).toArgb())),
        ),
        thumbnailUrl = json.optString("thumbnailUrl").takeIf { !json.isNull("thumbnailUrl") && it.isNotBlank() },
        isFavorite = json.optBoolean("isFavorite", false),
        isExplicit = json.optBoolean("isExplicit", false),
        moodTag = json.optString("moodTag", "Para ti"),
        primaryArtistName = json.optString("primaryArtistName")
            .takeIf { !json.isNull("primaryArtistName") && it.isNotBlank() },
    )

    companion object {
        private const val PREFS_NAME = "paint_music_playback_state"
        private const val KEY_STATE = "last_playback_session"
        private const val MAX_UP_NEXT = 50
    }
}
