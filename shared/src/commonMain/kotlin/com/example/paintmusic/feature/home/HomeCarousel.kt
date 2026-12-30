package com.example.paintmusic.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.ArtistCircleCard
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.MediaSquareCard
import com.example.paintmusic.core.ui.PaintIcons

/**
 * Carrusel horizontal polimórfico que admite álbumes, playlists, mixes, radios,
 * videoclips (16:9), podcasts, episodios, canciones y elementos desconocidos.
 */
@Composable
internal fun HomeCarousel(
    items: List<HomeItemUi>,
    cardSize: Dp,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayTrack: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onStartRadio: (HomeItemUi.RadioItem) -> Unit,
    onOpenUnknown: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = items, key = { it.itemKey }) { item ->
            when (item) {
                is HomeItemUi.AlbumItem -> MediaSquareCard(
                    title = item.album.title,
                    subtitle = item.subtitle ?: item.album.artistName.ifBlank { "Álbum" },
                    palette = item.album.palette,
                    thumbnailUrl = item.album.thumbnailUrl,
                    cardWidth = cardSize,
                    onClick = { onOpenAlbum(item.album.id) },
                )

                is HomeItemUi.PlaylistItem -> {
                    Box {
                        MediaSquareCard(
                            title = item.playlist.title,
                            subtitle = item.subtitle ?: item.playlist.author.ifBlank { "Playlist" },
                            palette = item.playlist.palette,
                            thumbnailUrl = item.playlist.thumbnailUrl,
                            cardWidth = cardSize,
                            onClick = { onOpenPlaylist(item.playlist.id) },
                        )
                        if (item.isMix) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp),
                            ) {
                                Text(
                                    text = "MIX",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                is HomeItemUi.RadioItem -> MediaSquareCard(
                    title = item.title,
                    subtitle = item.subtitle ?: "Radio",
                    palette = item.palette,
                    thumbnailUrl = item.thumbnailUrl,
                    cardWidth = cardSize,
                    onClick = { onStartRadio(item) },
                )

                is HomeItemUi.ArtistItem -> ArtistCircleCard(
                    artist = item.artist,
                    onClick = { onOpenArtist(item.artist.id) },
                )

                is HomeItemUi.VideoItem -> VideoCarouselCard(
                    track = item.track,
                    subtitle = item.subtitle ?: item.track.artistName,
                    width = (cardSize * 1.48f).coerceAtMost(248.dp),
                    isCurrent = item.track.id == currentTrackId,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    onClick = { onPlayTrack(item.track) },
                )

                is HomeItemUi.TrackItem -> Box {
                    MediaSquareCard(
                        title = item.track.title,
                        subtitle = item.subtitle ?: item.track.artistName,
                        palette = item.track.palette,
                        thumbnailUrl = item.track.thumbnailUrl,
                        cardWidth = cardSize,
                        onClick = { onPlayTrack(item.track) },
                    )
                    if (item.track.id == currentTrackId) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(cardSize)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.42f)),
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    color = Color.White,
                                    strokeWidth = 2.4.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) PaintIcons.Pause else PaintIcons.Play,
                                    contentDescription = if (isPlaying) "Reproduciendo" else "En pausa",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }
                }

                is HomeItemUi.PodcastShowItem -> MediaSquareCard(
                    title = item.podcast.title,
                    subtitle = item.subtitle ?: "Podcast",
                    palette = item.podcast.palette,
                    thumbnailUrl = item.podcast.thumbnailUrl,
                    cardWidth = cardSize,
                    onClick = { onOpenPlaylist(item.podcast.id) },
                )

                is HomeItemUi.PodcastEpisodeItem -> MediaSquareCard(
                    title = item.episode.title,
                    subtitle = item.subtitle ?: "Episodio",
                    palette = item.episode.palette,
                    thumbnailUrl = item.episode.thumbnailUrl,
                    cardWidth = cardSize,
                    onClick = { onOpenUnknown(item.episode.title) },
                )

                is HomeItemUi.UnknownItem -> MediaSquareCard(
                    title = item.title,
                    subtitle = item.subtitle ?: "Explorar",
                    palette = item.palette,
                    thumbnailUrl = item.thumbnailUrl,
                    cardWidth = cardSize,
                    onClick = { onOpenUnknown(item.title) },
                )
            }
        }
    }
}

@Composable
private fun VideoCarouselCard(
    track: TrackUi,
    subtitle: String,
    width: Dp,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            ArtworkCover(
                palette = track.palette,
                title = track.title,
                thumbnailUrl = track.thumbnailUrl,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(14.dp),
                showMonogram = track.thumbnailUrl.isNullOrBlank(),
            )
            if (isCurrent) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) PaintIcons.Pause else PaintIcons.Play,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
