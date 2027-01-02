package com.example.paintmusic.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.isLikedMusicPlaylist

private val QuickAccessTileShape = RoundedCornerShape(10.dp)
private val QuickAccessGap = 8.dp
private val SpeedDialScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.48f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.78f),
)

internal fun speedDialColumns(availableWidth: Dp, fontScale: Float): Int {
    val safeScale = fontScale.coerceAtLeast(1f)
    return if (availableWidth < 360.dp * safeScale || fontScale > 1.3f) 2 else 3
}

internal fun paginateSpeedDialItems(items: List<HomeItemUi>, columns: Int): List<List<HomeItemUi>> {
    val safeColumns = columns.coerceAtLeast(1)
    return items.chunked(safeColumns * 3)
}

internal fun HomeItemUi.speedDialPinId(): String? = when (this) {
    is HomeItemUi.TrackItem -> track.id.takeIf(String::isNotBlank)
    is HomeItemUi.VideoItem -> track.id.takeIf(String::isNotBlank)
    is HomeItemUi.PlaylistItem -> playlist.id.takeIf(String::isNotBlank)
    is HomeItemUi.ArtistItem -> artist.id.takeIf(String::isNotBlank)
    is HomeItemUi.AlbumItem -> album.id.takeIf(String::isNotBlank)
    is HomeItemUi.RadioItem -> (playlistId ?: id).takeIf(String::isNotBlank)
    is HomeItemUi.PodcastShowItem,
    is HomeItemUi.PodcastEpisodeItem,
    is HomeItemUi.UnknownItem,
    -> null
}

internal fun orderSpeedDialWithPins(items: List<HomeItemUi>, pinnedIds: Set<String>): List<HomeItemUi> {
    if (pinnedIds.isEmpty()) return items
    val (pinned, unpinned) = items.partition { item ->
        val pinId = item.speedDialPinId()
        pinId != null && pinId in pinnedIds
    }
    return if (pinned.isEmpty()) items else pinned + unpinned
}

internal fun HomeItemUi.showsSpeedDialChevron(): Boolean = when (this) {
    is HomeItemUi.PlaylistItem,
    is HomeItemUi.ArtistItem,
    is HomeItemUi.RadioItem,
    is HomeItemUi.AlbumItem,
    -> true
    is HomeItemUi.TrackItem,
    is HomeItemUi.VideoItem,
    is HomeItemUi.PodcastShowItem,
    is HomeItemUi.PodcastEpisodeItem,
    is HomeItemUi.UnknownItem,
    -> false
}

internal fun HomeItemUi.isCurrentSpeedDialItem(currentId: String?): Boolean =
    currentId != null && trackOrNull?.id == currentId

internal fun HomeItemUi.isLikedMusicItem(): Boolean =
    this is HomeItemUi.PlaylistItem && isLikedMusicPlaylist(playlist.id, playlist.title)

/**
 * Cuadrícula paginada estilo YouTube Music "Speed Dial / Acceso rápido".
 * Conserva todos los elementos agrupados en páginas 3×3 (o 2×3 en pantallas compactas
 * / fuente grande), con título superpuesto sobre degradado oscuro, flecha `>` en
 * colecciones, pines opcionales por pulsación larga y borde destacado únicamente si
 * la canción actual ya pertenece al pool.
 */
