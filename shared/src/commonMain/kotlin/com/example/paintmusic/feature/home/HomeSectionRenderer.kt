package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.TrackRowItem

/**
 * Despacha cada [HomeSectionUi] al componente visual correspondiente según
 * su `layout` y `items`, manteniendo claves estables y fallback seguro.
 */
@Composable
internal fun HomeSectionRenderer(
    section: HomeSectionUi,
    cardSize: Dp,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayTrack: (TrackUi) -> Unit,
    onPlaySectionTracks: (List<TrackUi>, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onStartRadio: (HomeItemUi.RadioItem) -> Unit,
    onSeeAll: (HomeSectionUi) -> Unit,
    onOpenUnknown: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (section.items.isEmpty()) return
    val playableTracks = section.trackItems

    Column(modifier = modifier.fillMaxWidth()) {
        HomeSectionHeader(
            title = section.title,
            subtitle = section.subtitle,
            thumbnailUrl = section.thumbnailUrl,
            onPlayAll = if (section.canPlayAll && playableTracks.size >= 2) {
                { onPlaySectionTracks(playableTracks, false) }
            } else {
                null
            },
            actionLabel = if (section.canSeeAll) "Ver todo" else null,
            onAction = if (section.canSeeAll) {
                { onSeeAll(section) }
            } else {
                null
            },
        )

        when (section.layout) {
            HomeSectionLayout.ARTIST_CAROUSEL -> HomeArtistShelf(
                items = section.items,
                onOpenArtist = onOpenArtist,
            )

            HomeSectionLayout.HORIZONTAL_GRID -> HomeQuickPicks(
                items = section.items,
                rowsPerColumn = section.rowsPerColumn,
                currentTrackId = currentTrackId,
                isPlaying = isPlaying,
                isLoading = isLoading,
                onPlayTrack = onPlayTrack,
                onPlayNext = onPlayNext,
                onEnqueue = onEnqueue,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
            )

            HomeSectionLayout.FEATURED_CARD -> HomeFeaturedCard(
                item = section.items.first(),
                onPlayTrack = onPlayTrack,
                onOpenAlbum = onOpenAlbum,
                onOpenPlaylist = onOpenPlaylist,
                onOpenArtist = onOpenArtist,
                onStartRadio = onStartRadio,
            )

            HomeSectionLayout.VERTICAL_LIST,
            HomeSectionLayout.GENERIC_LIST,
            -> {
                val preview = section.items.take(4)
                preview.forEach { item ->
                    when (item) {
                        is HomeItemUi.TrackItem -> TrackRowItem(
                            track = item.track,
                            isCurrent = item.track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            onClick = { onPlayTrack(item.track) },
                            onPlayNext = { onPlayNext(item.track) },
                            onEnqueue = { onEnqueue(item.track) },
                            onGoToArtist = item.track.artistId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenArtist(id) }
                            },
                            onGoToAlbum = item.track.albumId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenAlbum(id) }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )

                        is HomeItemUi.VideoItem -> TrackRowItem(
                            track = item.track,
                            isCurrent = item.track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            onClick = { onPlayTrack(item.track) },
                            onPlayNext = { onPlayNext(item.track) },
                            onEnqueue = { onEnqueue(item.track) },
                            onGoToArtist = item.track.artistId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenArtist(id) }
                            },
                            onGoToAlbum = item.track.albumId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenAlbum(id) }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )

                        else -> HomeFeaturedCard(
                            item = item,
                            onPlayTrack = onPlayTrack,
                            onOpenAlbum = onOpenAlbum,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenArtist = onOpenArtist,
                            onStartRadio = onStartRadio,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
            }

            HomeSectionLayout.HERO_MIX,
            HomeSectionLayout.HORIZONTAL_CAROUSEL,
            -> HomeCarousel(
                items = section.items,
                cardSize = cardSize,
                currentTrackId = currentTrackId,
                isPlaying = isPlaying,
                isLoading = isLoading,
                onPlayTrack = onPlayTrack,
                onOpenAlbum = onOpenAlbum,
                onOpenPlaylist = onOpenPlaylist,
                onOpenArtist = onOpenArtist,
                onStartRadio = onStartRadio,
                onOpenUnknown = onOpenUnknown,
            )
        }
    }
}
