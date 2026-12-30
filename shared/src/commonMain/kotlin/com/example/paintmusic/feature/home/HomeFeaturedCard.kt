package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

/**
 * Tarjeta destacada para mixes, radios o lanzamientos únicos con acción directa.
 */
@Composable
internal fun HomeFeaturedCard(
    item: HomeItemUi,
    onPlayTrack: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onStartRadio: (HomeItemUi.RadioItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val fallbackPalette = CoverPalette(
        colors.primaryContainer,
        colors.surfaceContainerHigh,
        colors.surfaceContainer,
        colors.primary,
    )
    val title: String
    val subtitle: String
    val palette: CoverPalette
    val thumbnailUrl: String?
    val badge: String
    val onClick: () -> Unit

    when (item) {
        is HomeItemUi.PlaylistItem -> {
            title = item.playlist.title
            subtitle = item.subtitle ?: item.playlist.author.ifBlank { "Playlist" }
            palette = item.playlist.palette
            thumbnailUrl = item.playlist.thumbnailUrl
            badge = if (item.isMix) "Mix personalizado" else "Playlist destacada"
            onClick = { onOpenPlaylist(item.playlist.id) }
        }
        is HomeItemUi.RadioItem -> {
            title = item.title
            subtitle = item.subtitle ?: "Radio personalizada"
            palette = item.palette
            thumbnailUrl = item.thumbnailUrl
            badge = "Radio"
            onClick = { onStartRadio(item) }
        }
        is HomeItemUi.AlbumItem -> {
            title = item.album.title
            subtitle = item.subtitle ?: item.album.artistName
            palette = item.album.palette
            thumbnailUrl = item.album.thumbnailUrl
            badge = "Lanzamiento destacado"
            onClick = { onOpenAlbum(item.album.id) }
        }
        is HomeItemUi.TrackItem -> {
            title = item.track.title
            subtitle = item.subtitle ?: item.track.artistName
            palette = item.track.palette
            thumbnailUrl = item.track.thumbnailUrl
            badge = "Recomendada"
            onClick = { onPlayTrack(item.track) }
        }
        is HomeItemUi.VideoItem -> {
            title = item.track.title
            subtitle = item.subtitle ?: item.track.artistName
            palette = item.track.palette
            thumbnailUrl = item.track.thumbnailUrl
            badge = "Videoclip"
            onClick = { onPlayTrack(item.track) }
        }
        is HomeItemUi.ArtistItem -> {
            title = item.artist.name
            subtitle = item.subtitle ?: "Artista destacado"
            palette = item.artist.palette
            thumbnailUrl = item.artist.thumbnailUrl
            badge = "Artista"
            onClick = { onOpenArtist(item.artist.id) }
        }
        is HomeItemUi.PodcastShowItem -> {
            title = item.podcast.title
            subtitle = item.subtitle ?: "Podcast"
            palette = item.podcast.palette
            thumbnailUrl = item.podcast.thumbnailUrl
            badge = "Podcast"
            onClick = { onOpenPlaylist(item.podcast.id) }
        }
        is HomeItemUi.PodcastEpisodeItem -> {
            title = item.episode.title
            subtitle = item.subtitle ?: "Episodio"
            palette = item.episode.palette
            thumbnailUrl = item.episode.thumbnailUrl
            badge = "Episodio"
            onClick = {}
        }
        is HomeItemUi.UnknownItem -> {
            title = item.title
            subtitle = item.subtitle ?: "Descubrimiento"
            palette = fallbackPalette
            thumbnailUrl = item.thumbnailUrl
            badge = "Destacado"
            onClick = {}
        }
    }

    Surface(
        onClick = onClick,
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ArtworkCover(
                palette = palette,
                title = title,
                thumbnailUrl = thumbnailUrl,
                size = 76.dp,
                shape = RoundedCornerShape(16.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = badge.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    maxLines = 1,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                color = colors.primary,
                shape = CircleShape,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = PaintIcons.Play,
                        contentDescription = "Abrir $title",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