@Composable
internal fun HomeQuickAccessGrid(
    section: HomeSectionUi,
    availableWidth: Dp,
    playback: HomePlayback,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val columns = speedDialColumns(availableWidth, density.fontScale)
    val orderedItems = remember(section.items, actions.pinnedIds) {
        orderSpeedDialWithPins(section.items, actions.pinnedIds)
    }
    val pages = remember(orderedItems, columns) { paginateSpeedDialItems(orderedItems, columns) }
    if (pages.isEmpty()) return

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val tileWidth = ((availableWidth - HomeMargin * 2 - QuickAccessGap * (columns - 1)) / columns)
        .coerceAtLeast(1.dp)
    val targetSizePx = remember(tileWidth, density.density) {
        with(density) { tileWidth.roundToPx() }.coerceAtLeast(1)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            key = { pageIndex -> "$pageIndex:${pages[pageIndex].firstOrNull()?.itemKey.orEmpty()}" },
            contentPadding = PaddingValues(horizontal = HomeMargin),
            pageSpacing = QuickAccessGap,
            verticalAlignment = Alignment.Top,
            userScrollEnabled = pages.size > 1,
            modifier = Modifier.fillMaxWidth(),
        ) { pageIndex ->
            val rows = remember(pages[pageIndex], columns) { pages[pageIndex].chunked(columns) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(QuickAccessGap),
            ) {
                rows.forEachIndexed { rowIndex, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(QuickAccessGap),
                    ) {
                        rowItems.forEachIndexed { colIndex, item ->
                            key(rowIndex, colIndex, item.itemKey) {
                                QuickAccessTile(
                                    item = item,
                                    targetSizePx = targetSizePx,
                                    playback = playback,
                                    actions = actions,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (pages.size > 1) {
            SpeedDialPageIndicator(
                pageCount = pages.size,
                currentPage = pagerState.currentPage,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun SpeedDialPageIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val selected = index == currentPage
            Box(
                modifier = Modifier
                    .size(if (selected) 7.dp else 5.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) colors.onBackground else colors.onSurfaceVariant.copy(alpha = 0.42f),
                    ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickAccessTile(
    item: HomeItemUi,
    targetSizePx: Int,
    playback: HomePlayback,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val media = item.media()
    val isArtist = item is HomeItemUi.ArtistItem
    val isCurrent = item.isCurrentSpeedDialItem(playback.currentId)
    val showChevron = item.showsSpeedDialChevron()
    val pinId = item.speedDialPinId()
    val isPinned = pinId != null && pinId in actions.pinnedIds
    val togglePin = actions.onTogglePin?.takeIf { pinId != null }
    val canPin = togglePin != null
    var menuExpanded by remember(item.itemKey) { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val chevronRotation = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -90f else 90f
    val borderModifier = if (isCurrent) {
        Modifier.border(width = 2.dp, color = colors.onBackground, shape = QuickAccessTileShape)
    } else {
        Modifier
    }
    val typeLabel = when (item) {
        is HomeItemUi.PlaylistItem -> if (item.isMix) "Mix" else "Playlist"
        is HomeItemUi.ArtistItem -> "Artista"
        is HomeItemUi.AlbumItem -> "Álbum"
        is HomeItemUi.RadioItem -> "Radio"
        is HomeItemUi.VideoItem -> "Video"
        is HomeItemUi.PodcastShowItem -> "Podcast"
        is HomeItemUi.PodcastEpisodeItem -> "Episodio"
        is HomeItemUi.TrackItem, is HomeItemUi.UnknownItem -> null
    }
    val baseLabel = if (typeLabel != null) "${media.title}, $typeLabel" else media.title
    val accessibilityLabel = if (isPinned) "$baseLabel, fijado" else baseLabel
    val currentState = when {
        !isCurrent -> null
        playback.isLoading -> "Cargando"
        playback.isPlaying -> "Reproduciendo"
        else -> "En pausa"
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(QuickAccessTileShape)
            .then(borderModifier)
            .combinedClickable(
                onClick = { actions.open(item) },
                onLongClick = if (canPin) {
                    { menuExpanded = true }
                } else {
                    null
                },
            )
            .semantics {
                contentDescription = accessibilityLabel
                if (currentState != null) stateDescription = currentState
            },
    ) {
        if (isArtist) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                ArtworkCover(
                    palette = media.palette,
                    title = media.title,
                    thumbnailUrl = media.image,
                    size = Dp.Unspecified,
                    targetSizePx = targetSizePx,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 18.dp)
                        .clearAndSetSemantics {},
                )
            }
        } else {
            ArtworkCover(
                palette = media.palette,
                title = media.title,
                thumbnailUrl = media.image,
                size = Dp.Unspecified,
                targetSizePx = targetSizePx,
                shape = QuickAccessTileShape,
                placeholderIcon = if (item.isLikedMusicItem()) PaintIcons.ThumbUp else null,
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SpeedDialScrimBrush),
        )
        if (isPinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = PaintIcons.Pin,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showChevron) {
                Icon(
                    imageVector = PaintIcons.ChevronDown,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp).rotate(chevronRotation),
                )
            }
        }
        if (togglePin != null) {
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Text(if (isPinned) "Quitar de acceso rápido" else "Fijar en acceso rápido")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = PaintIcons.Pin,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        togglePin(item)
                    },
                )
            }
        }
    }
}
