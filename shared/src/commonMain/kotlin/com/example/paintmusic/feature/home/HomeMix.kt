package com.example.paintmusic.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

@Composable
internal fun HomeMix(
    title: String,
    mix: SongMix,
    onPlay: (shuffle: Boolean) -> Unit,
) {
    val tracks = mix.tracks
    val lead = tracks.firstOrNull() ?: return
    val artists = remember(tracks) {
        tracks.map { it.primaryArtistName?.takeIf(String::isNotBlank) ?: it.artistName }
            .filter { it.isNotBlank() }.distinct().take(3).joinToString(", ")
    }
    var artworkTint by remember(lead.id, lead.thumbnailUrl) { mutableStateOf<Color?>(null) }
    val tint by animateColorAsState(artworkTint ?: lead.palette.middle, tween(350), label = "mixTint")
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 600.dp
        val side = if (wide) 154.dp else (maxWidth * 0.44f).coerceAtMost(192.dp)
        val artwork: @Composable () -> Unit = {
            RecordSleeve(
                track = lead,
                side = side,
                tint = tint,
                onColor = { artworkTint = it },
                enabled = !mix.loading,
                onPlay = { onPlay(false) },
            )
        }
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val compact = maxWidth / LocalDensity.current.fontScale < 200.dp
                        val type = MaterialTheme.typography
                        Text(
                            title,
                            style = if (compact) type.headlineMedium else type.headlineLarge,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    Text(
                        artists.ifBlank { "${tracks.size} canciones" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onPlay(true) }, enabled = !mix.loading) {
                    Icon(PaintIcons.Shuffle, "Reproducir mix en aleatorio")
                }
                Surface(
                    onClick = { onPlay(false) },
                    enabled = !mix.loading,
                    modifier = Modifier.size(54.dp),
                    shape = CircleShape,
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (mix.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp).semantics { contentDescription = "Preparando mix" },
                                color = colors.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(PaintIcons.Play, "Reproducir mix de ${tracks.size} canciones", Modifier.size(32.dp))
                        }
                    }
                }
            }
        }

        if (wide) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                artwork()
                details(Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                artwork()
                details(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun RecordSleeve(
    track: TrackUi,
    side: Dp,
    tint: Color,
    onColor: (Color) -> Unit,
    enabled: Boolean,
    onPlay: () -> Unit,
) {
    val sleeve = RoundedCornerShape(10.dp)
    val width = side * 1.54f
    Box(
        modifier = Modifier.width(width + 34.dp).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().graphicsLayer { scaleX = 1.65f }
                .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.32f), tint.copy(alpha = 0f)))),
        )
        Box(
            modifier = Modifier.padding(vertical = 18.dp).width(width).clickable(enabled = enabled, onClick = onPlay),
            contentAlignment = Alignment.CenterStart,
        ) {
            Vinyl(tint, Modifier.align(Alignment.CenterEnd).size(side * 0.96f))
            ArtworkCover(
                palette = track.palette,
                title = track.title,
                thumbnailUrl = track.thumbnailUrl,
                size = side,
                shape = sleeve,
                onArtworkColor = onColor,
                modifier = Modifier.graphicsLayer {
                    shape = sleeve
                    shadowElevation = 9.dp.toPx()
                },
            )
        }
    }
}

@Composable
private fun Vinyl(tint: Color, modifier: Modifier) {
    val edge = MaterialTheme.colorScheme.outlineVariant
    val disc = remember(tint) {
        val dark = lerp(Color.Black, tint, 0.06f)
        val reflection = lerp(dark, Color.White, 0.27f)
        Brush.sweepGradient(
            0f to dark, 0.08f to dark, 0.15f to reflection, 0.23f to dark,
            0.55f to dark, 0.65f to reflection, 0.75f to dark,
            0.87f to lerp(dark, tint, 0.20f), 1f to dark,
        )
    }
    Canvas(modifier) {
        val radius = size.minDimension / 2
        drawCircle(disc, radius)
        drawCircle(edge.copy(alpha = 0.55f), radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        val groove = Stroke(0.55.dp.toPx())
        repeat(24) { index ->
            drawCircle(
                Color.White.copy(alpha = if (index % 6 == 0) 0.18f else 0.07f),
                radius * (0.40f + index * 0.024f),
                style = groove,
            )
        }
        drawCircle(tint, radius * 0.32f)
        drawCircle(Color.White.copy(alpha = 0.28f), radius * 0.24f, style = groove)
        drawCircle(Color.Black, radius * 0.045f)
    }
}
