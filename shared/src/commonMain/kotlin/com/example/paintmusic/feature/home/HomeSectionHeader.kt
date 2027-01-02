package com.example.paintmusic.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

/**
 * Cabecera editorial de sección con kicker opcional encima del título, miniatura circular,
 * reproducción rápida y acceso discreto a "Ver todo".
 */
@Composable
internal fun HomeSectionHeader(
    section: HomeSectionUi,
    availableWidth: Dp,
    onPlayAll: (() -> Unit)?,
    onSeeAll: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val compact = availableWidth < 360.dp * fontScale || fontScale > 1.3f
    val hasSubtitle = !section.subtitle.isNullOrBlank() && section.subtitle != section.title
    val chevronRotation = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -90f else 90f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = HomeMargin, end = if (onPlayAll == null && onSeeAll == null) HomeMargin else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!section.thumbnailUrl.isNullOrBlank() && !compact) {
            ArtworkCover(
                palette = CoverPalette(colors.primaryContainer, colors.surfaceContainerHigh, colors.surface, colors.primary),
                title = section.title,
                thumbnailUrl = section.thumbnailUrl,
                size = 38.dp,
                shape = CircleShape,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            if (hasSubtitle) {
                Text(
                    text = section.subtitle.orEmpty().uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (onPlayAll != null) {
            if (compact) {
                IconButton(
                    onClick = onPlayAll,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = PaintIcons.Play,
                        contentDescription = "Reproducir ${section.title}",
                        tint = colors.primary,
                        modifier = Modifier
                            .size(30.dp)
                            .background(colors.primary.copy(alpha = 0.12f), CircleShape)
                            .padding(6.dp),
                    )
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onPlayAll),
                ) {
                    Text(
                        text = "Reproducir todo",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
        if (onSeeAll != null) {
            IconButton(
                onClick = onSeeAll,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = PaintIcons.ChevronDown,
                    contentDescription = "Ver todo",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                )
            }
        }
    }
}
