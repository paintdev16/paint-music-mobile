package com.example.paintmusic.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons

/**
 * Tarjeta principal destacada para `HERO_MIX` (p. ej. Mi Supermix o mixes personalizados únicos).
 */
@Composable
internal fun HomeHeroMixCard(
    item: HomeItemUi,
    actions: HomeActions,
    modifier: Modifier = Modifier,
) {
    val media = item.media()
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { actions.open(item) },
        color = colors.primaryContainer.copy(alpha = 0.42f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomeMargin),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            colors.primaryContainer.copy(alpha = 0.55f),
                            colors.surfaceContainerLow.copy(alpha = 0.3f),
                        ),
                    ),
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ArtworkCover(
                palette = media.palette,
                title = media.title,
                thumbnailUrl = media.image,
                size = 84.dp,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.clearAndSetSemantics {},
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (media.subtitle.isNotBlank()) {
                    Text(
                        text = media.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = PaintIcons.Play,
                    contentDescription = "Reproducir ${media.title}",
                    tint = colors.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Tarjeta destacada tonal para elementos únicos (radios, mixes, álbumes o podcasts).
 */
@Composable
internal fun HomeFeaturedCard(
    item: HomeItemUi,
    actions: HomeActions,
    compact: Boolean = false,
) {
    val media = item.media()
    val colors = MaterialTheme.colorScheme
    val playable = item is HomeItemUi.TrackItem || item is HomeItemUi.VideoItem || item is HomeItemUi.RadioItem
    Surface(
        onClick = { actions.open(item) },
        color = if (compact) Color.Transparent else colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = if (compact) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.2f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 4.dp else HomeMargin),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (compact) 7.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = media.palette,
                title = media.title,
                thumbnailUrl = media.image,
                size = if (compact) 48.dp else 68.dp,
                modifier = Modifier.clearAndSetSemantics {},
                shape = if (item is HomeItemUi.ArtistItem) CircleShape else RoundedCornerShape(12.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (media.subtitle.isNotBlank()) {
                    Text(
                        text = media.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!compact && playable) {
                Icon(
                    imageVector = PaintIcons.Play,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
