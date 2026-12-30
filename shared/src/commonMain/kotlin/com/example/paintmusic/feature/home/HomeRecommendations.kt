package com.example.paintmusic.feature.home

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException

internal const val RecommendationPreviewSize = 4
private const val RecentPlaybackCount = 12
private val spaces = Regex("""\s+""")
private val uploadLabel = Regex(
    """\s*[\[(]\s*(?:audio oficial|official audio|video oficial|vídeo oficial|official (?:music )?video|lyrics?|letra)\s*[\])]$""",
)

// Conserva el nombre de la versión (en vivo, remix, acústico…) y el artista.
internal fun TrackUi.songKey(): String {
    val artist = primaryArtistName?.takeIf { it.isNotBlank() } ?: artistName
    if (title.isBlank() || artist.isBlank() || artist.equals("YouTube Music", ignoreCase = true)) return "id:$id"
    val name = title.trim().lowercase().replace(spaces, " ").replace(uploadLabel, "")
    return artist.trim().lowercase().replace(spaces, " ") + "\n" + name
}

internal suspend fun CatalogGateway.homeRecommendations(
    chipId: String,
    tracks: List<TrackUi>,
    refresh: Boolean,
): List<TrackUi> {
    if (tracks.isEmpty()) return emptyList()
    val shown = recentRecommendationIds(chipId)
    val shownIndex = shown.withIndex().associate { it.value to it.index }
    val lastPreview = shown.take(RecommendationPreviewSize).toSet()
    val history = listeningHistory?.value.orEmpty().take(RecentPlaybackCount)
    val playedIds = history.mapTo(mutableSetOf()) { it.id }
    val playedSongs = history.mapTo(mutableSetOf()) { it.songKey() }
    val ids = mutableSetOf<String>()
    val songs = mutableSetOf<String>()
    val recentlyPlayed = mutableSetOf<String>()

    fun addTrack(track: TrackUi): Boolean {
        if (!ids.add(track.id)) return false
        val key = track.songKey()
        if (!songs.add(key)) return false
        if (track.id in playedIds || key in playedSongs) recentlyPlayed.add(track.id)
        return true
    }

    val pool = tracks.filter(::addTrack).toMutableList()
    // Los filtros mantienen su género. Solo ampliamos Todos al agotar las novedades.
    if (refresh && chipId == homeChips.firstOrNull()?.id &&
        pool.count { it.id !in shownIndex && it.id !in recentlyPlayed } < RecommendationPreviewSize
    ) {
        val seed = shown.firstOrNull { it in ids } ?: pool.first().id
        try {
            relatedHomeTracks(seed).filterTo(pool, ::addTrack)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // La radio es opcional. Sigue disponible el catálogo que ya se cargó.
        }
    }

    // El orden original decide los empates. Reutiliza primero las sugerencias más antiguas.
    val ranked = pool.sortedWith(
        compareBy<TrackUi> { it.id in lastPreview }
            .thenBy { it.id in recentlyPlayed }
            .thenBy { it.id in shownIndex }
            .thenByDescending { shownIndex[it.id] },
    )
    val preview = ranked.take(RecommendationPreviewSize).map { it.id }
    // Una vuelta completa al catálogo antes de volver a priorizar el principio.
    saveRecommendationIds(chipId, (preview + shown).distinct().take(ranked.size))
    return ranked
}
