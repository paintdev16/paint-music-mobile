package com.example.paintmusic.bridge

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

internal class AndroidPaintMusicLibrary(private val preferences: SharedPreferences) {
    private val favorites = MutableStateFlow(readList(FAVORITES, ::decodeTrack))
    private val searches = MutableStateFlow(readList(SEARCHES) { array, index -> array.getString(index) })
    private val playlists = MutableStateFlow(readList(PLAYLISTS, ::decodePlaylist))
    private val playlistTracks = MutableStateFlow(readList(PLAYLIST_TRACKS, ::decodeTrack))
    private val history = MutableStateFlow(readList(HISTORY, ::decodeTrack))
    private val historyTimestamps = readLongMap(HISTORY_TIMESTAMPS).toMutableMap()
    private val downloads = MutableStateFlow(readList(DOWNLOADS, ::decodeTrack))
    private val speedDialPinsList = MutableStateFlow(readList(SPEED_DIAL_PINS) { array, index -> array.getString(index) })
    private val _speedDialPinnedIds = MutableStateFlow(speedDialPinsList.value.toSet())
    private val savedDurations = (downloads.value + history.value + playlistTracks.value + favorites.value)
        .filter { it.durationSec > 0 }
        .associate { it.id to it.durationSec }
        .toMutableMap()
    private val favoriteIds = MutableStateFlow(favorites.value.mapTo(mutableSetOf()) { it.id }.toSet())

    val favoriteTrackIds = favoriteIds.asStateFlow()
    val recentSearches = searches.asStateFlow()
    val savedPlaylists = playlists.asStateFlow()
    val listeningHistory = history.asStateFlow()
    val speedDialPinnedIds = _speedDialPinnedIds.asStateFlow()

    fun speedDialPinnedIdList(): List<String> = speedDialPinsList.value

    @Synchronized
    fun toggleSpeedDialPin(itemId: String): Boolean {
        val clean = itemId.trim()
        if (clean.isEmpty()) return false
        val current = speedDialPinsList.value
        val pinned: Boolean
        val next = if (clean in current) {
            pinned = false
            current.filterNot { it == clean }
        } else {
            pinned = true
            (listOf(clean) + current).distinct().take(MAX_SPEED_DIAL_PINS)
        }
        writeList(SPEED_DIAL_PINS, next)
        speedDialPinsList.value = next
        _speedDialPinnedIds.value = next.toSet()
        return pinned
    }

    fun favoriteTracks(): List<TrackUi> = favorites.value

    fun downloadedTracks(): List<TrackUi> = downloads.value

    fun recentRecommendationIds(chipId: String): List<String> =
        readList("recommendations_$chipId") { array, index -> array.getString(index) }

    fun saveRecommendationIds(chipId: String, ids: List<String>) {
        writeList("recommendations_$chipId", ids)
    }

    @Synchronized
    fun setDownloaded(track: TrackUi, saved: Boolean) {
        val others = downloads.value.filterNot { it.id == track.id }
        val next = if (saved) listOf(withKnownDuration(track)) + others else others
        writeList(DOWNLOADS, next.map(::encodeTrack))
        downloads.value = next
    }

    @Synchronized
    fun durationFor(id: String): Int? = savedDurations[id]

    @Synchronized
    fun updateDuration(id: String, seconds: Int) {
        if (seconds <= 0 || savedDurations[id] == seconds) return
        val editor = preferences.edit()
        var changed = false
        fun update(key: String, tracks: MutableStateFlow<List<TrackUi>>) {
            val index = tracks.value.indexOfFirst { it.id == id }
            if (index < 0) return
            val updated = tracks.value.toMutableList()
            updated[index] = updated[index].copy(durationSec = seconds)
            editor.putString(key, JSONArray(updated.map(::encodeTrack)).toString())
            tracks.value = updated
            changed = true
        }
        update(FAVORITES, favorites)
        update(PLAYLIST_TRACKS, playlistTracks)
        update(HISTORY, history)
        update(DOWNLOADS, downloads)
        if (changed) {
            savedDurations[id] = seconds
            editor.apply()
        }
    }

    private fun withKnownDuration(track: TrackUi): TrackUi {
        val duration = savedDurations[track.id] ?: track.durationSec.takeIf { it > 0 } ?: return track
        savedDurations[track.id] = duration
        return track.copy(durationSec = duration)
    }
    fun getTrack(id: String): TrackUi? =
        favorites.value.firstOrNull { it.id == id }
            ?: playlistTracks.value.firstOrNull { it.id == id }
            ?: history.value.firstOrNull { it.id == id }
            ?: downloads.value.firstOrNull { it.id == id }

    fun getPlaylist(id: String): PlaylistUi? = playlists.value.firstOrNull { it.id == id }

