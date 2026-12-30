package com.example.paintmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.example.paintmusic.core.model.EqualizerPresetUi

// Visual reference only. Mirrors EqualizerPreset::settings in paint-core/src/session/equalizer.rs.
private val presetGainsDb = mapOf(
    EqualizerPresetUi.Flat to FloatArray(10),
    EqualizerPresetUi.BassBoost to floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    EqualizerPresetUi.TrebleBoost to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 4f, 5f, 6f),
    EqualizerPresetUi.Vocal to floatArrayOf(-2f, -2f, -1f, 1.5f, 3.5f, 4f, 3f, 1f, -1f, -2f),
    EqualizerPresetUi.Rock to floatArrayOf(4.5f, 3.5f, 2f, 0.5f, -1f, -0.5f, 1.5f, 3.5f, 4.5f, 4.5f),
    EqualizerPresetUi.Pop to floatArrayOf(-1f, 1.5f, 3f, 3.5f, 1.5f, -0.5f, -1f, 1f, 2.5f, 3f),
    EqualizerPresetUi.Jazz to floatArrayOf(3f, 2.5f, 1.5f, 2f, -1.5f, -1.5f, 0f, 1.5f, 3f, 3.5f),
    EqualizerPresetUi.Classical to floatArrayOf(3.5f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 3.5f),
    EqualizerPresetUi.Electronic to floatArrayOf(5f, 4.5f, 2f, 0f, -2f, 0.5f, 1.5f, 3.5f, 4.5f, 5f),
    EqualizerPresetUi.Acoustic to floatArrayOf(3f, 2.5f, 1f, 0.5f, 1.5f, 2f, 2.5f, 2f, 1.5f, 1f),
)

@Composable
internal fun EqualizerPreview(
    preset: EqualizerPresetUi,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val gains = presetGainsDb[preset] ?: return
    Canvas(modifier) {
        val step = size.width / gains.size
        val width = step * 0.60f
        val radius = CornerRadius(width / 2)
        gains.forEachIndexed { index, gain ->
            // Map -2…+6 dB to 20…100% so the quietest bands remain visible.
            val height = size.height * (gain + 4f) / 10f
            drawRoundRect(
                color = color,
                topLeft = Offset(index * step + (step - width) / 2, size.height - height),
                size = Size(width, height),
                cornerRadius = radius,
            )
        }
    }
}
