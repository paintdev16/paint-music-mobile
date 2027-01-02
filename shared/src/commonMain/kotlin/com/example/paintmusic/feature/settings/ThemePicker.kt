package com.example.paintmusic.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.core.theme.PaintDarkColorScheme
import com.example.paintmusic.core.theme.PaintLightColorScheme

@Composable
internal fun ThemePicker(selected: ThemeModeUi, onSelect: (ThemeModeUi) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .selectableGroup(),
        ) {
            val stacked = maxWidth < 250.dp * LocalDensity.current.fontScale
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeModeUi.entries.forEach { mode ->
                        ThemeOption(mode, mode == selected, onSelect, true, Modifier.fillMaxWidth())
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemeModeUi.entries.forEach { mode ->
                        ThemeOption(mode, mode == selected, onSelect, false, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeOption(
    mode: ThemeModeUi,
    selected: Boolean,
    onSelect: (ThemeModeUi) -> Unit,
    stacked: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.4f),
        animationSpec = tween(durationMillis = 180),
        label = "theme_border",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "theme_label",
    )
    val option = modifier.clip(shape).selectable(
        selected = selected,
        role = Role.RadioButton,
        onClick = { onSelect(mode) },
    )
    val preview: @Composable (Modifier) -> Unit = { size ->
        Surface(
            modifier = size,
            shape = shape,
            border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                when (mode) {
                    ThemeModeUi.LIGHT -> drawPlayer(PaintLightColorScheme)
                    ThemeModeUi.DARK -> drawPlayer(PaintDarkColorScheme)
                    ThemeModeUi.SYSTEM -> {
                        drawPlayer(PaintLightColorScheme)
                        clipRect(left = this.size.width / 2) { drawPlayer(PaintDarkColorScheme) }
                    }
                }
            }
        }
    }
    val label: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (selected) {
                Canvas(Modifier.size(13.dp)) {
                    val middle = Offset(size.width * 0.4f, size.height * 0.74f)
                    drawLine(colors.primary, Offset(size.width * 0.1f, center.y), middle, 2.dp.toPx(), StrokeCap.Round)
                    drawLine(colors.primary, middle, Offset(size.width * 0.9f, size.height * 0.23f), 2.dp.toPx(), StrokeCap.Round)
                }
            }
            Text(
                mode.label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = labelColor,
            )
        }
    }
    if (stacked) {
        Row(option, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            preview(Modifier.width(88.dp).height(54.dp))
            label()
        }
    } else {
        Column(option, horizontalAlignment = Alignment.CenterHorizontally) {
            preview(Modifier.fillMaxWidth().height(68.dp))
            Row(Modifier.padding(top = 8.dp, bottom = 2.dp)) { label() }
        }
    }
}

private fun DrawScope.drawPlayer(colors: ColorScheme) {
    drawRect(colors.surfaceContainer)
    val inset = minOf(size.width * 0.13f, size.height * 0.2f)
    val side = size.height * 0.42f
    val top = size.height * 0.19f
    val tint = Brush.linearGradient(
        listOf(colors.primary, colors.secondary),
        start = Offset(inset, top),
        end = Offset(inset + side, top + side),
    )
    drawRoundRect(tint, Offset(inset, top), Size(side, side), CornerRadius(side * 0.24f))
    drawCircle(colors.surface, side * 0.23f, Offset(inset + side / 2, top + side / 2))
    val left = inset + side + size.width * 0.08f
    val width = (size.width - inset - left).coerceAtLeast(0f)
    val stroke = size.height * 0.065f
    drawRoundRect(colors.onSurface, Offset(left, top + side * 0.23f), Size(width, stroke), CornerRadius(stroke))
    drawRoundRect(colors.outline, Offset(left, top + side * 0.62f), Size(width * 0.65f, stroke), CornerRadius(stroke))
    val y = size.height * 0.79f
    val thumb = Offset(size.width * 0.43f, y)
    drawLine(colors.outlineVariant, Offset(inset, y), Offset(size.width - inset, y), 2.dp.toPx(), StrokeCap.Round)
    drawLine(colors.primary, Offset(inset, y), thumb, 2.dp.toPx(), StrokeCap.Round)
    drawCircle(colors.primary, 3.dp.toPx(), thumb)
}
