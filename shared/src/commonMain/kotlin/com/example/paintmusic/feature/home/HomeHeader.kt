package com.example.paintmusic.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeChipUi
import com.example.paintmusic.core.ui.PaintIcons

private val LogoBars = floatArrayOf(0.38f, 0.74f, 1f, 0.56f, 0.3f)

@Composable
internal fun HomeHeader(
    chips: List<HomeChipUi>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val selectedIndex = chips.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val tabs = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    LaunchedEffect(selectedIndex, chips.size) {
        if (chips.isEmpty()) return@LaunchedEffect
        val layout = tabs.layoutInfo
        if (layout.visibleItemsInfo.isEmpty()) return@LaunchedEffect
        val tab = layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        if (tab == null || tab.offset < layout.viewportStartOffset ||
            tab.offset + tab.size > layout.viewportEndOffset
        ) {
            tabs.animateScrollToItem(selectedIndex)
        }
    }

    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(end = 12.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chips.isEmpty()) {
            Text(
                "Inicio",
                modifier = Modifier.weight(1f).padding(start = 16.dp),
                style = MaterialTheme.typography.headlineMedium,
            )
        } else {
            LazyRow(
                state = tabs,
                modifier = Modifier.weight(1f).selectableGroup().drawWithCache {
                    val edge = Brush.horizontalGradient(
                        colors = listOf(colors.background.copy(alpha = 0f), colors.background),
                        startX = (size.width - 18.dp.toPx()).coerceAtLeast(0f),
                    )
                    onDrawWithContent {
                        drawContent()
                        if (tabs.canScrollForward) drawRect(edge)
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(chips, key = { it.id }) { chip ->
                    val selected = selectedId == chip.id
                    val first = chip.id == chips.first().id
                    Box(
                        Modifier.clip(MaterialTheme.shapes.medium)
                            .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(chip.id) })
                            .heightIn(min = 52.dp).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 12.dp),
                        ) {
                            if (first) MusicMark()
                            Text(
                                text = if (first && chip.id == "mood-all") "Para ti" else chip.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                                    .size(24.dp, 3.dp).background(colors.primary, CircleShape),
                            )
                        }
                    }
                }
            }
        }
        IconButton(
            onClick = onSearch,
            modifier = Modifier.padding(start = 6.dp).background(colors.surfaceContainer, CircleShape),
        ) {
            Icon(PaintIcons.Search, contentDescription = "Buscar música", modifier = Modifier.size(23.dp))
        }
    }
}

@Composable
private fun MusicMark() {
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primary, colors.secondary))
    Canvas(Modifier.size(22.dp)) {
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
