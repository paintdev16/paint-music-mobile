package com.example.paintmusic.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

private val MediaCardShape = RoundedCornerShape(14.dp)

@Immutable
internal data class HomeMedia(
    val title: String,
    val subtitle: String,
    val palette: CoverPalette,
    val image: String?,
)

internal fun HomeItemUi.media(): HomeMedia = when (this) {
    is HomeItemUi.TrackItem -> HomeMedia(track.title, subtitle ?: track.artistName, track.palette, track.thumbnailUrl)
    is HomeItemUi.VideoItem -> HomeMedia(track.title, subtitle ?: track.artistName, track.palette, track.thumbnailUrl)
    is HomeItemUi.ArtistItem -> HomeMedia(artist.name, subtitle ?: "Artista", artist.palette, artist.thumbnailUrl)
    is HomeItemUi.AlbumItem -> HomeMedia(
        album.title,
        subtitle ?: album.artistName.ifBlank { "Álbum" },
        album.palette,
        album.thumbnailUrl,
    )
    is HomeItemUi.PlaylistItem -> HomeMedia(
        playlist.title,
        subtitle ?: playlist.author.ifBlank { if (isMix) "Mix" else "Playlist" },
        playlist.palette,
        playlist.thumbnailUrl,
    )
    is HomeItemUi.RadioItem -> HomeMedia(title, subtitle ?: "Radio", palette, thumbnailUrl)
    is HomeItemUi.PodcastShowItem -> HomeMedia(podcast.title, subtitle ?: "Podcast", podcast.palette, podcast.thumbnailUrl)
    is HomeItemUi.PodcastEpisodeItem -> HomeMedia(episode.title, subtitle ?: "Episodio", episode.palette, episode.thumbnailUrl)
    is HomeItemUi.UnknownItem -> HomeMedia(title, subtitle ?: "Explorar", palette, thumbnailUrl)
}

internal fun isMajorityArtists(items: List<HomeItemUi>): Boolean =
    items.isNotEmpty() && items.count { it is HomeItemUi.ArtistItem } * 2 > items.size

internal fun isMajorityVideos(items: List<HomeItemUi>): Boolean =
    items.isNotEmpty() && items.count { it is HomeItemUi.VideoItem } * 2 > items.size

/**
 * Carrusel horizontal perezoso (LazyRow) con tarjetas proporcionadas y vista previa
 * lateral del siguiente elemento (estilo YouTube Music / Spotify).
 */
@Composable
internal fun HomeCarousel(
    items: List<HomeItemUi>,
    availableWidth: Dp,
    playback: HomePlayback,
    actions: HomeActions,
) {
    if (items.size == 1 && items.first() !is HomeItemUi.VideoItem) {
        val item = items.first()
        if (item is HomeItemUi.TrackItem) {
            HomeItemRow(item, playback, actions)
        } else {
            HomeFeaturedCard(item, actions)
        }
        return
    }

    val artistMajority = isMajorityArtists(items)
    val videoMajority = isMajorityVideos(items)
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceIn(1f, 1.5f)
    val cardWidth = when {
        videoMajority -> (availableWidth * 0.78f).coerceIn(248.dp, 320.dp)
        artistMajority -> (108.dp * fontScale).coerceIn(104.dp, 138.dp)
        else -> (availableWidth * 0.41f).coerceIn(148.dp, 184.dp)
    }
    val targetSizePx = remember(cardWidth, density.density) {
        with(density) { cardWidth.roundToPx() }.coerceAtLeast(1)
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = HomeMargin),
        horizontalArrangement = Arrangement.spacedBy(HomeColumnGap),
    ) {
        itemsIndexed(
            items = items,
            key = { index, item -> "$index:${item.itemKey}" },
            contentType = { _, item -> item::class },
        ) { _, item ->
            val media = item.media()
            val isArtist = item is HomeItemUi.ArtistItem
            val isCurrent = playback.currentId != null && item.trackOrNull?.id == playback.currentId
            val colors = MaterialTheme.colorScheme
            val shape = if (isArtist) CircleShape else MediaCardShape
            val textAlign = if (isArtist) TextAlign.Center else TextAlign.Start

            Column(
                modifier = Modifier
                    .width(cardWidth)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { actions.open(item) },
                horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (videoMajority) 16f / 9f else 1f)
                        .clip(shape),
                    contentAlignment = Alignment.Center,
                ) {
                    ArtworkCover(
                        palette = media.palette,
                        title = media.title,
                        thumbnailUrl = media.image,
                        size = Dp.Unspecified,
                        targetSizePx = targetSizePx,
                        placeholderIcon = if (item.isLikedMusicItem()) PaintIcons.ThumbUp else null,
                        modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                        shape = shape,
                    )
                    if (isCurrent) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.44f)))
                        if (playback.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (playback.isPlaying) PaintIcons.Pause else PaintIcons.Play,
                                contentDescription = if (playback.isPlaying) "Reproduciendo" else "En pausa",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                }
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isCurrent) colors.primary else colors.onSurface,
                    textAlign = textAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (media.subtitle.isNotBlank() && !(artistMajority && media.subtitle == "Artista")) {
                    Text(
                        text = media.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
