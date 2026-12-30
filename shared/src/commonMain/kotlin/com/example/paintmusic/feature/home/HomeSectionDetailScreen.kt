package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackRowItem

/**
 * Pantalla de detalle para «Ver todo» de cualquier sección de Inicio,
 * conservando sus elementos y orden exacto sin sustituirlos por una búsqueda genérica.
 */
@Composable
internal fun HomeSectionDetailScreen(
    section: HomeSectionUi,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayTracks: (List<TrackUi>, Int, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onStartRadio: (HomeItemUi.RadioItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = section.trackItems

    LazyColumn(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "section_detail_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(PaintIcons.ArrowBack, contentDescription = "Volver")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }
        }

        if (tracks.size >= 2) {
            item(key = "section_detail_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onPlayTracks(tracks, 0, false) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(PaintIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reproducir todo")
                    }
                    FilledTonalButton(
                        onClick = { onPlayTracks(tracks, 0, true) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(PaintIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Aleatorio")
                    }
                }
            }
        }

        items(items = section.items, key = { it.itemKey }) { item ->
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
}
