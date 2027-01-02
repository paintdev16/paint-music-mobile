package com.example.paintmusic.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Fase compartida de shimmer (0f → 1f) leída únicamente en la fase de dibujo
 * para evitar recomposiciones por cuadro y mantener sincronizadas todas las piezas.
 */
@Composable
fun rememberSkeletonPhase(durationMillis: Int = 1250): State<Float> {
    val transition = rememberInfiniteTransition(label = "paint_skeleton")
    return transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "paint_skeleton_phase",
    )
}

@Composable
fun SkeletonBox(
    phase: State<Float>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                val width = size.width
                val height = size.height
                if (width <= 0f || height <= 0f) return@drawBehind
                val progress = phase.value
                val band = (width * 0.55f).coerceAtLeast(120f)
                val startX = width * progress - band * 0.5f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(baseColor, highlightColor, baseColor),
                        start = Offset(startX, 0f),
                        end = Offset(startX + band, height * 0.65f),
                    ),
                )
            },
    )
}

@Composable
fun TrackRowSkeleton(
    phase: State<Float>,
    modifier: Modifier = Modifier,
    artworkSize: Dp = 48.dp,
    artworkShape: Shape = RoundedCornerShape(10.dp),
    titleFraction: Float = 0.68f,
    subtitleFraction: Float = 0.42f,
    showIndex: Boolean = false,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showIndex) {
            Box(
                modifier = Modifier.size(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                SkeletonBox(
                    phase = phase,
                    modifier = Modifier.size(width = 16.dp, height = 12.dp),
                    shape = RoundedCornerShape(4.dp),
                    baseColor = baseColor,
                    highlightColor = highlightColor,
                )
            }
        } else {
            SkeletonBox(
                phase = phase,
                modifier = Modifier.size(artworkSize),
                shape = artworkShape,
                baseColor = baseColor,
                highlightColor = highlightColor,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SkeletonBox(
                phase = phase,
                modifier = Modifier.fillMaxWidth(titleFraction).height(14.dp),
                shape = RoundedCornerShape(6.dp),
                baseColor = baseColor,
                highlightColor = highlightColor,
            )
            SkeletonBox(
                phase = phase,
                modifier = Modifier.fillMaxWidth(subtitleFraction).height(10.dp),
                shape = RoundedCornerShape(5.dp),
                baseColor = baseColor,
                highlightColor = highlightColor,
            )
        }
    }
}

@Composable
fun CarouselCardSkeleton(
    phase: State<Float>,
    modifier: Modifier = Modifier,
    circular: Boolean = false,
    aspectRatio: Float = 1f,
    titleFraction: Float = 0.76f,
    subtitleFraction: Float = 0.48f,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (circular) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SkeletonBox(
            phase = phase,
            modifier = Modifier.fillMaxWidth().aspectRatio(aspectRatio),
            shape = if (circular) CircleShape else RoundedCornerShape(14.dp),
        )
        SkeletonBox(
            phase = phase,
            modifier = Modifier.fillMaxWidth(titleFraction).height(12.dp),
            shape = RoundedCornerShape(6.dp),
        )
        SkeletonBox(
            phase = phase,
            modifier = Modifier.fillMaxWidth(subtitleFraction).height(10.dp),
            shape = RoundedCornerShape(5.dp),
        )
    }
}
