package com.example.paintmusic.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.artistAndDuration

@Composable
internal fun Modifier.expandPlayerOnSwipe(
    expansion: PlayerExpansionState,
    onOpen: () -> Unit,
): Modifier {
    val thresholdPx = with(LocalDensity.current) { 40.dp.toPx() }
    val currentOnOpen by rememberUpdatedState(onOpen)
    return pointerInput(expansion, thresholdPx) {
        try {
            detectVerticalDragGestures(
                onDragEnd = { expansion.endDrag(thresholdPx, currentOnOpen) },
                onDragCancel = expansion::cancelDrag,
                onVerticalDrag = { _, delta -> expansion.dragBy(delta) },
            )
        } finally {
            expansion.cancelDrag()
        }
    }
}

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: () -> Unit = {},
) {
    val current = playbackState.current?.track ?: return
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val horizontalThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
    var dragX by remember { mutableFloatStateOf(0f) }
    val smoothProgress by animateFloatAsState(
        targetValue = playbackState.progressFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 320),
        label = "mini_player_progress",
    )

    Surface(
        onClick = onOpenFullPlayer,
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.28f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .graphicsLayer { translationX = (dragX * 0.25f).coerceIn(-28f, 28f) }
            .pointerInput(playbackState.canGoPrevious) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            dragX <= -horizontalThresholdPx -> onSkipNext()
                            dragX >= horizontalThresholdPx && playbackState.canGoPrevious -> onSkipPrevious()
                        }
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { _, delta -> dragX += delta },
                )
            },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                ArtworkCover(
                    palette = current.palette,
                    title = current.title,
                    thumbnailUrl = current.thumbnailUrl,
                    size = 42.dp,
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = current.artistAndDuration(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = colors.onBackground,
                    contentColor = colors.background,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp).semantics {
                                    contentDescription = "Cargando audio. Toca para pausar o reanudar"
                                },
                                color = colors.background,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) PaintIcons.Pause else PaintIcons.Play,
                                contentDescription = if (playbackState.isPlaying) "Pausar" else "Reproducir",
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(2.dp))

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = PaintIcons.SkipNext,
                        contentDescription = "Siguiente",
                        tint = colors.onSurface.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Razor-thin minimalist progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(colors.onSurface.copy(alpha = 0.08f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(smoothProgress)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
        }
    }
}
