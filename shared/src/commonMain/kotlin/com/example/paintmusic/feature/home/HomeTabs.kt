package com.example.paintmusic.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeChipUi

private val LogoBars = floatArrayOf(0.38f, 0.74f, 1f, 0.56f, 0.3f)

/**
 * Fila horizontal desplazable de categorías independiente de [HomeHeader].
 * Permanece fija bajo la barra de estado cuando el buscador se oculta al bajar.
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
            .height(48.dp)
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(chips, key = { it.id }) { chip ->
            val selected = selectedId == chip.id
            val isFirst = chip.id == chips.first().id
            val textColor by animateColorAsState(
                targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
                animationSpec = tween(durationMillis = 180),
                label = "tab_text_color",
            )
            val indicatorWidth by animateDpAsState(
                targetValue = if (selected) 24.dp else 0.dp,
                animationSpec = tween(durationMillis = 220),
                label = "tab_indicator_width",
            )

            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(chip.id) },
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (isFirst) MusicMark()
                    Text(
                        text = if (isFirst && chip.id == "mood-all") "Para ti" else chip.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (indicatorWidth > 0.dp) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 3.dp)
                            .width(indicatorWidth)
                            .height(3.dp)
                            .background(colors.primary, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicMark() {
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primary, colors.secondary))
    Canvas(Modifier.size(20.dp)) {
        val step = size.width / LogoBars.size
        val width = step * 0.68f
        LogoBars.forEachIndexed { index, fraction ->
            val height = size.height * fraction
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(index * step + (step - width) / 2f, (size.height - height) / 2f),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2f),
            )
        }
    }
}
