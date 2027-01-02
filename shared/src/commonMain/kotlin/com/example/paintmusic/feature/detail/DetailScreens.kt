package com.example.paintmusic.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.CarouselCardSkeleton
import com.example.paintmusic.core.ui.CollectionDownloadAction
import com.example.paintmusic.core.ui.MediaSquareCard
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.SectionHeader
import com.example.paintmusic.core.ui.SkeletonBox
import com.example.paintmusic.core.ui.TrackRowItem
import com.example.paintmusic.core.ui.TrackRowSkeleton
import com.example.paintmusic.core.ui.rememberSkeletonPhase
import kotlinx.coroutines.CancellationException

@Composable
fun AlbumDetailScreen(
    albumId: String,
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackUi>, Int, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (album, tracks) = loadedDetail(
        catalog = catalog,
        id = albumId,
        missingMessage = "Álbum no encontrado",
        errorMessage = "No se pudo cargar el álbum",
        onBack = onBack,
        modifier = modifier,
        loadingContent = {
            DetailLoadingSkeleton(
                isCircular = false,
                showIndexNumbers = true,
                showSecondaryAction = false,
                showAlbumsRow = false,
                onBack = onBack,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        },
    ) { catalog.loadAlbumDetail(albumId) } ?: return

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item(key = "album_header") {
            CollectionHeroHeader(
                title = album.title,
                subtitle = album.subtitle,
                creatorLabel = album.artistName,
                palette = album.palette,
                thumbnailUrl = album.thumbnailUrl,
                isCircular = false,
                onBack = onBack,
                onCreatorClick = detailLink(album.artistId, "yt_art_", onOpenArtist),
                playbackEnabled = tracks.isNotEmpty(),
                onPlay = { onPlayTracks(tracks, 0, false) },
                onShuffle = { onPlayTracks(tracks, 0, true) },
                extraContent = { CollectionDownloadAction(tracks) },
            )
        }

        if (tracks.isEmpty()) item { DetailMessage("No hay canciones en este álbum") }

        itemsIndexed(tracks, key = { index, t -> "alb_trk_${t.id}_$index" }) { index, track ->
            TrackRowItem(
                track = track,
                isCurrent = playbackState.current?.track?.id == track.id,
                isPlaying = playbackState.isPlaying,
                indexNumber = index + 1,
                onClick = { onPlayTracks(tracks, index, false) },
                onPlayNext = { onPlayNext(track) },
                onEnqueue = { onEnqueue(track) },
                onGoToArtist = detailLink(track.artistId, "yt_art_", onOpenArtist),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackUi>, Int, Boolean) -> Unit,
    onEnqueueAll: (List<TrackUi>) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val savedPlaylists by catalog.savedPlaylists.collectAsState()
    val localPlaylist = savedPlaylists.firstOrNull { it.id == playlistId }
    val firstPage = loadedDetail(
        catalog = catalog,
        id = playlistId,
        missingMessage = "Playlist no encontrada",
        errorMessage = "No se pudo cargar la playlist",
        onBack = onBack,
        modifier = modifier,
        revision = localPlaylist,
        loadingContent = {
            DetailLoadingSkeleton(
                isCircular = false,
                showIndexNumbers = false,
                showSecondaryAction = true,
                showAlbumsRow = false,
                onBack = onBack,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        },
    ) { catalog.loadPlaylistDetail(playlistId) } ?: return
    var detail by remember(firstPage) { mutableStateOf(firstPage) }
    var pageAttempt by remember(firstPage) { mutableIntStateOf(0) }
    var pageStatus by remember(firstPage) { mutableStateOf(PlaylistPageStatus.Idle) }

    LaunchedEffect(firstPage, pageAttempt) {
        if (pageAttempt == 0) return@LaunchedEffect
        try {
            detail = catalog.loadNextPlaylistPage(detail)
            pageStatus = PlaylistPageStatus.Idle
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            pageStatus = PlaylistPageStatus.Failed
        }
    }

    val (playlist, tracks, cursor) = detail
    val hasMore = cursor != null

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item(key = "playlist_header") {
            CollectionHeroHeader(
                title = playlist.title,
                subtitle = "${playlist.description} · ${tracks.size} canciones${if (hasMore) " cargadas" else ""}",
                creatorLabel = "Por ${playlist.author}",
                palette = playlist.palette,
                thumbnailUrl = playlist.thumbnailUrl,
                isCircular = false,
                onBack = onBack,
                onCreatorClick = null,
                playbackEnabled = tracks.isNotEmpty(),
                onPlay = { onPlayTracks(tracks, 0, false) },
                onShuffle = { onPlayTracks(tracks, 0, true) },
                secondaryActionLabel = "Añadir a la cola",
                onSecondaryAction = { onEnqueueAll(tracks) },
                extraContent = { CollectionDownloadAction(tracks) },
            )
        }

        if (tracks.isEmpty() && !hasMore) item { DetailMessage("No hay canciones en esta playlist") }

        itemsIndexed(tracks, key = { index, t -> "pl_trk_${t.id}_$index" }) { index, track ->
            TrackRowItem(
                track = track,
                isCurrent = playbackState.current?.track?.id == track.id,
                isPlaying = playbackState.isPlaying,
                onClick = { onPlayTracks(tracks, index, false) },
                onPlayNext = { onPlayNext(track) },
                onEnqueue = { onEnqueue(track) },
                onGoToArtist = detailLink(track.artistId, "yt_art_", onOpenArtist),
                onGoToAlbum = detailLink(track.albumId, "yt_alb_", onOpenAlbum),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (hasMore) {
            item(key = "playlist_pagination") {
                PlaylistPagination(pageStatus) {
                    if (pageStatus != PlaylistPageStatus.Loading) {
                        pageStatus = PlaylistPageStatus.Loading
                        pageAttempt++
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artistId: String,
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackUi>, Int, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (artist, topTracks, albums) = loadedDetail(
        catalog = catalog,
        id = artistId,
        missingMessage = "Artista no encontrado",
        errorMessage = "No se pudo cargar el artista",
        onBack = onBack,
        modifier = modifier,
        loadingContent = {
            DetailLoadingSkeleton(
                isCircular = true,
                showIndexNumbers = false,
                showSecondaryAction = false,
                showAlbumsRow = true,
                onBack = onBack,
                bottomContentPadding = bottomContentPadding,
                modifier = modifier,
            )
        },
    ) { catalog.loadArtistDetail(artistId) } ?: return

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item(key = "artist_header") {
            CollectionHeroHeader(
                title = artist.name,
                subtitle = artist.bio,
                creatorLabel = artist.monthlyListeners,
                palette = artist.palette,
                thumbnailUrl = artist.thumbnailUrl,
                isCircular = true,
                onBack = onBack,
                onCreatorClick = null,
                playbackEnabled = topTracks.isNotEmpty(),
                onPlay = { onPlayTracks(topTracks, 0, false) },
                onShuffle = { onPlayTracks(topTracks, 0, true) },
            )
        }

        if (topTracks.isNotEmpty()) {
            item(key = "top_tracks_title") {
                SectionHeader(title = "Canciones destacadas")
                Spacer(modifier = Modifier.height(6.dp))
            }
        } else if (albums.isEmpty()) {
            item { DetailMessage("No hay canciones ni álbumes disponibles") }
        }

        itemsIndexed(topTracks, key = { index, t -> "art_trk_${t.id}_$index" }) { index, track ->
            TrackRowItem(
                track = track,
                isCurrent = playbackState.current?.track?.id == track.id,
                isPlaying = playbackState.isPlaying,
                onClick = { onPlayTracks(topTracks, index, false) },
                onPlayNext = { onPlayNext(track) },
                onEnqueue = { onEnqueue(track) },
                onGoToAlbum = detailLink(track.albumId, "yt_alb_", onOpenAlbum),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (albums.isNotEmpty()) {
            item(key = "artist_albums") {
                Spacer(modifier = Modifier.height(20.dp))
                SectionHeader(title = "Álbumes y EPs")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(albums, key = { it.id }) { album ->
                        MediaSquareCard(
                            title = album.title,
                            subtitle = album.subtitle,
                            palette = album.palette,
                            onClick = { onOpenAlbum(album.id) },
                            thumbnailUrl = album.thumbnailUrl,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollectionHeroHeader(
    title: String,
    subtitle: String,
    creatorLabel: String,
    palette: CoverPalette,
    thumbnailUrl: String?,
    isCircular: Boolean,
    onBack: () -> Unit,
    onCreatorClick: (() -> Unit)?,
    playbackEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.primaryContainer.copy(alpha = 0.55f),
                        Color.Transparent,
                    ),
                ),
            ),
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                navigationIconContentColor = colors.onSurface,
            ),
            title = {},
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = PaintIcons.ArrowBack,
                        contentDescription = "Volver",
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 20.dp),
        ) {
            ArtworkCover(
                palette = palette,
                title = title,
                thumbnailUrl = thumbnailUrl,
                size = 176.dp,
                shape = if (isCircular) CircleShape else MaterialTheme.shapes.extraLarge,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (onCreatorClick != null) {
                TextButton(onClick = onCreatorClick) {
                    Text(text = creatorLabel)
                }
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = creatorLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onPlay,
                    enabled = playbackEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Icon(
                        imageVector = PaintIcons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reproducir")
                }

                FilledTonalButton(
                    onClick = onShuffle,
                    enabled = playbackEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                ) {
                    Icon(
                        imageVector = PaintIcons.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Aleatorio")
                }
            }

            if (secondaryActionLabel != null && onSecondaryAction != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSecondaryAction,
                    enabled = playbackEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = PaintIcons.Queue,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(secondaryActionLabel)
                }
            }

            if (extraContent != null) {
                Spacer(modifier = Modifier.height(8.dp))
                extraContent()
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private sealed interface DetailState<out T> {
    data object Loading : DetailState<Nothing>
    data object Missing : DetailState<Nothing>
    data object Failed : DetailState<Nothing>
    data class Ready<T>(val detail: T) : DetailState<T>
}

private enum class PlaylistPageStatus { Idle, Loading, Failed }

@Composable
private fun PlaylistPagination(status: PlaylistPageStatus, onLoad: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        when (status) {
            PlaylistPageStatus.Idle -> OutlinedButton(onClick = onLoad) { Text("Cargar más canciones") }
            PlaylistPageStatus.Loading -> {
                val phase = rememberSkeletonPhase()
                TrackRowSkeleton(phase = phase, titleFraction = 0.66f, subtitleFraction = 0.40f)
                TrackRowSkeleton(phase = phase, titleFraction = 0.54f, subtitleFraction = 0.34f)
            }
            PlaylistPageStatus.Failed -> {
                Text("No se pudieron cargar más canciones", textAlign = TextAlign.Center)
                OutlinedButton(onClick = onLoad) { Text("Reintentar") }
            }
        }
    }
}

@Composable
private fun <T : Any> loadedDetail(
    catalog: CatalogGateway,
    id: String,
    missingMessage: String,
    errorMessage: String,
    onBack: () -> Unit,
    modifier: Modifier,
    loadingContent: @Composable () -> Unit,
    revision: Any? = null,
    load: suspend () -> T?,
): T? {
    var attempt by remember(catalog, id) { mutableIntStateOf(0) }
    var state by remember(catalog, id, revision, attempt) { mutableStateOf<DetailState<T>>(DetailState.Loading) }
    LaunchedEffect(catalog, id, revision, attempt) {
        state = try {
            load()?.let { DetailState.Ready(it) } ?: DetailState.Missing
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            DetailState.Failed
        }
    }

    when (val result = state) {
        is DetailState.Ready -> return result.detail
        DetailState.Loading -> loadingContent()
        DetailState.Missing -> DetailNotice(missingMessage, onBack, modifier)
        DetailState.Failed -> DetailNotice(errorMessage, onBack, modifier, onRetry = { attempt++ })
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailLoadingSkeleton(
    isCircular: Boolean,
    showIndexNumbers: Boolean,
    showSecondaryAction: Boolean,
    showAlbumsRow: Boolean,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val phase = rememberSkeletonPhase()
    val colors = MaterialTheme.colorScheme
    val titles = floatArrayOf(0.72f, 0.56f, 0.78f, 0.60f, 0.68f, 0.52f)
    val subtitles = floatArrayOf(0.42f, 0.34f, 0.46f, 0.36f, 0.40f, 0.32f)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(bottom = bottomContentPadding),
    ) {
        item(key = "detail_skeleton_header") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(colors.primaryContainer.copy(alpha = 0.35f), Color.Transparent),
                        ),
                    ),
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        navigationIconContentColor = colors.onSurface,
                    ),
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = PaintIcons.ArrowBack,
                                contentDescription = "Volver",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    },
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 20.dp),
                ) {
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.size(176.dp),
                        shape = if (isCircular) CircleShape else MaterialTheme.shapes.extraLarge,
                    )
                    Spacer(Modifier.height(18.dp))
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.width(210.dp).height(24.dp),
                        shape = RoundedCornerShape(8.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.width(126.dp).height(14.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.fillMaxWidth(0.76f).height(12.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SkeletonBox(
                            phase = phase,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = CircleShape,
                        )
                        SkeletonBox(
                            phase = phase,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = CircleShape,
                        )
                    }
                    if (showSecondaryAction) {
                        Spacer(Modifier.height(10.dp))
                        SkeletonBox(
                            phase = phase,
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            shape = CircleShape,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
        items(if (showAlbumsRow) 4 else 6) { index ->
            TrackRowSkeleton(
                phase = phase,
                showIndex = showIndexNumbers,
                titleFraction = titles[index],
                subtitleFraction = subtitles[index],
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (showAlbumsRow) {
            item(key = "detail_skeleton_albums") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.width(136.dp).height(18.dp),
                        shape = RoundedCornerShape(7.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CarouselCardSkeleton(phase = phase, modifier = Modifier.weight(1f))
                        CarouselCardSkeleton(phase = phase, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailNotice(
    message: String,
    onBack: () -> Unit,
    modifier: Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (onRetry != null) Button(onClick = onRetry) { Text("Reintentar") }
            TextButton(onClick = onBack) { Text("Volver") }
        }
    }
}

@Composable
private fun DetailMessage(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    )
}

private fun detailLink(id: String, placeholderPrefix: String, open: (String) -> Unit): (() -> Unit)? {
    if (id.isBlank() || id.startsWith(placeholderPrefix)) return null
    return { open(id) }
}
