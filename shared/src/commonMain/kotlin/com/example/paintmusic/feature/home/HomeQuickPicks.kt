package com.example.paintmusic.feature.home

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi

/**
 * Cuadrícula horizontal perezosa (LazyRow con snap por columna) optimizada para
 * selecciones rápidas y descubrimiento de canciones sin inflar páginas enteras.
 */
@Composable
internal fun HomeQuickPicks(
    section: HomeSectionUi,
    availableWidth: Dp,
    playback: HomePlayback,
    actions: HomeActions,
) {
    val rows = section.rowsPerColumn.coerceIn(2, 5)
    val columns = remember(section.items, rows) { section.items.chunked(rows) }
    if (columns.isEmpty()) return

    val rowState = rememberLazyListState()
    val snapBehavior = rememberSnapFlingBehavior(
        lazyListState = rowState,
        snapPosition = SnapPosition.Start,
    )
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val wide = availableWidth >= 680.dp * fontScale && columns.size >= 2
    val columnWidth = when {
        wide -> ((availableWidth - HomeColumnGap) / 2f).coerceAtLeast(260.dp)
        columns.size == 1 -> availableWidth
        // Deja asomar la siguiente columna desde la derecha; HomeItemRow ya incluye 16.dp al borde.
        else -> (availableWidth - 28.dp).coerceIn(256.dp, 376.dp)
    }

    LazyRow(
        state = rowState,
        flingBehavior = snapBehavior,
        modifier = Modifier.fillMaxWidth(),
        // HomeItemRow + TrackRowItem ya añaden 16.dp internos a la izquierda de la portada.
        contentPadding = PaddingValues(end = if (columns.size == 1 && !wide) 0.dp else HomeMargin),
        horizontalArrangement = Arrangement.spacedBy(if (wide) HomeColumnGap else 0.dp),
    ) {
        itemsIndexed(
            items = columns,
            key = { index, column -> "$index:${column.firstOrNull()?.itemKey.orEmpty()}" },
        ) { _, columnItems ->
            Column(modifier = Modifier.width(columnWidth)) {
                columnItems.forEachIndexed { rowIndex, item ->
                    androidx.compose.runtime.key(rowIndex, item.itemKey) {
                        HomeItemRow(
                            item = item,
                            playback = playback,
                            actions = actions,
                            isQuickPick = section.type == HomeSectionType.QUICK_PICKS,
                        )
                    }
                }
            }
        }
    }
}
