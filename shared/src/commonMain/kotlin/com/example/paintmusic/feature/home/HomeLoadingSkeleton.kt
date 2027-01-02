package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.ui.CarouselCardSkeleton
import com.example.paintmusic.core.ui.SkeletonBox
import com.example.paintmusic.core.ui.rememberSkeletonPhase

private val SpeedDialTileShape = RoundedCornerShape(10.dp)
private val SpeedDialSkeletonGap = 8.dp
private val SpeedDialTitleFractions = floatArrayOf(0.66f, 0.52f, 0.74f)

/**
 * Esqueleto de carga alineado 1:1 con el Inicio real de PaintMusic:
 * cuadrícula Speed Dial 3×3 (o 2×3 en compactas / fuente grande) sin cabecera
 * con indicador de páginas `• · ·`, seguida de carruseles con tarjeta lateral asomando.
 */
@Composable
internal fun HomeLoadingSkeleton(
    availableWidth: Dp = 392.dp,
    modifier: Modifier = Modifier,
) {
    val phase = rememberSkeletonPhase()
    val fontScale = LocalDensity.current.fontScale
    val columns = speedDialColumns(availableWidth, fontScale)
    val cardWidth = (availableWidth * 0.41f).coerceIn(148.dp, 184.dp)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HomeSectionSpacing),
    ) {
        // Esqueleto de Speed Dial / Acceso rápido (sin cabecera superior).
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HomeMargin),
                verticalArrangement = Arrangement.spacedBy(SpeedDialSkeletonGap),
            ) {
                repeat(3) { rowIndex ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SpeedDialSkeletonGap),
                    ) {
                        repeat(columns) { colIndex ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f),
                            ) {
                                SkeletonBox(
                                    phase = phase,
                                    modifier = Modifier.matchParentSize(),
                                    shape = SpeedDialTileShape,
                                )
                                SkeletonBox(
                                    phase = phase,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(horizontal = 8.dp, vertical = 8.dp)
                                        .fillMaxWidth(
                                            SpeedDialTitleFractions[(rowIndex + colIndex) % SpeedDialTitleFractions.size],
                                        )
                                        .height(10.dp),
                                    shape = RoundedCornerShape(4.dp),
                                    baseColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    highlightColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { index ->
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.size(if (index == 0) 7.dp else 5.dp),
                        shape = CircleShape,
                    )
                }
            }
        }

        // Esqueleto de carrusel estándar (p. ej. De la comunidad / Playlists / Álbumes).
        SkeletonCarouselSection(
            phase = phase,
            titleWidth = 158.dp,
            cardWidth = cardWidth,
            showActionPill = true,
            showAvatarHeader = false,
        )

        // Esqueleto de sección con avatar + kicker (p. ej. SIMILARES A ...).
        SkeletonCarouselSection(
            phase = phase,
            titleWidth = 128.dp,
            cardWidth = cardWidth,
            showActionPill = false,
            showAvatarHeader = true,
        )
    }
}

@Composable
private fun SkeletonCarouselSection(
    phase: State<Float>,
    titleWidth: Dp,
    cardWidth: Dp,
    showActionPill: Boolean,
    showAvatarHeader: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HomeMargin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showAvatarHeader) {
                SkeletonBox(
                    phase = phase,
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (showAvatarHeader) {
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.width(78.dp).height(10.dp),
                        shape = RoundedCornerShape(4.dp),
                    )
                }
                SkeletonBox(
                    phase = phase,
                    modifier = Modifier.width(titleWidth).height(20.dp),
                    shape = RoundedCornerShape(7.dp),
                )
            }
            if (showActionPill) {
                SkeletonBox(
                    phase = phase,
                    modifier = Modifier.width(92.dp).height(28.dp),
                    shape = CircleShape,
                )
            }
            SkeletonBox(
                phase = phase,
                modifier = Modifier.size(22.dp),
                shape = CircleShape,
            )
        }
        PeekingCarouselRowSkeleton(phase = phase, cardWidth = cardWidth)
    }
}

@Composable
private fun PeekingCarouselRowSkeleton(
    phase: State<Float>,
    cardWidth: Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = HomeMargin),
    ) {
        Row(
            modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
            horizontalArrangement = Arrangement.spacedBy(HomeColumnGap),
        ) {
            CarouselCardSkeleton(
                phase = phase,
                modifier = Modifier.width(cardWidth),
                titleFraction = 0.78f,
                subtitleFraction = 0.50f,
            )
            CarouselCardSkeleton(
                phase = phase,
                modifier = Modifier.width(cardWidth),
                titleFraction = 0.64f,
                subtitleFraction = 0.42f,
            )
            CarouselCardSkeleton(
                phase = phase,
                modifier = Modifier.width(cardWidth),
                titleFraction = 0.72f,
                subtitleFraction = 0.46f,
            )
        }
    }
}

/** Esqueleto compacto para la carga progresiva de páginas adicionales en Inicio. */
@Composable
internal fun HomeLoadMoreSkeleton(
    availableWidth: Dp = 392.dp,
    modifier: Modifier = Modifier,
) {
    val phase = rememberSkeletonPhase()
    val cardWidth = (availableWidth * 0.41f).coerceIn(148.dp, 184.dp)
    Box(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        SkeletonCarouselSection(
            phase = phase,
            titleWidth = 142.dp,
            cardWidth = cardWidth,
            showActionPill = false,
            showAvatarHeader = false,
        )
    }
}

@Composable
internal fun HomeEmptyState(
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Sin recomendaciones",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Elige otra categoría o busca música para empezar.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onSearch) { Text("Buscar música") }
        TextButton(onClick = onRetry) { Text("Actualizar") }
    }
}

@Composable
internal fun HomeErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "No se pudo cargar Inicio",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Revisa tu conexión y vuelve a intentarlo.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry) { Text("Reintentar") }
    }
}