    @Synchronized
    fun toggleFavorite(track: TrackUi): Boolean {
        val remaining = favorites.value.filterNot { it.id == track.id }
        val added = remaining.size == favorites.value.size
        val next = if (added) listOf(withKnownDuration(track).copy(isFavorite = true)) + remaining else remaining
        writeList(FAVORITES, next.map(::encodeTrack))
        favorites.value = next
        favoriteIds.value = next.map { it.id }.toSet()
        return added
    }

    /** Elimina un favorito local por ID aunque la pista no esté en caché. */
    @Synchronized
    fun removeFavoriteById(id: String): Boolean {
        val remaining = favorites.value.filterNot { it.id == id }
        if (remaining.size == favorites.value.size) return false
        writeList(FAVORITES, remaining.map(::encodeTrack))
        favorites.value = remaining
        favoriteIds.value = remaining.map { it.id }.toSet()
        return true
    }

    @Synchronized
    fun recordSearch(query: String) {
        val cleaned = query.trim().take(MAX_SEARCH_LENGTH)
        if (cleaned.isEmpty()) return
        updateSearches((listOf(cleaned) + searches.value.filterNot { it.equals(cleaned, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES))
    }

    @Synchronized
    fun removeRecentSearch(query: String) {
        updateSearches(searches.value.filterNot { it.equals(query, ignoreCase = true) })
    }

    @Synchronized
    fun createPlaylist(title: String, description: String): PlaylistUi {
        val playlist = PlaylistUi(
            id = "pl_local_${UUID.randomUUID()}",
            title = title.trim(),
            description = description.trim(),
            author = "Mi biblioteca",
            palette = LocalArtwork,
            trackIds = emptyList(),
            isUserSaved = true,
        )
        val next = listOf(playlist) + playlists.value
        writeList(PLAYLISTS, next.map(::encodePlaylist))
        playlists.value = next
        return playlist
    }

    @Synchronized
    fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean {
        val playlist = getPlaylist(playlistId) ?: return false
        if (track.id in playlist.trackIds) return false
        val updated = playlist.copy(trackIds = playlist.trackIds + track.id)
        val nextPlaylists = playlists.value.map { if (it.id == playlistId) updated else it }
        val nextTracks = listOf(withKnownDuration(track)) + playlistTracks.value.filterNot { it.id == track.id }
        preferences.edit()
            .putString(PLAYLISTS, JSONArray(nextPlaylists.map(::encodePlaylist)).toString())
            .putString(PLAYLIST_TRACKS, JSONArray(nextTracks.map(::encodeTrack)).toString())
            .apply()
        playlistTracks.value = nextTracks
        playlists.value = nextPlaylists
        return true
    }

    @Synchronized
    fun recordPlayback(track: TrackUi) {
        val nowMs = System.currentTimeMillis()
        val stored = withKnownDuration(track)
        val next = (listOf(stored) + history.value.filterNot { it.id == track.id }).take(MAX_HISTORY)
        historyTimestamps[track.id] = nowMs
        if (historyTimestamps.size > MAX_HISTORY_TIMESTAMPS) {
            val oldestKeys = historyTimestamps.entries
                .sortedBy { it.value }
                .take(historyTimestamps.size - MAX_HISTORY_TIMESTAMPS)
                .map { it.key }
            oldestKeys.forEach(historyTimestamps::remove)
        }
        preferences.edit()
            .putString(HISTORY, JSONArray(next.map(::encodeTrack)).toString())
            .putString(HISTORY_TIMESTAMPS, JSONObject(historyTimestamps as Map<*, *>).toString())
            .apply()
        history.value = next
    }

    /**
     * Devuelve canciones con fecha real registrada de última escucha igual o mayor a [minAgeDays].
     * No inventa fechas para elementos heredados sin timestamp.
     */
    @Synchronized
    fun forgottenFavoriteCandidates(
        nowMs: Long = System.currentTimeMillis(),
        minAgeDays: Int = 90,
        excludeIds: Set<String> = emptySet(),
    ): List<TrackUi> {
        val cutoffMs = nowMs - minAgeDays.toLong() * 86_400_000L
        val pool = (favorites.value + history.value).distinctBy { it.id }
        val eligible = pool
            .mapNotNull { track ->
                val playedAt = historyTimestamps[track.id] ?: return@mapNotNull null
                if (playedAt > cutoffMs || track.id in excludeIds) return@mapNotNull null
                track to playedAt
            }
            .sortedBy { it.second }
        val seenArtists = mutableSetOf<String>()
        val varied = mutableListOf<TrackUi>()
        val remainder = mutableListOf<TrackUi>()
        eligible.forEach { (track, _) ->
            val artist = (track.primaryArtistName ?: track.artistName).trim().lowercase()
            if (artist.isNotEmpty() && seenArtists.add(artist)) varied += track else remainder += track
        }
        return (varied + remainder).take(MAX_FORGOTTEN)
    }

    private fun readLongMap(key: String): Map<String, Long> {
        val raw = preferences.getString(key, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val ts = obj.optLong(id, 0L)
                    if (ts > 0L) put(id, ts)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun updateSearches(next: List<String>) {
        if (next == searches.value) return
        writeList(SEARCHES, next)
        searches.value = next
    }

    private fun writeList(key: String, values: List<Any>) {
        preferences.edit().putString(key, JSONArray(values).toString()).apply()
    }

    private fun <T> readList(key: String, decode: (JSONArray, Int) -> T): List<T> {
        val stored = preferences.getString(key, null) ?: return emptyList()
        val array = try {
            JSONArray(stored)
        } catch (_: JSONException) {
            return emptyList()
        }
        return buildList {
            for (index in 0 until array.length()) {
                try {
                    add(decode(array, index))
                } catch (_: JSONException) {
                    continue
                }
            }
        }
    }

    private fun encodeTrack(track: TrackUi) = JSONObject().apply {
        put("id", track.id)
        put("title", track.title)
        put("artist", track.artistName)
        put("artistId", track.artistId)
        put("album", track.albumTitle)
        put("albumId", track.albumId)
        put("duration", track.durationSec)
        put("playCount", track.playCountText)
        put("palette", encodePalette(track.palette))
        put("thumbnail", track.thumbnailUrl)
        put("explicit", track.isExplicit)
        put("mood", track.moodTag)
        put("primaryArtist", track.primaryArtistName)
    }

    private fun decodeTrack(array: JSONArray, index: Int): TrackUi {
        val data = array.getJSONObject(index)
        return TrackUi(
            id = data.getString("id"),
            title = data.getString("title"),
            artistName = data.optString("artist"),
            artistId = data.optString("artistId"),
            albumTitle = data.optString("album"),
            albumId = data.optString("albumId"),
            durationSec = data.optInt("duration").coerceAtLeast(0),
            playCountText = data.optString("playCount"),
            palette = decodePalette(data),
            thumbnailUrl = data.optString("thumbnail").ifBlank { null },
            isExplicit = data.optBoolean("explicit"),
            moodTag = data.optString("mood").ifBlank { "Para ti" },
            primaryArtistName = data.optString("primaryArtist").ifBlank { null },
        )
    }

    private fun encodePlaylist(playlist: PlaylistUi) = JSONObject().apply {
        put("id", playlist.id)
        put("title", playlist.title)
        put("description", playlist.description)
        put("tracks", JSONArray(playlist.trackIds))
    }

    private fun decodePlaylist(array: JSONArray, index: Int): PlaylistUi {
        val data = array.getJSONObject(index)
        val ids = data.getJSONArray("tracks")
        return PlaylistUi(
            id = data.getString("id"),
            title = data.getString("title"),
            author = "Mi biblioteca",
            description = data.optString("description"),
            palette = LocalArtwork,
            trackIds = List(ids.length()) { ids.getString(it) },
            isUserSaved = true,
        )
    }

    private fun encodePalette(palette: CoverPalette) =
        JSONArray(listOf(palette.start, palette.middle, palette.end, palette.accent).map { it.toArgb() })

    private fun decodePalette(data: JSONObject): CoverPalette {
        val colors = data.optJSONArray("palette") ?: return LocalArtwork
        return CoverPalette(
            Color(colors.getInt(0)),
            Color(colors.getInt(1)),
            Color(colors.getInt(2)),
            Color(colors.getInt(3)),
        )
    }

    companion object {
        private const val FAVORITES = "favorites"
        private const val SEARCHES = "searches"
        private const val PLAYLISTS = "playlists"
        private const val PLAYLIST_TRACKS = "playlist_tracks"
        private const val HISTORY = "history"
        private const val HISTORY_TIMESTAMPS = "history_timestamps"
        private const val DOWNLOADS = "downloads"
        private const val SPEED_DIAL_PINS = "speed_dial_pins"
        private const val MAX_SPEED_DIAL_PINS = 27
        private const val MAX_SEARCH_LENGTH = 250
        private const val MAX_RECENT_SEARCHES = 16
        private const val MAX_HISTORY = 100
        private const val MAX_HISTORY_TIMESTAMPS = 500
        private const val MAX_FORGOTTEN = 20

        val LocalArtwork = CoverPalette(Color(0xFF294D73), Color(0xFF384F68), Color(0xFF342D58), Color(0xFF8CCBEC))
    }
}
