package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.TrackRowItem

/**
 * Cuadrícula horizontal desplazable (3–4 canciones por columna) pensada para
 * Selecciones rápidas y Acceso rápido, reutilizando [TrackRowItem].
 */
@Composable
internal fun HomeQuickPicks(
    items: List<HomeItemUi>,
    rowsPerColumn: Int,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = remember(items) {
        items.mapNotNull { item ->
            when (item) {
                is HomeItemUi.TrackItem -> item.track
                is HomeItemUi.VideoItem -> item.track
                else -> null
            }
        }
    }
    if (tracks.isEmpty()) return

    val safeRows = rowsPerColumn.coerceIn(2, 4)
    val columns = remember(tracks, safeRows) { tracks.chunked(safeRows) }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columnWidth = when {
            maxWidth >= 700.dp -> 340.dp
            else -> (maxWidth * 0.86f).coerceIn(260.dp, 340.dp)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(
                items = columns,
                key = { index, col -> "col-$index-${col.firstOrNull()?.id.orEmpty()}" },
            ) { _, columnTracks ->
                Column(
                    modifier = Modifier.width(columnWidth),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    columnTracks.forEach { track ->
                        TrackRowItem(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            onClick = { onPlayTrack(track) },
                            onPlayNext = { onPlayNext(track) },
                            onEnqueue = { onEnqueue(track) },
                            onGoToArtist = track.artistId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenArtist(id) }
                            },
                            onGoToAlbum = track.albumId.takeIf { it.isNotBlank() }?.let { id ->
                                { onOpenAlbum(id) }
                            },
                        )
                    }
                }
            }
        }
    }
}
