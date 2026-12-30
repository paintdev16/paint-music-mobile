package com.example.paintmusic.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow

private const val BarCount = 5

internal fun waveformLevel(packed: Long, index: Int): Float {
    val shift = (BarCount - 1 - index) * 8
    return ((packed ushr shift) and 0xffL) / 255f
}

@Composable
internal fun PlaybackWaveform(waveform: Flow<Long>?, accent: Color) {
    // Collect only while the header is visible and playing. Reset on track changes.
    val packed = if (waveform == null) 0L else key(waveform) {
        waveform.collectAsState(initial = 0L).value
    }
    val bars = List(BarCount) { index ->
        animateFloatAsState(
            targetValue = waveformLevel(packed, index),
            animationSpec = tween(95),
            label = "waveform$index",
        )
    }
    Canvas(Modifier.size(width = 23.dp, height = 18.dp)) {
        val barWidth = 3.dp.toPx()
        val step = (size.width - barWidth) / (BarCount - 1)
        val corner = CornerRadius(barWidth / 2f)
        bars.forEachIndexed { index, level ->
            val height = barWidth + (size.height - barWidth) * level.value
            drawRoundRect(
                color = accent,
                topLeft = Offset(index * step, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = corner,
            )
        }
    }
}
