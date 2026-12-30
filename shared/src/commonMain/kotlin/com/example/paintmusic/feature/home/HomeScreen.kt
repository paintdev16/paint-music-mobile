package com.example.paintmusic.feature.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.MediaSquareCard
import com.example.paintmusic.core.ui.TrackRowItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    state: HomeState,
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onSearch: () -> Unit,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayMix: (List<TrackUi>, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = catalog.homeChips
    val defaultChipId = chips.firstOrNull()?.id ?: state.chipId
    val selectedMood = chips.firstOrNull { it.id == state.chipId && it.id != defaultChipId }
    val homeListState = rememberLazyListState()
    var expanded by rememberSaveable(state.chipId) { mutableStateOf(false) }
    val currentId = playbackState.current?.track?.id
    val isPlaying = playbackState.isPlaying
    val isLoading = playbackState.isLoading

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val width = maxWidth.coerceAtMost(840.dp)
        val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        val recentSize = (width * 0.265f * fontScale).coerceIn(92.dp, 144.dp)
        val cardSize = (width * 0.39f * fontScale).coerceIn(124.dp, 184.dp)
        val history = if (selectedMood == null) catalog.listeningHistory?.collectAsState()?.value else null
        val recent = remember(history) { recentHomeTracks(history.orEmpty()) }
        val status = state.status
        val mix = state.mix
        val loaded = status as? HomeUiStatus.Loaded
        val tracks = loaded?.feed?.tracks.orEmpty()

        Column(Modifier.widthIn(max = width).fillMaxSize()) {
            HomeHeader(
                chips = chips,
                selectedId = state.chipId,
                onSelect = { id ->
                    homeListState.requestScrollToItem(0)
                    state.selectChip(if (id == state.chipId) defaultChipId else id)
                },
                onSearch = onSearch,
            )
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = state::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = homeListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomContentPadding),
                ) {
                    if (mix != null) {
                        item(key = "mix") {
                            HomeMix(
                                title = selectedMood?.label ?: "Tu mix",
                                mix = mix,
                                onPlay = { shuffle -> onPlayMix(mix.tracks, shuffle) },
                            )
                        }
                    }

                    if (recent.isNotEmpty()) {
                        item(key = "recent") {
                            RecentTracks(
                                tracks = recent,
                                side = recentSize,
                                currentId = currentId,
                                playing = isPlaying,
                                loading = isLoading,
                                onPlay = onPlayTrack,
                            )
                        }
                    }

                    if (status !is HomeUiStatus.Loaded) {
                        item(key = "status") {
                            HomeNotice(status, state.refreshing, state::refresh, onSearch)
                        }
                        return@LazyColumn
                    }

                    if (tracks.isNotEmpty()) {
                        item(key = "recommendations") {
                            HomeSectionTitle(
                                title = "Recomendadas",
                                actionLabel = when {
                                    tracks.size <= RecommendationPreviewSize -> null
                                    expanded -> "Ver menos"
                                    else -> "Ver todas"
                                },
                                onAction = { expanded = !expanded },
                            )
                        }
                        items(
                            items = if (expanded) tracks else tracks.take(RecommendationPreviewSize),
                            key = { "track-${it.id}" },
                        ) { track ->
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentId,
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
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    if (status.feed.playlists.isNotEmpty()) {
                        item(key = "playlists-${state.chipId}") {
                            HomeShelf("Playlists", status.feed.playlists, { it.id }) { playlist ->
                                MediaSquareCard(
                                    title = playlist.title,
                                    subtitle = playlist.author.ifBlank { "Playlist" },
                                    palette = playlist.palette,
                                    thumbnailUrl = playlist.thumbnailUrl,
                                    cardWidth = cardSize,
                                    onClick = { onOpenPlaylist(playlist.id) },
                                )
                            }
                        }
                    }

                    if (status.feed.albums.isNotEmpty()) {
                        item(key = "albums-${state.chipId}") {
                            HomeShelf("Álbumes", status.feed.albums, { it.id }) { album ->
                                MediaSquareCard(
                                    title = album.title,
                                    subtitle = album.artistName.ifBlank { album.subtitle },
                                    palette = album.palette,
                                    thumbnailUrl = album.thumbnailUrl,
                                    cardWidth = cardSize,
                                    onClick = { onOpenAlbum(album.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeNotice(
    status: HomeUiStatus,
    refreshing: Boolean,
    onRetry: () -> Unit,
    onSearch: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (status == HomeUiStatus.Loading || refreshing) {
        HomeLoadingSkeleton()
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val empty = status == HomeUiStatus.Empty
        Text(
            text = if (empty) "Sin recomendaciones" else "No se pudo cargar Inicio",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (empty) "Elige otra categoría o busca una canción." else "Revisa tu conexión y vuelve a intentarlo.",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = if (empty) onSearch else onRetry) {
            Text(if (empty) "Buscar música" else "Reintentar")
        }
        if (empty) TextButton(onClick = onRetry) { Text("Actualizar") }
    }
}

@Composable
private fun HomeLoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "home_skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )
    val barColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = pulse)

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .width(156.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(barColor),
        )
        repeat(6) { index ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(barColor),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.72f else 0.58f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.44f else 0.38f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}
