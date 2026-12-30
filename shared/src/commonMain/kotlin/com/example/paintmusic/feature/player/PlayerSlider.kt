package com.example.paintmusic.feature.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSlider(
    accent: Color,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val active = isDragged || isPressed

    val trackHeight by animateDpAsState(
        targetValue = if (active) 7.dp else 4.dp,
        label = "slider_track_height",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (active) 14.dp else 10.dp,
        label = "slider_thumb_size",
    )
    val activeColor = if (enabled) accent else colors.onSurface.copy(alpha = 0.35f)
    val inactiveColor = colors.onSurface.copy(alpha = if (enabled) 0.20f else 0.08f)

    val sliderState = remember { SliderState(value = value) }
    SideEffect {
        if (!isDragged) {
            sliderState.value = value
        }
    }

    Slider(
        state = sliderState,
        onValueChange = { fraction ->
            val clamped = fraction.coerceIn(0f, 1f)
            sliderState.value = clamped
            onValueChange(clamped)
        },
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.height(48.dp),
        thumb = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(activeColor),
                )
            }
        },
        track = { state ->
            val fraction = state.value.coerceIn(0f, 1f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight),
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = radius,
                )
                val activeWidth = size.width * fraction
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset.Zero,
                        size = Size(activeWidth, size.height),
                        cornerRadius = radius,
                    )
                }
            }
        },
    )
}
