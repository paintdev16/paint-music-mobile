package com.example.paintmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HeatmapUi
import com.example.paintmusic.core.model.formatDuration
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PlayerTimeline(
    positionSec: Int,
    durationSec: Int,
    loading: Boolean,
    accent: Color,
    onSeekTo: (Int) -> Unit,
    heatmap: HeatmapUi? = null,
    skipSegments: List<Pair<Float, Float>> = emptyList(),
) {
    val colors = MaterialTheme.colorScheme
    val known = durationSec > 0
    val canSeek = known && !loading
    var preview by remember(durationSec, canSeek) { mutableStateOf<Float?>(null) }
    val position = if (known) positionSec.coerceIn(0, durationSec) else positionSec.coerceAtLeast(0)
    val elapsed = formatDuration(preview?.let { (it * durationSec).roundToInt() } ?: position)
    val total = if (known) formatDuration(durationSec) else "–:––"
    val activeHeatmap = heatmap?.takeIf {
        known && it.points.size >= 2 &&
            (it.durationSec <= 0f || abs(it.durationSec - durationSec) <= maxOf(5f, durationSec * 0.05f))
    }

    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (activeHeatmap != null || (known && skipSegments.isNotEmpty())) {
                val markerColor = colors.tertiary.copy(alpha = 0.62f)
                Canvas(Modifier.matchParentSize().padding(horizontal = 7.dp)) {
                    val centerY = size.height / 2f
                    if (activeHeatmap != null) {
                        val pts = activeHeatmap.points
                        val maxHeight = 16.dp.toPx()
                        val path = Path().apply {
                            moveTo(0f, centerY)
                            val step = size.width / (pts.size - 1).coerceAtLeast(1)
                            for (i in pts.indices) {
                                val x = i * step
                                val y = centerY - pts[i].coerceIn(0f, 1f) * maxHeight
                                lineTo(x, y)
                            }
                            lineTo(size.width, centerY)
                            close()
                        }
                        drawPath(
                            path = path,
                            brush = Brush.verticalGradient(
                                colors = listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.04f)),
                                startY = centerY - maxHeight,
                                endY = centerY,
                            ),
                        )
                    }
                    if (known && skipSegments.isNotEmpty()) {
                        val markHeight = 4.dp.toPx()
                        val radius = CornerRadius(markHeight / 2f, markHeight / 2f)
                        for ((start, end) in skipSegments) {
                            val sx = start.coerceIn(0f, 1f) * size.width
                            val ex = end.coerceIn(0f, 1f) * size.width
                            if (ex > sx) {
                                drawRoundRect(
                                    color = markerColor,
                                    topLeft = Offset(sx, centerY - markHeight / 2f),
                                    size = Size(ex - sx, markHeight),
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }
                }
            }
            PlayerSlider(
                accent = accent,
                value = preview ?: if (known) position.toFloat() / durationSec else 0f,
                onValueChange = { preview = it },
                onValueChangeFinished = {
                    if (canSeek) preview?.let { onSeekTo((it * durationSec).roundToInt()) }
                    preview = null
                },
                enabled = canSeek,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "Posición de reproducción"
                    stateDescription = if (known) "$elapsed de $total" else elapsed
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = elapsed,
                style = MaterialTheme.typography.labelMedium,
                color = if (preview != null) accent else colors.onSurfaceVariant,
            )
            Text(text = total, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}
