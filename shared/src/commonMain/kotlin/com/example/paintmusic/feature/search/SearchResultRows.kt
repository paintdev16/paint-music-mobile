package com.example.paintmusic.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.SearchFeaturedUi
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.SearchRowUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.durationSubtitle
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.DownloadAction
import com.example.paintmusic.core.ui.LocalTrackDurations
import com.example.paintmusic.core.ui.LocalTrackMenuActions
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackRowItem

@Composable
internal fun SearchTermRow(term: String, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(PaintIcons.Search, contentDescription = null) },
        trailingContent = if (onRemove != null) {
            {
                IconButton(onClick = onRemove) {
                    Icon(PaintIcons.Close, contentDescription = "Eliminar «$term» del historial")
                }
            }
        } else {
            null
        },
    ) {
        Text(term, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SearchNotice(message: String) {
    Text(
        text = message,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun FeaturedSearchCard(
    featured: SearchFeaturedUi,
    playbackState: PlaybackUiState,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val menuActions = LocalTrackMenuActions.current
    val primary = featured.result
    val hit = primary.hit
    val track = (hit as? SearchHitUi.TrackHit)?.track
    val isCurrent = track != null && playbackState.current?.track?.id == track.id
    val subtitleText = primary.subtitle?.let(::normalizeSearchSubtitle).orEmpty().ifBlank {
        defaultSubtitleFor(hit)
    }

    val openPrimary: () -> Unit = {
        when (hit) {
            is SearchHitUi.TrackHit -> onPlayTrack(hit.track)
            is SearchHitUi.ArtistHit -> onOpenArtist(hit.artist.id)
            is SearchHitUi.AlbumHit -> onOpenAlbum(hit.album.id)
            is SearchHitUi.PlaylistHit -> onOpenPlaylist(hit.playlist.id)
            else -> Unit
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = openPrimary)
                    .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchItemThumbnail(
                        hit = hit,
                        isCurrent = isCurrent,
                        isPlaying = playbackState.isPlaying,
                        isLoading = playbackState.isLoading,
                        squareSize = 60.dp,
                        wideWidth = 96.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = titleFor(hit),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isCurrent) colors.primary else colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitleText.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (track != null) {
                        TrackOverflowMenu(
                            track = track,
                            onPlayNext = { onPlayNext(track) },
                            onEnqueue = { onEnqueue(track) },
                            onGoToArtist = { onOpenArtist(track.artistId) },
                            onGoToAlbum = { onOpenAlbum(track.albumId) },
                        )
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = openPrimary,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.onSurface,
                            contentColor = colors.surface,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (track != null) {
                            Icon(
                                imageVector = if (isCurrent && playbackState.isPlaying) PaintIcons.Pause else PaintIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isCurrent && playbackState.isPlaying) "Pausar" else "Reproducir",
                                maxLines = 1,
                            )
                        } else {
                            Text("Abrir", maxLines = 1)
                        }
                    }

                    if (track != null) {
                        val isFav = track.id in menuActions.favoriteIds
                        val saveAction = menuActions.onAddToPlaylist ?: menuActions.onToggleFavorite
                        if (saveAction != null) {
                            OutlinedButton(
                                onClick = { saveAction(track) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (menuActions.onAddToPlaylist == null && isFav) {
                                        PaintIcons.HeartFilled
                                    } else {
                                        PaintIcons.Plus
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (menuActions.onAddToPlaylist == null && isFav) "Guardada" else "Guardar",
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (featured.related.isNotEmpty()) {
                HorizontalDivider(
                    color = colors.outlineVariant.copy(alpha = 0.25f),
                )
                Text(
                    text = (featured.relatedTitle ?: "Más de YouTube").uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    letterSpacing = 0.7.sp,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
                )
                featured.related.forEach { relatedRow ->
                    SearchResultItemRow(
                        row = relatedRow,
                        playbackState = playbackState,
                        compact = true,
                        onPlayTrack = onPlayTrack,
                        onPlayNext = onPlayNext,
                        onEnqueue = onEnqueue,
                        onOpenAlbum = onOpenAlbum,
                        onOpenPlaylist = onOpenPlaylist,
                        onOpenArtist = onOpenArtist,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
internal fun SearchResultItemRow(
    row: SearchRowUi,
    playbackState: PlaybackUiState,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    compact: Boolean = false,
) {
    val hit = row.hit
    val track = (hit as? SearchHitUi.TrackHit)?.track
    val isCurrent = track != null && playbackState.current?.track?.id == track.id
    val colors = MaterialTheme.colorScheme
    val rawSubtitle = row.subtitle?.let(::normalizeSearchSubtitle).orEmpty()
    val subtitle = when {
        isCurrent && playbackState.isLoading ->
            if (rawSubtitle.isBlank()) "Cargando audio…" else "$rawSubtitle · Cargando audio…"
        rawSubtitle.isNotBlank() -> rawSubtitle
        else -> defaultSubtitleFor(hit)
    }

    val onClick: (() -> Unit)? = when (hit) {
        is SearchHitUi.TrackHit -> { { onPlayTrack(hit.track) } }
        is SearchHitUi.ArtistHit -> { { onOpenArtist(hit.artist.id) } }
        is SearchHitUi.AlbumHit -> { { onOpenAlbum(hit.album.id) } }
        is SearchHitUi.PlaylistHit -> { { onOpenPlaylist(hit.playlist.id) } }
        else -> null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier.background(colors.primaryContainer.copy(alpha = 0.28f))
                } else {
                    Modifier
                },
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                start = if (compact) 14.dp else 16.dp,
                end = if (track != null) 4.dp else 16.dp,
                top = if (compact) 6.dp else 8.dp,
                bottom = if (compact) 6.dp else 8.dp,
            ),
    ) {
        SearchItemThumbnail(
            hit = hit,
            isCurrent = isCurrent,
            isPlaying = playbackState.isPlaying,
            isLoading = playbackState.isLoading,
            squareSize = if (compact) 42.dp else 48.dp,
            wideWidth = if (compact) 68.dp else 76.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titleFor(hit),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (compact) FontWeight.Normal else FontWeight.Medium,
                    fontSize = if (compact) 14.sp else 15.sp,
                ),
                color = if (isCurrent) colors.primary else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (track != null) {
            TrackOverflowMenu(
                track = track,
                onPlayNext = { onPlayNext(track) },
                onEnqueue = { onEnqueue(track) },
                onGoToArtist = { onOpenArtist(track.artistId) },
                onGoToAlbum = { onOpenAlbum(track.albumId) },
            )
        }
    }
}

@Composable
private fun SearchItemThumbnail(
    hit: SearchHitUi,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    squareSize: Dp,
    wideWidth: Dp,
) {
    val palette: CoverPalette
    val title: String
    val thumb: String?
    val isArtist: Boolean
    val isWide: Boolean
    when (hit) {
        is SearchHitUi.TrackHit -> {
            palette = hit.track.palette
            title = hit.track.title
            thumb = hit.track.thumbnailUrl
            isArtist = false
            isWide = hit.track.isWideThumbnail
        }
        is SearchHitUi.ArtistHit -> {
            palette = hit.artist.palette
            title = hit.artist.name
            thumb = hit.artist.thumbnailUrl
            isArtist = true
            isWide = false
        }
        is SearchHitUi.AlbumHit -> {
            palette = hit.album.palette
            title = hit.album.title
            thumb = hit.album.thumbnailUrl
            isArtist = false
            isWide = false
        }
        is SearchHitUi.PlaylistHit -> {
            palette = hit.playlist.palette
            title = hit.playlist.title
            thumb = hit.playlist.thumbnailUrl
            isArtist = false
            isWide = false
        }
        is SearchHitUi.PodcastHit -> {
            palette = hit.podcast.palette
            title = hit.podcast.title
            thumb = hit.podcast.thumbnailUrl
            isArtist = false
            isWide = false
        }
        is SearchHitUi.EpisodeHit -> {
            palette = hit.episode.palette
            title = hit.episode.title
            thumb = hit.episode.thumbnailUrl
            isArtist = false
            isWide = false
        }
    }

    val shape = if (isArtist) CircleShape else RoundedCornerShape(6.dp)
    val width = if (isWide) wideWidth else squareSize
    val height = if (isWide) (wideWidth * 9f / 16f) else squareSize

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = width, height = height)
            .clip(shape),
    ) {
        ArtworkCover(
            palette = palette,
            title = title,
            thumbnailUrl = thumb,
            size = width,
            shape = shape,
            modifier = Modifier.size(width = width, height = height),
        )
        if (isCurrent) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.48f)),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) PaintIcons.Pause else PaintIcons.Play,
                        contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackOverflowMenu(
    track: TrackUi,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onGoToArtist: () -> Unit,
    onGoToAlbum: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        IconButton(onClick = { menuExpanded = true }) {
            Icon(
                imageVector = PaintIcons.MoreVert,
                contentDescription = "Más opciones",
                tint = colors.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.size(19.dp),
            )
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            val menuActions = LocalTrackMenuActions.current
            val isFavorite = track.id in menuActions.favoriteIds
            DropdownMenuItem(
                text = { Text("Reproducir a continuación") },
                onClick = {
                    menuExpanded = false
                    onPlayNext()
                },
            )
            DropdownMenuItem(
                text = { Text("Añadir a la cola") },
                onClick = {
                    menuExpanded = false
                    onEnqueue()
                },
            )
            menuActions.onToggleFavorite?.let { toggleFav ->
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos") },
                    onClick = {
                        menuExpanded = false
                        toggleFav(track)
                    },
                )
            }
            menuActions.onAddToPlaylist?.let { addToPlaylist ->
                DropdownMenuItem(
                    text = { Text("Guardar en playlist") },
                    onClick = {
                        menuExpanded = false
                        addToPlaylist(track)
                    },
                )
            }
            DownloadAction(track, asMenu = true) { menuExpanded = false }
            if (track.albumId.isNotBlank() && !track.albumId.startsWith("yt_alb_")) {
                DropdownMenuItem(
                    text = { Text("Ir al álbum") },
                    onClick = {
                        menuExpanded = false
                        onGoToAlbum()
                    },
                )
            }
            if (track.artistId.isNotBlank() && !track.artistId.startsWith("yt_art_")) {
                DropdownMenuItem(
                    text = { Text("Ir al artista") },
                    onClick = {
                        menuExpanded = false
                        onGoToArtist()
                    },
                )
            }
        }
    }
}

private fun titleFor(hit: SearchHitUi): String = when (hit) {
    is SearchHitUi.TrackHit -> hit.track.title
    is SearchHitUi.ArtistHit -> hit.artist.name
    is SearchHitUi.AlbumHit -> hit.album.title
    is SearchHitUi.PlaylistHit -> hit.playlist.title
    is SearchHitUi.PodcastHit -> hit.podcast.title
    is SearchHitUi.EpisodeHit -> hit.episode.title
}

@Composable
private fun defaultSubtitleFor(hit: SearchHitUi): String = when (hit) {
    is SearchHitUi.TrackHit -> {
        val kind = if (hit.track.isVideo) "Video" else "Canción"
        val base = durationSubtitle(hit.track.artistName, LocalTrackDurations.current[hit.track.id] ?: hit.track.durationSec)
        "$kind · $base"
    }
    is SearchHitUi.ArtistHit -> "Artista"
    is SearchHitUi.AlbumHit -> "Álbum · ${hit.album.artistName}"
    is SearchHitUi.PlaylistHit -> hit.playlist.author
        .takeUnless { it.isBlank() || it == "null" }
        ?.let { "Playlist · $it" } ?: "Playlist"
    is SearchHitUi.PodcastHit -> "Podcast"
    is SearchHitUi.EpisodeHit -> durationSubtitle("Episodio", LocalTrackDurations.current[hit.episode.id] ?: hit.episode.durationSec)
}

internal fun normalizeSearchSubtitle(raw: String): String =
    raw.replace("•", "·")
        .replace('\u00A0', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

@Composable
internal fun SearchHitRow(
    hit: SearchHitUi,
    playbackState: PlaybackUiState,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    when (hit) {
        is SearchHitUi.TrackHit -> {
            TrackRowItem(
                track = hit.track,
                isCurrent = playbackState.current?.track?.id == hit.track.id,
                isPlaying = playbackState.isPlaying,
                isLoading = playbackState.isLoading,
                onClick = { onPlayTrack(hit.track) },
                onPlayNext = { onPlayNext(hit.track) },
                onEnqueue = { onEnqueue(hit.track) },
                onGoToArtist = { onOpenArtist(hit.track.artistId) },
                onGoToAlbum = { onOpenAlbum(hit.track.albumId) },
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        is SearchHitUi.ArtistHit -> with(hit.artist) {
            CatalogRow(name, "Artista", thumbnailUrl, palette, artist = true) { onOpenArtist(id) }
        }
        is SearchHitUi.AlbumHit -> with(hit.album) {
            CatalogRow(title, "Álbum · $artistName", thumbnailUrl, palette) { onOpenAlbum(id) }
        }
        is SearchHitUi.PlaylistHit -> with(hit.playlist) {
            val subtitle = author.takeUnless { it.isBlank() || it == "null" }
                ?.let { "Playlist · $it" } ?: "Playlist"
            CatalogRow(title, subtitle, thumbnailUrl, palette) { onOpenPlaylist(id) }
        }
        is SearchHitUi.PodcastHit -> with(hit.podcast) {
            CatalogRow(title, "Podcast", thumbnailUrl, palette)
        }
        is SearchHitUi.EpisodeHit -> with(hit.episode) {
            val subtitle = durationSubtitle("Episodio", LocalTrackDurations.current[id] ?: durationSec)
            CatalogRow(title, subtitle, thumbnailUrl, palette)
        }
    }
}

@Composable
private fun CatalogRow(
    title: String,
    subtitle: String,
    thumbnail: String?,
    palette: CoverPalette,
    artist: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    ListItem(
        modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            ArtworkCover(
                palette = palette,
                title = title,
                thumbnailUrl = thumbnail,
                size = 48.dp,
                shape = if (artist) CircleShape else MaterialTheme.shapes.small,
            )
        },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
