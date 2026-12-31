package com.example.paintmusic.core.model

import androidx.compose.runtime.Immutable

/** Origen real del contenido mostrado en Inicio. */
enum class HomeFeedSource {
    OFFICIAL_ACCOUNT,
    OFFICIAL_PUBLIC,
    GENERATED_LOCAL,
    SEARCH_FALLBACK,
}

/** Modalidad de orden y composición de la pestaña Inicio. */
enum class HomeFeedCompositionMode(val label: String, val wireValue: String) {
    PERSONALIZED("Personalizado", "personalized"),
    ORIGINAL("Original", "original"),
}

/** Tipo semántico de cada sección de Inicio. */
enum class HomeSectionType {
    MIX_HERO,
    PERSONAL_MIX,
    QUICK_PICKS,
    QUICK_ACCESS,
    FORGOTTEN_FAVORITES,
    FAVORITES,
    CONTINUE_LISTENING,
    SIMILAR_TO,
    RECOMMENDED_TRACKS,
    RECOMMENDED_ALBUMS,
    RECOMMENDED_ARTISTS,
    RECOMMENDED_PLAYLISTS,
    RECOMMENDED_RADIOS,
    NEW_RELEASES,
    COVERS_AND_REMIXES,
    RECOMMENDED_VIDEOS,
    COMMUNITY_PICKS,
    POPULAR_SONGS,
    PODCASTS,
    EPISODES,
    CHRONOLOGICAL_HISTORY,
    GENERIC,
}

/** Presentación visual seleccionada para cada sección. */
enum class HomeSectionLayout {
    HERO_MIX,
    HORIZONTAL_CAROUSEL,
    VERTICAL_LIST,
    HORIZONTAL_GRID,
    ARTIST_CAROUSEL,
    FEATURED_CARD,
    GENERIC_LIST,
}

/** Elemento heterogéneo seguro para cualquier sección de Inicio. */
@Immutable
sealed interface HomeItemUi {
    val itemKey: String

    @Immutable
    data class TrackItem(
        val track: TrackUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "track:${track.id}"
    }

    @Immutable
    data class VideoItem(
        val track: TrackUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "video:${track.id}"
    }

    @Immutable
    data class ArtistItem(
        val artist: ArtistUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "artist:${artist.id}"
    }

    @Immutable
    data class AlbumItem(
        val album: AlbumUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "album:${album.id}"
    }

    @Immutable
    data class PlaylistItem(
        val playlist: PlaylistUi,
        val subtitle: String? = null,
        val isMix: Boolean = false,
    ) : HomeItemUi {
        override val itemKey: String get() = "playlist:${playlist.id}"
    }

    @Immutable
    data class RadioItem(
        val id: String,
        val title: String,
        val subtitle: String? = null,
        val seedTrack: TrackUi? = null,
        val playlistId: String? = null,
        val palette: CoverPalette,
        val thumbnailUrl: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "radio:$id"
    }

    @Immutable
    data class PodcastShowItem(
        val podcast: PodcastShowUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "podcast:${podcast.id}"
    }

    @Immutable
    data class PodcastEpisodeItem(
        val episode: PodcastEpisodeUi,
        val subtitle: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "episode:${episode.id}"
    }

    @Immutable
    data class UnknownItem(
        val id: String,
        val title: String,
        val subtitle: String? = null,
        val palette: CoverPalette,
        val thumbnailUrl: String? = null,
    ) : HomeItemUi {
        override val itemKey: String get() = "unknown:$id"
    }
}

/** Sección dinámica e independiente de Inicio con metadatos y origen explícito. */
@Immutable
data class HomeSectionUi(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val thumbnailUrl: String? = null,
    val type: HomeSectionType = HomeSectionType.GENERIC,
    val layout: HomeSectionLayout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
    val rowsPerColumn: Int = 4,
    val items: List<HomeItemUi> = emptyList(),
    val source: HomeFeedSource = HomeFeedSource.GENERATED_LOCAL,
    val canPlayAll: Boolean = false,
    val canSeeAll: Boolean = false,
    val paginationToken: String? = null,
    val pinned: Boolean = false,
) {
    val trackItems: List<TrackUi>
        get() = items.mapNotNull { item ->
            when (item) {
                is HomeItemUi.TrackItem -> item.track
                is HomeItemUi.VideoItem -> item.track
                else -> null
            }
        }
}
