package com.example.paintmusic.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import kotlin.math.roundToInt

private val SearchBarSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    state: HomeState,
    catalog: CatalogGateway,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    bottomContentPadding: Dp,
    onSearch: () -> Unit,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayMix: (List<TrackUi>, Boolean) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenSection: (HomeSectionUi) -> Unit,
    onStartRadio: (HomeItemUi.RadioItem) -> Unit,
    onOpenUnknown: (String) -> Unit,
    modifier: Modifier = Modifier,
    profileButton: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dynamicChips = catalog.homeChipsFlow?.collectAsState()?.value
    val chips = dynamicChips ?: catalog.homeChips
    val defaultChipId = chips.firstOrNull()?.id ?: state.chipId
    val density = LocalDensity.current
    val searchBar = rememberTopAppBarState()
    val searchScroll = TopAppBarDefaults.enterAlwaysScrollBehavior(
        scrollableState = state.listState,
        state = searchBar,
        snapAnimationSpec = SearchBarSpring,
    )

    LaunchedEffect(state.listState, state.hasMorePages, catalog) {
        if (!state.hasMorePages) return@LaunchedEffect
        snapshotFlow {
            val layout = state.listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 2
        }.collect { nearBottom ->
            if (nearBottom) {
                state.loadMore(catalog)
            }
        }
    }

    LaunchedEffect(state.chipId) {
        if (searchBar.heightOffset == 0f) return@LaunchedEffect
        // Un nuevo gesto en la lista puede interrumpir la apertura al cambiar de categoría.
        state.listState.scroll {
            animate(searchBar.heightOffset, 0f, animationSpec = SearchBarSpring) { offset, _ ->
                searchBar.heightOffset = offset
            }
        }
    }

    val status = state.status
    val loaded = status as? HomeUiStatus.Loaded
    val sections = remember(
        status,
        state.compositionMode,
        state.refreshCycle,
        state.forgottenLocal,
        currentTrackId,
    ) {
        state.visibleSections(currentTrackId = currentTrackId)
    }
    val showModeToggle = loaded != null &&
        (loaded.feed.source == HomeFeedSource.OFFICIAL_ACCOUNT ||
            loaded.feed.source == HomeFeedSource.OFFICIAL_PUBLIC) &&
        sections.size >= 2

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val width = maxWidth.coerceAtMost(840.dp)
        val fontScale = density.fontScale.coerceIn(1f, 1.5f)
        val cardSize = (width * 0.39f * fontScale).coerceIn(124.dp, 184.dp)

        Column(Modifier.widthIn(max = width).fillMaxSize().statusBarsPadding()) {
            HomeHeader(
                onSearch = onSearch,
                profileButton = profileButton,
                modifier = Modifier.collapsingSearchBar(searchBar),
            )
            HomeTabs(
                chips = chips,
                selectedId = state.chipId,
                onSelect = { id ->
                    state.selectChip(if (id == state.chipId) defaultChipId else id)
                },
            )

            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = state::refresh,
                modifier = Modifier.fillMaxSize().nestedScroll(searchScroll.nestedScrollConnection),
            ) {
                LazyColumn(
                    state = state.listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomContentPadding),
                ) {
                    state.refreshError?.let { errorMsg ->
                        item(key = "refresh_error") {
                            Surface(
                                color = colors.errorContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = errorMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onErrorContainer,
                                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                                    )
                                    TextButton(onClick = state::refresh) { Text("Reintentar") }
                                }
                            }
                        }
                    }

                    when (status) {
                        HomeUiStatus.Loading -> item(key = "home_skeleton") {
                            HomeLoadingSkeleton()
                        }
                        HomeUiStatus.Empty -> item(key = "home_empty") {
                            HomeEmptyState(onSearch = onSearch, onRetry = state::refresh)
                        }
                        is HomeUiStatus.Error -> item(key = "home_error") {
                            HomeErrorState(onRetry = state::refresh)
                        }
                        is HomeUiStatus.Loaded -> {
                            if (sections.isEmpty()) {
                                item(key = "home_empty") {
                                    HomeEmptyState(onSearch = onSearch, onRetry = state::refresh)
                                }
                            }
                            items(
                                items = sections,
                                key = { section -> "${state.chipId}:${section.id}" },
                            ) { section ->
                                HomeSectionRenderer(
                                    section = section,
                                    cardSize = cardSize,
                                    currentTrackId = currentTrackId,
                                    isPlaying = isPlaying,
                                    isLoading = isLoading,
                                    onPlayTrack = onPlayTrack,
                                    onPlaySectionTracks = { tracks, shuffle -> onPlayMix(tracks, shuffle) },
                                    onPlayNext = onPlayNext,
                                    onEnqueue = onEnqueue,
                                    onOpenAlbum = onOpenAlbum,
                                    onOpenPlaylist = onOpenPlaylist,
                                    onOpenArtist = onOpenArtist,
                                    onStartRadio = onStartRadio,
                                    onSeeAll = onOpenSection,
                                    onOpenUnknown = onOpenUnknown,
                                )
                            }

                            if (state.loadingMore) {
                                item(key = "home_loading_more") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                }
                            }

                            if (showModeToggle) {
                                item(key = "composition_mode_toggle") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        HomeFeedCompositionMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = state.compositionMode == mode,
                                                onClick = { state.setMode(mode) },
                                                label = { Text(mode.label) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Medir siempre la barra completa evita que se comprima el texto mientras se oculta.
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.collapsingSearchBar(state: TopAppBarState): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val bar = measurable.measure(constraints.copy(minHeight = 0))
        val limit = -bar.height.toFloat()
        if (state.heightOffsetLimit != limit) {
            val fraction = state.collapsedFraction
            state.heightOffsetLimit = limit
            state.heightOffset = limit * fraction
        }
        val offset = state.heightOffset.roundToInt().coerceIn(-bar.height, 0)
        val visibleHeight = bar.height + offset
        layout(bar.width, visibleHeight) {
            if (visibleHeight > 0) {
                bar.placeRelativeWithLayer(0, offset) {
                    val progress = state.collapsedFraction
                    alpha = 1f - progress * progress
                }
            }
        }
    }
