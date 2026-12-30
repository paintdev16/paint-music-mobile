package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

/**
 * Cabecera reutilizable para secciones de Inicio con soporte de subtítulo,
 * miniatura opcional, reproducción de sección y acción «Ver todo».
 */
@Composable
internal fun HomeSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    thumbnailUrl: String? = null,
    onPlayAll: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val titleStyle = MaterialTheme.typography.titleLarge
    val labelStyle = MaterialTheme.typography.labelLarge

    val titleBlock: @Composable (Modifier) -> Unit = { m ->
        Row(
            modifier = m,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                ArtworkCover(
                    palette = CoverPalette(
                        colors.primaryContainer,
                        colors.surfaceContainerHigh,
                        colors.surfaceContainer,
                        colors.primary,
                    ),
                    title = title,
                    thumbnailUrl = thumbnailUrl,
                    size = 38.dp,
                    shape = RoundedCornerShape(10.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = title,
                    style = titleStyle,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
        }
    }

    val hasTrailing = (actionLabel != null && onAction != null) || onPlayAll != null
    if (!hasTrailing) {
        titleBlock(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp))
        return
    }

    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 4.dp),
    ) {
        val titleWidth = measurer.measure(title, titleStyle, softWrap = false).size.width
        val labelWidth = if (actionLabel != null) {
            measurer.measure(actionLabel, labelStyle, softWrap = false).size.width
        } else {
            0
        }
        val extraWidth = with(LocalDensity.current) {
            (if (onPlayAll != null) 44.dp else 0.dp).roundToPx() +
                (if (actionLabel != null) 34.dp else 0.dp).roundToPx()
        }
        val stack = actionLabel != null && titleWidth + labelWidth + extraWidth > constraints.maxWidth
        val actions: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onPlayAll != null) {
                    IconButton(onClick = onPlayAll) {
                        Icon(
                            imageVector = PaintIcons.Play,
                            contentDescription = "Reproducir $title",
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (actionLabel != null && onAction != null) {
                    TextButton(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(actionLabel, style = labelStyle, maxLines = 1)
                    }
                }
            }
        }
        if (stack) {
            Column(Modifier.fillMaxWidth()) {
                titleBlock(Modifier.fillMaxWidth().padding(end = 10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                titleBlock(Modifier.weight(1f))
                actions()
            }
        }
    }
}
