package com.example.paintmusic.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeChipUi

private val LogoBars = floatArrayOf(0.42f, 0.78f, 1f, 0.58f, 0.34f)
private val PillShape = RoundedCornerShape(10.dp)

/**
 * Categorías horizontales en formato de pills modernas que permanecen fijas
 * bajo el área segura mientras el buscador se oculta al desplazarse.
 */
@Composable
internal fun HomeTabs(
    chips: List<HomeChipUi>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val selectedIndex = chips.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val tabsState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)

    LaunchedEffect(selectedIndex, chips.size) {
        val layout = tabsState.layoutInfo
        if (layout.visibleItemsInfo.isEmpty()) return@LaunchedEffect
        val tab = layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        if (tab == null || tab.offset < layout.viewportStartOffset ||
            tab.offset + tab.size > layout.viewportEndOffset
        ) {
            tabsState.animateScrollToItem(selectedIndex)
        }
    }

    LazyRow(
        state = tabsState,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp)
            .fadeHorizontalEdges(tabsState, colors.background)
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = HomeMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(chips, key = { it.id }) { chip ->
            val selected = selectedId == chip.id
            val isFirst = chip.id == chips.first().id
            val containerColor by animateColorAsState(
                targetValue = if (selected) colors.onSurface else colors.surfaceContainer,
                animationSpec = tween(durationMillis = 180),
                label = "home_tab_container",
            )
            val labelColor by animateColorAsState(
                targetValue = if (selected) colors.surface else colors.onSurfaceVariant,
                animationSpec = tween(durationMillis = 180),
                label = "home_tab_label",
            )

            Surface(
                shape = PillShape,
                color = containerColor,
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(chip.id) },
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (isFirst) MusicMark(inverted = selected)
                    Text(
                        text = if (isFirst && chip.id == "mood-all") "Para ti" else chip.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// Degradados ligeros sobre el color de fondo, sin buffer GPU offscreen.
private fun Modifier.fadeHorizontalEdges(state: LazyListState, backgroundColor: Color) =
    drawWithCache {
        val edge = 20.dp.toPx()
        val left = Brush.horizontalGradient(
            colors = listOf(backgroundColor, Color.Transparent),
            startX = 0f,
            endX = edge,
        )
        val right = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, backgroundColor),
            startX = size.width - edge,
            endX = size.width,
        )
        val rtl = layoutDirection == LayoutDirection.Rtl
        onDrawWithContent {
            drawContent()
            if (state.canScrollBackward) {
                drawRect(
                    brush = if (rtl) right else left,
                    topLeft = if (rtl) Offset(size.width - edge, 0f) else Offset.Zero,
                    size = Size(edge, size.height),
                )
            }
            if (state.canScrollForward) {
                drawRect(
                    brush = if (rtl) left else right,
                    topLeft = if (rtl) Offset.Zero else Offset(size.width - edge, 0f),
                    size = Size(edge, size.height),
                )
            }
        }
    }

@Composable
private fun MusicMark(inverted: Boolean) {
    val colors = MaterialTheme.colorScheme
    val start = if (inverted) colors.primaryContainer else colors.primary
    val end = if (inverted) colors.tertiaryContainer else colors.secondary
    val gradient = Brush.linearGradient(listOf(start, end))
    Canvas(Modifier.size(16.dp)) {
        val step = size.width / LogoBars.size
        val barWidth = step * 0.66f
        LogoBars.forEachIndexed { index, fraction ->
            val height = size.height * fraction
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(index * step + (step - barWidth) / 2f, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}
