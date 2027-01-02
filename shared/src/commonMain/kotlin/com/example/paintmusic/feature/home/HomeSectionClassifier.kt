package com.example.paintmusic.feature.home

import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi

private fun String.foldForMatch(): String = trim().lowercase()
    .replace('á', 'a')
    .replace('é', 'e')
    .replace('í', 'i')
    .replace('ó', 'o')
    .replace('ú', 'u')
    .replace('ü', 'u')
    .replace('ñ', 'n')

private fun sectionSlug(raw: String): String =
    raw.foldForMatch().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "section" }

private fun matchesAny(folded: String, vararg phrases: String): Boolean =
    phrases.any { folded.contains(it) }

internal fun isChronologicalHistoryTitle(rawTitle: String?): Boolean {
    val folded = rawTitle?.foldForMatch().orEmpty()
    if (folded.isEmpty()) return false
    return matchesAny(
        folded,
        "volver a escuchar",
        "listen again",
        "recientes",
        "recently played",
        "reproducidas recientemente",
        "historial",
        "listening history",
    )
}

fun isMixTitle(rawTitle: String?): Boolean {
    val folded = rawTitle?.foldForMatch().orEmpty()
    if (folded.isEmpty()) return false
    return matchesAny(
        folded,
        "supermix",
        "mi mix",
        "my mix",
        "replay mix",
        "discover mix",
        "mix de descubrimientos",
        "new release mix",
        "mix de novedades",
        "mixes para ti",
        "mixed for you",
        "mix personalizado",
    )
}

