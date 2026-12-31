package com.example.paintmusic.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import kotlin.math.roundToInt

/**
 * Controlador ligero y determinista para colapsar el buscador al bajar y mostrarlo al subir,
 * sin `TopAppBarState`, sin bucles de layout y sin competir con `PullToRefreshBox`.
 */
@Stable
private class HomeHeaderScrollController {
    var heightPx by mutableFloatStateOf(0f)
        private set
    var offsetPx by mutableFloatStateOf(0f)
        private set

    val collapsedFraction: Float
        get() = if (heightPx > 0f) (-offsetPx / heightPx).coerceIn(0f, 1f) else 0f

    fun updateHeight(height: Int) {
        val next = height.toFloat()
        if (next > 0f && heightPx != next) {
            heightPx = next
            offsetPx = offsetPx.coerceIn(-next, 0f)
        }
    }

    fun expand() {
        offsetPx = 0f
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (heightPx <= 0f || available.y == 0f) return Offset.Zero
            val prev = offsetPx
            val next = (prev + available.y).coerceIn(-heightPx, 0f)
            val consumed = next - prev
            if (consumed != 0f) {
                offsetPx = next
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    state: HomeState,
    catalog: CatalogGateway,
    playback: HomePlayback,
    actions: HomeActions,
    bottomContentPadding: Dp,
    onSearch: () -> Unit,
    onPlayAll: (List<TrackUi>) -> Unit,
    onOpenSection: (HomeSectionUi) -> Unit,
    modifier: Modifier = Modifier,
    profileButton: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dynamicChips = catalog.homeChipsFlow?.collectAsState()?.value
    val availableChips = dynamicChips ?: catalog.homeChips
    val chips = remember(availableChips) { availableChips.distinctBy { it.id } }
    val defaultChipId = chips.firstOrNull()?.id ?: state.chipId
    val headerScroll = remember(state.chipId) { HomeHeaderScrollController() }
    val pullState = rememberPullToRefreshState()

    val handledGeneration = rememberSaveable(state.chipId) { mutableIntStateOf(state.feedGeneration) }
    LaunchedEffect(state, state.feedGeneration) {
        if (handledGeneration.intValue != state.feedGeneration) {
            handledGeneration.intValue = state.feedGeneration
            headerScroll.expand()
        }
    }

    LaunchedEffect(state, catalog, state.feedGeneration) {
        snapshotFlow {
            val layout = state.listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (!state.refreshing && layout.totalItemsCount > 0 && last >= 0 && last >= layout.totalItemsCount - 2) {
                state.nextPageToken
            } else {
                null
            }
        }.collect { token ->
            if (!token.isNullOrBlank()) state.loadMore(catalog)
        }
    }

    val status = state.status
    val loaded = status as? HomeUiStatus.Loaded
    val sections = remember(
        status,
        state.compositionMode,
        state.refreshCycle,
        state.forgottenLocal,
        state.feedGeneration,
        playback.currentId,
    ) {
        state.visibleSections(currentTrackId = playback.currentId)
    }
    val showModeToggle = loaded != null &&
        (loaded.feed.source == HomeFeedSource.OFFICIAL_ACCOUNT ||
            loaded.feed.source == HomeFeedSource.OFFICIAL_PUBLIC) &&
        sections.size >= 2

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(bottom = bottomContentPadding + 6.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val availableWidth = maxWidth.coerceAtMost(840.dp)
        Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            // HomeHeader se mide sin recortar dentro de collapsingHeader para impedir bucles de layout.
            Box(Modifier.collapsingHeader(headerScroll)) {
                HomeHeader(
                    onSearch = onSearch,
                    profileButton = profileButton,
                    modifier = Modifier.onSizeChanged { headerScroll.updateHeight(it.height) },
                )
            }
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
                state = pullState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(headerScroll.nestedScrollConnection),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        modifier = Modifier.align(Alignment.TopCenter),
                        isRefreshing = state.refreshing,
                        state = pullState,
                        containerColor = colors.surfaceContainerHigh,
                        color = colors.primary,
                    )
                },
            ) {
                // key(state.feedGeneration) recrea el LazyColumn con un LazyListState(0, 0) limpio
                // tras cada refresh manual o cambio de modo, sin desmontar PullToRefreshBox.
                key(state.feedGeneration) {
                    LazyColumn(
                        state = state.listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = HomeMargin),
                        verticalArrangement = Arrangement.spacedBy(HomeSectionSpacing),
                    ) {
                        state.refreshError?.let { errorMsg ->
                            item(key = "refresh_error:${state.feedGeneration}") {
                                Surface(
                                    color = colors.errorContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = HomeMargin),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 14.dp, end = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = errorMsg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onErrorContainer,
                                            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                                        )
                                        TextButton(onClick = state::refresh) {
                                            Text("Reintentar")
                                        }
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
                                    key = { section -> "${state.chipId}:${state.feedGeneration}:${section.id}" },
                                    contentType = { section -> section.layout },
                                ) { section ->
                                    HomeSectionRenderer(
                                        section = section,
                                        availableWidth = availableWidth,
                                        playback = playback,
                                        actions = actions,
                                        onPlayAll = onPlayAll,
                                        onSeeAll = onOpenSection,
                                    )
                                }

                                if (state.loadingMore) {
                                    item(key = "home_loading_more:${state.feedGeneration}") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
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
                                    item(key = "composition_mode_toggle:${state.feedGeneration}") {
                                        HomeModeSwitcher(
                                            selected = state.compositionMode,
                                            onSelect = state::setMode,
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

@Composable
private fun HomeModeSwitcher(
    selected: HomeFeedCompositionMode,
    onSelect: (HomeFeedCompositionMode) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeMargin, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.24f)),
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeFeedCompositionMode.entries.forEach { mode ->
                    val isSelected = selected == mode
                    val container by animateColorAsState(
                        targetValue = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                        animationSpec = tween(durationMillis = 180),
                        label = "home_mode_container",
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 180),
                        label = "home_mode_label",
                    )
                    Surface(
                        shape = CircleShape,
                        color = container,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Tab) { onSelect(mode) },
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = labelColor,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.collapsingHeader(controller: HomeHeaderScrollController): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        val offset = controller.offsetPx.roundToInt().coerceIn(-placeable.height, 0)
        val visibleHeight = (placeable.height + offset).coerceAtLeast(0)
        layout(placeable.width, visibleHeight) {
            if (visibleHeight > 0) {
                placeable.placeRelativeWithLayer(0, offset) {
                    val progress = controller.collapsedFraction
                    alpha = 1f - progress * progress
                }
            }
        }
    }
