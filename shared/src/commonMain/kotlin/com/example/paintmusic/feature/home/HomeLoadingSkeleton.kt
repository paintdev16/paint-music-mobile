package com.example.paintmusic.feature.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Esqueleto de carga ligero que anima la opacidad únicamente en la fase de dibujo
 * (`graphicsLayer`), evitando recomposiciones por cuadro.
 */
@Composable
internal fun HomeLoadingSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "home_skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "home_skeleton_alpha",
    )
    val fill = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomeMargin, vertical = 10.dp)
            .graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Esqueleto de selecciones rápidas
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(168.dp).height(20.dp).clip(RoundedCornerShape(8.dp)).background(fill))
            repeat(4) { index ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(fill))
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.72f else 0.56f)
                                .height(13.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(fill),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.44f else 0.34f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(fill),
                        )
                    }
                }
            }
        }
        // Esqueleto de carrusel
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(152.dp).height(20.dp).clip(RoundedCornerShape(8.dp)).background(fill))
            Row(horizontalArrangement = Arrangement.spacedBy(HomeColumnGap)) {
                repeat(2) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(fill))
                        Box(Modifier.fillMaxWidth(0.76f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                        Box(Modifier.fillMaxWidth(0.48f).height(10.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                    }
                }
            }
        }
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