fun classifyHomeSection(
    index: Int,
    rawTitle: String?,
    items: List<HomeItemUi>,
    source: HomeFeedSource,
): HomeSectionUi {
    val title = rawTitle?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitleFor(items)
    val folded = title.foldForMatch()

    val artistCount = items.count { it is HomeItemUi.ArtistItem }
    val albumCount = items.count { it is HomeItemUi.AlbumItem }
    val playlistCount = items.count { it is HomeItemUi.PlaylistItem }
    val radioCount = items.count { it is HomeItemUi.RadioItem }
    val videoCount = items.count { it is HomeItemUi.VideoItem }
    val trackCount = items.count { it is HomeItemUi.TrackItem }
    val podcastCount = items.count { it is HomeItemUi.PodcastShowItem }
    val episodeCount = items.count { it is HomeItemUi.PodcastEpisodeItem }
    val total = items.size.coerceAtLeast(1)

    val allArtists = artistCount == total
    val allAlbums = albumCount == total
    val allPlaylists = playlistCount == total
    val allRadios = radioCount == total
    val allPodcasts = podcastCount == total
    val allEpisodes = episodeCount == total
    val allVideos = videoCount == total
    val mostlyTracks = (trackCount + videoCount) * 2 >= total && (trackCount + videoCount) > 0

    // Primero señales estructurales y de contenido; luego pistas multilingües del título.
    val type = when {
        isChronologicalHistoryTitle(folded) -> HomeSectionType.CHRONOLOGICAL_HISTORY
        matchesAny(folded, "favoritos olvidados", "forgotten favorites", "old favorites") ->
            HomeSectionType.FORGOTTEN_FAVORITES
        matchesAny(folded, "selecciones rapidas", "seleccion rapida", "quick picks", "elecciones rapidas") ->
            HomeSectionType.QUICK_PICKS
        matchesAny(folded, "acceso rapido", "speed dial") ->
            HomeSectionType.QUICK_ACCESS
        matchesAny(folded, "continuar escuchando", "continue listening", "seguir escuchando") ->
            HomeSectionType.CONTINUE_LISTENING
        matchesAny(folded, "similar a", "similar to", "porque escuchaste", "because you listened", "fans also like", "a los fans tambien") ->
            if (allArtists) HomeSectionType.RECOMMENDED_ARTISTS else HomeSectionType.SIMILAR_TO
        isMixTitle(folded) -> HomeSectionType.PERSONAL_MIX
        matchesAny(folded, "radios recomendadas", "recommended radios", "estaciones", "radio") || allRadios ->
            HomeSectionType.RECOMMENDED_RADIOS
        matchesAny(folded, "versiones y remixes", "covers", "remixes", "live performances", "en vivo") ->
            HomeSectionType.COVERS_AND_REMIXES
        matchesAny(folded, "nuevos lanzamientos", "new releases", "novedades") ->
            HomeSectionType.NEW_RELEASES
        matchesAny(folded, "comunidad", "community") ->
            HomeSectionType.COMMUNITY_PICKS
        matchesAny(folded, "tendencias", "trending", "populares", "popular", "charts", "exitos", "top songs") ->
            HomeSectionType.POPULAR_SONGS
        matchesAny(folded, "tus favoritos", "your favorites") ->
            HomeSectionType.FAVORITES
        allArtists -> HomeSectionType.RECOMMENDED_ARTISTS
        allPodcasts -> HomeSectionType.PODCASTS
        allEpisodes -> HomeSectionType.EPISODES
        allVideos -> HomeSectionType.RECOMMENDED_VIDEOS
        allAlbums -> HomeSectionType.RECOMMENDED_ALBUMS
        allPlaylists -> HomeSectionType.RECOMMENDED_PLAYLISTS
        mostlyTracks -> HomeSectionType.RECOMMENDED_TRACKS
        else -> HomeSectionType.GENERIC
    }

    val rowsPerColumn = when {
        items.size >= 12 -> 4
        items.size >= 6 -> 3
        else -> 2
    }

    val layout = when {
        type == HomeSectionType.RECOMMENDED_ARTISTS || allArtists -> HomeSectionLayout.ARTIST_CAROUSEL
        type == HomeSectionType.QUICK_PICKS ->
            if (items.size >= 6 && mostlyTracks) HomeSectionLayout.HORIZONTAL_GRID else HomeSectionLayout.VERTICAL_LIST
        type == HomeSectionType.QUICK_ACCESS ->
            if (items.size >= 4) HomeSectionLayout.HORIZONTAL_GRID else HomeSectionLayout.HORIZONTAL_CAROUSEL
        type == HomeSectionType.MIX_HERO -> HomeSectionLayout.HERO_MIX
        type == HomeSectionType.PERSONAL_MIX ->
            if (items.size == 1) HomeSectionLayout.HERO_MIX else HomeSectionLayout.HORIZONTAL_CAROUSEL
        type == HomeSectionType.RECOMMENDED_RADIOS ->
            if (items.size == 1) HomeSectionLayout.FEATURED_CARD else HomeSectionLayout.HORIZONTAL_CAROUSEL
        type == HomeSectionType.EPISODES || allEpisodes -> HomeSectionLayout.VERTICAL_LIST
        type == HomeSectionType.FORGOTTEN_FAVORITES ||
            type == HomeSectionType.FAVORITES ||
            type == HomeSectionType.POPULAR_SONGS ->
            if (items.size >= 9 && mostlyTracks) HomeSectionLayout.HORIZONTAL_GRID else HomeSectionLayout.VERTICAL_LIST
        type == HomeSectionType.RECOMMENDED_TRACKS && mostlyTracks ->
            if (items.size >= 10) HomeSectionLayout.HORIZONTAL_GRID else HomeSectionLayout.VERTICAL_LIST
        allAlbums || allPlaylists || allRadios || allPodcasts || allVideos ||
            type == HomeSectionType.NEW_RELEASES ||
            type == HomeSectionType.COVERS_AND_REMIXES ||
            type == HomeSectionType.COMMUNITY_PICKS ||
            type == HomeSectionType.CONTINUE_LISTENING ||
            type == HomeSectionType.SIMILAR_TO -> HomeSectionLayout.HORIZONTAL_CAROUSEL
        mostlyTracks -> HomeSectionLayout.VERTICAL_LIST
        else -> HomeSectionLayout.GENERIC_LIST
    }

    val previewLimit = when (layout) {
        HomeSectionLayout.VERTICAL_LIST, HomeSectionLayout.GENERIC_LIST -> HomeListPreviewSize
        HomeSectionLayout.HORIZONTAL_GRID -> rowsPerColumn * 2
        else -> 6
    }

    val trackCountTotal = trackCount + videoCount
    return HomeSectionUi(
        id = "${source.name.lowercase()}:$index:${sectionSlug(title)}",
        title = title,
        // Solo mostrar kicker superior cuando paint-core entregue un subtítulo real del servidor.
        subtitle = null,
        type = type,
        layout = layout,
        rowsPerColumn = rowsPerColumn,
        items = items,
        source = source,
        canPlayAll = trackCountTotal >= 2,
        canSeeAll = items.size > previewLimit,
        pinned = type == HomeSectionType.QUICK_PICKS,
    )
}

internal const val HomeListPreviewSize = 4

/**
 * Distingue el historial cronológico crudo de canciones (exclusivo de Biblioteca)
 * del carrusel curado "Volver a escuchar" de álbumes, playlists o mixes.
 */
internal fun HomeSectionUi.isPureChronologicalHistory(): Boolean =
    type == HomeSectionType.CHRONOLOGICAL_HISTORY &&
        items.isNotEmpty() &&
        items.all { it is HomeItemUi.TrackItem || it is HomeItemUi.VideoItem }

// El servidor puede cambiar la presentación después de clasificar la sección.
// Decide qué se puede mostrar solo cuando conocemos los elementos definitivos.
internal fun HomeSectionUi.forDisplay(): HomeSectionUi? {
    if (items.isEmpty()) return null
    val allTracksOrVideos = items.all { it is HomeItemUi.TrackItem || it is HomeItemUi.VideoItem }
    val compatible = when (layout) {
        HomeSectionLayout.HORIZONTAL_GRID -> allTracksOrVideos || type == HomeSectionType.QUICK_ACCESS
        HomeSectionLayout.ARTIST_CAROUSEL -> items.count { it is HomeItemUi.ArtistItem } * 2 > items.size
        HomeSectionLayout.FEATURED_CARD -> items.size == 1
        else -> true
    }
    val resolved = if (compatible) layout else HomeSectionLayout.HORIZONTAL_CAROUSEL
    val listPreview = resolved == HomeSectionLayout.VERTICAL_LIST || resolved == HomeSectionLayout.GENERIC_LIST
    val hasNavigation = !paginationToken.isNullOrBlank()
    val seeAll = hasNavigation || (if (listPreview) items.size > HomeListPreviewSize else canSeeAll && items.size > 1)
    return if (resolved == layout && seeAll == canSeeAll) this else copy(layout = resolved, canSeeAll = seeAll)
}

