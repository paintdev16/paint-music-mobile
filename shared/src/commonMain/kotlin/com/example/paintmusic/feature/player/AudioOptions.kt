package com.example.paintmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// Balance rows instead of leaving one item on its own when font scaling forces a wrap.
internal fun audioOptionRows(count: Int, width: Int, cellWidth: Int): List<Int> {
    if (count == 0) return emptyList()
    val capacity = (width / cellWidth).coerceIn(1, 5)
    val rows = (count + capacity - 1) / capacity
    return List(rows) { row -> count / rows + if (row < count % rows) 1 else 0 }
}

@Composable
internal fun <T> AudioOptions(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    preview: (@Composable (T, Color) -> Unit)? = null,
) {
    if (options.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val style = if (preview == null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val cellWidth = remember(options, label, style, measurer, density) {
        val textWidth = options.maxOf { measurer.measure(label(it), style, softWrap = false).size.width }
        with(density) { maxOf(48.dp.roundToPx(), textWidth + 12.dp.roundToPx()) }
    }
    val background = if (preview == null) colors.surfaceContainerHigh else Color.Transparent
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(background, RoundedCornerShape(16.dp)),
    ) {
        val width = constraints.maxWidth
        val rows = remember(options.size, width, cellWidth) { audioOptionRows(options.size, width, cellWidth) }
        Column(Modifier.selectableGroup()) {
            var offset = 0
            for (count in rows) {
                val start = offset
                offset += count
                Row(Modifier.fillMaxWidth()) {
                    repeat(count) { index ->
                        val item = options[start + index]
                        val active = item == selected
                        val fill = when {
                            !active -> Color.Transparent
                            !enabled -> colors.onSurface.copy(alpha = 0.08f)
                            preview != null -> colors.primary.copy(alpha = 0.15f)
                            else -> colors.primary
                        }
                        val ink = when {
                            !enabled -> colors.onSurface.copy(alpha = 0.48f)
                            !active -> colors.onSurfaceVariant
                            preview != null -> colors.primary
                            else -> colors.onPrimary
                        }
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (preview == null) 48.dp else 58.dp)
                                .clip(shape)
                                .selectable(
                                    selected = active,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(item) },
                                )
                                .padding(if (preview == null) 4.dp else 2.dp)
                                .background(fill, shape)
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                        ) {
                            preview?.invoke(item, ink)
                            Text(text = label(item), color = ink, style = style, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
