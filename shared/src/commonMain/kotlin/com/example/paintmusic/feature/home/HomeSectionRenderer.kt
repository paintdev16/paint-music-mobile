package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.TrackRowItem

@Immutable
internal data class HomeActions(
    val play: (TrackUi) -> Unit,
    val playQuickPick: (TrackUi) -> Unit = play,
    val playNext: (TrackUi) -> Unit,
    val enqueue: (TrackUi) -> Unit,
    val openAlbum: (String) -> Unit,
    val openPlaylist: (String) -> Unit,
    val openArtist: (String) -> Unit,
    val startRadio: (HomeItemUi.RadioItem) -> Unit,
    val openUnknown: (String) -> Unit,
    val openPodcast: (String) -> Unit = openUnknown,
    val pinnedIds: Set<String> = emptySet(),
    val onTogglePin: ((HomeItemUi) -> Unit)? = null,
) {
    fun open(item: HomeItemUi) = when (item) {
        is HomeItemUi.TrackItem -> play(item.track)
        is HomeItemUi.VideoItem -> play(item.track)
        is HomeItemUi.AlbumItem -> openAlbum(item.album.id)
        is HomeItemUi.PlaylistItem -> openPlaylist(item.playlist.id)
        is HomeItemUi.ArtistItem -> openArtist(item.artist.id)
        is HomeItemUi.RadioItem -> startRadio(item)
        is HomeItemUi.PodcastShowItem -> openPodcast(item.podcast.title)
        is HomeItemUi.PodcastEpisodeItem -> openPodcast(item.episode.title)
        is HomeItemUi.UnknownItem -> openUnknown(item.title)
    }
}

@Immutable
internal data class HomePlayback(val currentId: String?, val isPlaying: Boolean, val isLoading: Boolean)

internal fun HomeSectionUi.showsSectionHeader(): Boolean =
    type != HomeSectionType.QUICK_ACCESS

@Composable
internal fun HomeSectionRenderer(
    section: HomeSectionUi,
    availableWidth: Dp,
    playback: HomePlayback,
    actions: HomeActions,
    onPlayAll: (List<TrackUi>) -> Unit,
    onSeeAll: (HomeSectionUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = section.trackItems
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (section.showsSectionHeader()) {
            HomeSectionHeader(
                section = section,
                availableWidth = availableWidth,
                onPlayAll = if (section.canPlayAll && tracks.size >= 2) {
                    { onPlayAll(tracks) }
                } else null,
                onSeeAll = if (section.canSeeAll) {
                    { onSeeAll(section) }
                } else null,
            )
        }
        when (section.layout) {
            HomeSectionLayout.HORIZONTAL_GRID -> if (
                section.type == HomeSectionType.QUICK_ACCESS ||
                section.items.any { it.trackOrNull == null }
            ) {
                HomeQuickAccessGrid(section, availableWidth, playback, actions)
            } else {
                HomeQuickPicks(section, availableWidth, playback, actions)
            }
            HomeSectionLayout.HERO_MIX -> if (section.items.isNotEmpty()) {
                HomeHeroMixCard(section.items.first(), actions)
                if (section.items.size > 1) {
                    HomeCarousel(section.items.drop(1), availableWidth, playback, actions)
                }
            }
            HomeSectionLayout.FEATURED_CARD -> HomeFeaturedCard(section.items.first(), actions)
            HomeSectionLayout.VERTICAL_LIST,
            HomeSectionLayout.GENERIC_LIST,
            -> Column {
                section.items.take(HomeListPreviewSize).forEachIndexed { index, item ->
                    key(index, item.itemKey) {
                        HomeItemRow(
                            item = item,
                            playback = playback,
                            actions = actions,
                            isQuickPick = section.type == HomeSectionType.QUICK_PICKS,
                        )
                    }
                }
            }
            HomeSectionLayout.ARTIST_CAROUSEL,
            HomeSectionLayout.HORIZONTAL_CAROUSEL,
            -> HomeCarousel(section.items, availableWidth, playback, actions)
        }
    }
}

internal val HomeItemUi.trackOrNull: TrackUi?
    get() = when (this) {
        is HomeItemUi.TrackItem -> track
        is HomeItemUi.VideoItem -> track
        else -> null
    }

@Composable
internal fun HomeItemRow(
    item: HomeItemUi,
    playback: HomePlayback,
    actions: HomeActions,
    isQuickPick: Boolean = false,
) {
    val track = item.trackOrNull
    if (track == null) {
        HomeFeaturedCard(item, actions, compact = true)
        return
    }
    TrackRowItem(
        track = track,
        isCurrent = track.id == playback.currentId,
        isPlaying = playback.isPlaying,
        isLoading = playback.isLoading,
        titleMaxLines = 2,
        onClick = { if (isQuickPick) actions.playQuickPick(track) else actions.play(track) },
        onPlayNext = { actions.playNext(track) },
        onEnqueue = { actions.enqueue(track) },
        onGoToArtist = track.artistId.takeIf { it.isNotBlank() }?.let { id -> { actions.openArtist(id) } },
        onGoToAlbum = track.albumId.takeIf { it.isNotBlank() }?.let { id -> { actions.openAlbum(id) } },
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