private fun defaultTitleFor(items: List<HomeItemUi>): String = when {
    items.isNotEmpty() && items.all { it is HomeItemUi.ArtistItem } -> "Artistas para ti"
    items.isNotEmpty() && items.all { it is HomeItemUi.AlbumItem } -> "Álbumes recomendados"
    items.isNotEmpty() && items.all { it is HomeItemUi.PlaylistItem } -> "Playlists recomendadas"
    items.isNotEmpty() && items.all { it is HomeItemUi.PodcastShowItem } -> "Podcasts"
    items.isNotEmpty() && items.all { it is HomeItemUi.PodcastEpisodeItem } -> "Episodios"
    items.isNotEmpty() && items.all { it is HomeItemUi.VideoItem } -> "Videoclips recomendados"
    else -> "Recomendadas"
}

/**
 * Construye la lista final de secciones visibles en Inicio:
 * - Excluye siempre el historial cronológico (`CHRONOLOGICAL_HISTORY`), reservado para Biblioteca.
 * - Añade `Favoritos olvidados` local solo cuando no llegó uno oficial y existen candidatos reales (>= 90 días).
 * - En `ORIGINAL`, respeta el orden exacto de YouTube Music.
 * - En `PERSONALIZED`, prioriza secciones clave y permite una rotación suave controlada en refresh.
 */
internal fun composeHomeSections(
    baseSections: List<HomeSectionUi>,
    mode: HomeFeedCompositionMode,
    forgottenLocal: List<TrackUi>,
    currentTrackId: String?,
    refreshCycle: Int,
): List<HomeSectionUi> {
    val withoutHistory = baseSections.filterNot { it.isPureChronologicalHistory() }
    val enriched = withoutHistory.toMutableList()

    val hasOfficialForgotten = enriched.any { it.type == HomeSectionType.FORGOTTEN_FAVORITES }
    if (!hasOfficialForgotten && forgottenLocal.isNotEmpty()) {
        val cleaned = forgottenLocal
            .filterNot { it.id == currentTrackId }
            .distinctBy { it.songKey() }
        if (cleaned.isNotEmpty()) {
            enriched += HomeSectionUi(
                id = "local:forgotten_favorites",
                title = "Favoritos olvidados",
                subtitle = "Volvemos a tus escuchas de hace tiempo",
                type = HomeSectionType.FORGOTTEN_FAVORITES,
                layout = if (cleaned.size >= 8) HomeSectionLayout.HORIZONTAL_GRID else HomeSectionLayout.VERTICAL_LIST,
                rowsPerColumn = 3,
                items = cleaned.map { HomeItemUi.TrackItem(it) },
                source = HomeFeedSource.GENERATED_LOCAL,
                canPlayAll = cleaned.size >= 2,
                canSeeAll = cleaned.size > HomeListPreviewSize,
            )
        }
    }

    if (mode == HomeFeedCompositionMode.ORIGINAL) return enriched

    // Mantiene el ranking interno de cada sección intacto y solo rota con moderación el orden secundario.
    val priorityTypes = setOf(
        HomeSectionType.QUICK_PICKS,
        HomeSectionType.QUICK_ACCESS,
        HomeSectionType.FORGOTTEN_FAVORITES,
    )
    val (anchors, secondary) = enriched.partition { it.type in priorityTypes }
    val rotatedSecondary = if (secondary.size >= 3 && refreshCycle > 0) {
        val shift = refreshCycle % secondary.size
        secondary.drop(shift) + secondary.take(shift)
    } else {
        secondary
    }
    return anchors + rotatedSecondary
}

/** Deduplica pistas manteniendo la primera aparición cuando ya aparecieron en una sección superior. */
internal fun deduplicateTrackSections(sections: List<HomeSectionUi>): List<HomeSectionUi> {
    val seenTrackKeys = mutableSetOf<String>()
    return sections.mapNotNull { section ->
        val isTrackOnly = section.items.isNotEmpty() && section.items.all {
            it is HomeItemUi.TrackItem || it is HomeItemUi.VideoItem
        }
        if (!isTrackOnly || section.type == HomeSectionType.FORGOTTEN_FAVORITES) {
            return@mapNotNull section
        }
        val filtered = section.items.filter { item ->
            val track = when (item) {
                is HomeItemUi.TrackItem -> item.track
                is HomeItemUi.VideoItem -> item.track
                else -> return@filter true
            }
            seenTrackKeys.add(track.songKey())
        }
        if (filtered.isEmpty()) null else section.copy(items = filtered)
    }
}
