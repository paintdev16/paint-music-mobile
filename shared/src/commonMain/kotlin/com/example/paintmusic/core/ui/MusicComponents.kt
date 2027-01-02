package com.example.paintmusic.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.durationSubtitle

/**
 * Detecta la playlist especial de "Música que me/te gusta" (Liked Music) por ID o título.
 */
fun isLikedMusicPlaylist(id: String, title: String): Boolean {
    val normalizedId = id.trim().uppercase()
    if (normalizedId == "LM" || normalizedId == "VLLM" || normalizedId == "LL") return true
    val normalizedTitle = title.trim().lowercase()
    return normalizedTitle == "música que me gusta" ||
        normalizedTitle == "musica que me gusta" ||
        normalizedTitle == "música que te gusta" ||
        normalizedTitle == "musica que te gusta" ||
        normalizedTitle == "liked music"
}

/**
 * Portada artística procedural mientras la app opera con catálogo estático.
 * Al integrar `paint-core`, aquí se renderizará `Track::thumbnails` con fallback a este diseño.
 */
@Composable
fun ArtworkCover(
    palette: CoverPalette,
    title: String,
    modifier: Modifier = Modifier,
    thumbnailUrl: String? = null,
    size: Dp = 56.dp,
    targetSizePx: Int = 0,
    shape: Shape = MaterialTheme.shapes.medium,
    showMonogram: Boolean = true,
    placeholderIcon: ImageVector? = null,
    softFocus: Boolean = false,
    fitContent: Boolean = false,
    onArtworkColor: ((Color) -> Unit)? = null,
    onArtworkAspectRatio: ((Float) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val resolvedTargetSizePx = remember(size, targetSizePx, density.density) {
        when {
            targetSizePx > 0 -> targetSizePx
            size != Dp.Unspecified -> with(density) { size.roundToPx() }.coerceAtLeast(0)
            else -> 0
        }
    }
    var loadFailed by remember(thumbnailUrl) { mutableStateOf(false) }
    val hasRemoteUrl = !thumbnailUrl.isNullOrBlank()
    val showProceduralFallback = !hasRemoteUrl || loadFailed
    val boxModifier = if (size == Dp.Unspecified) modifier else modifier.size(size)
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(
        contentAlignment = Alignment.Center,
        modifier = boxModifier
            .clip(shape)
            .let { clipped ->
                if (showProceduralFallback) {
                    clipped.background(
                        Brush.linearGradient(
                            colors = listOf(palette.start, palette.middle, palette.end),
                        ),
                    )
                } else {
                    clipped.background(placeholderColor)
                }
            },
    ) {
        if (showProceduralFallback) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                drawCircle(
                    color = palette.accent.copy(alpha = 0.28f),
                    radius = w * 0.42f,
                    center = Offset(w * 0.82f, h * 0.18f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = w * 0.34f,
                    center = Offset(w * 0.18f, h * 0.84f),
                    style = Stroke(width = (w * 0.045f).coerceAtLeast(1.5f)),
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.14f),
                    radius = w * 0.18f,
                    center = Offset(w * 0.5f, h * 0.5f),
                )
            }

            if (placeholderIcon != null) {
                val iconModifier = if (size != Dp.Unspecified) {
                    Modifier.size((size * 0.40f).coerceIn(18.dp, 72.dp))
                } else {
                    Modifier.fillMaxSize(0.40f)
                }
                Icon(
                    imageVector = placeholderIcon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.94f),
                    modifier = iconModifier,
                )
            } else if (showMonogram) {
                val monogram = remember(title) {
                    title.trim().split(" ").filter { it.isNotEmpty() }.take(2)
                        .joinToString("") { it.first().uppercase() }
                        .ifEmpty { "PM" }
                }
                val monogramSp = if (size != Dp.Unspecified) {
                    (size.value * 0.24f).coerceIn(11f, 36f).sp
                } else {
                    24.sp
                }
                Text(
                    text = monogram,
                    color = Color.White.copy(alpha = 0.94f),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = monogramSp,
                    letterSpacing = (-0.5).sp,
                )
            }
        }

        if (hasRemoteUrl) {
            RemoteArtworkImage(
                url = thumbnailUrl,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                softFocus = softFocus,
                fitContent = fitContent,
                targetSizePx = resolvedTargetSizePx,
                onFailed = { loadFailed = true },
                onArtworkColor = onArtworkColor,
                onArtworkAspectRatio = onArtworkAspectRatio,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (subtitle != null) {
                Text(
                    text = subtitle.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
internal fun TrackUi.artistAndDuration(): String =
    durationSubtitle(artistName, LocalTrackDurations.current[id] ?: durationSec)

@Composable
internal fun TrackArtwork(
    track: TrackUi,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    side: Dp = 48.dp,
) {
    Box(contentAlignment = Alignment.Center) {
        ArtworkCover(
            palette = track.palette,
            title = track.title,
            thumbnailUrl = track.thumbnailUrl,
            size = side,
            modifier = Modifier.clearAndSetSemantics {},
            shape = RoundedCornerShape(10.dp),
        )
        if (isCurrent) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(side)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.48f)),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) PaintIcons.Pause else PaintIcons.Play,
                        contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

data class TrackMenuActions(
    val favoriteIds: Set<String> = emptySet(),
    val onToggleFavorite: ((TrackUi) -> Unit)? = null,
    val onAddToPlaylist: ((TrackUi) -> Unit)? = null,
)

val LocalTrackMenuActions = compositionLocalOf { TrackMenuActions() }

@Composable
fun TrackRowItem(
    track: TrackUi,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onGoToArtist: (() -> Unit)? = null,
    onGoToAlbum: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    indexNumber: Int? = null,
    isLoading: Boolean = false,
    titleMaxLines: Int = 1,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isCurrent) colors.primaryContainer.copy(alpha = 0.36f) else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
    ) {
        if (indexNumber != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(34.dp),
            ) {
                Text(
                    text = indexNumber.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) colors.primary else colors.onSurfaceVariant,
                )
            }
        } else {
            TrackArtwork(track, isCurrent, isPlaying, isLoading)
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (isCurrent) colors.primary else colors.onSurface,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (track.isExplicit) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = colors.surfaceContainerHighest,
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = "E",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                if (track.isVideo) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = colors.secondaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = "Video",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(1.dp))
            val subtitle = if (isCurrent && isLoading) {
                if (track.artistName.isBlank()) "Cargando audio…" else "${track.artistName} · Cargando audio…"
            } else {
                track.artistAndDuration()
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = PaintIcons.MoreVert,
                    contentDescription = "Más opciones",
                    tint = colors.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.size(19.dp),
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                val menuActions = LocalTrackMenuActions.current
                val isFavorite = track.id in menuActions.favoriteIds
                DropdownMenuItem(
                    text = { Text("Reproducir a continuación") },
                    onClick = {
                        menuExpanded = false
                        onPlayNext()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Añadir a la cola") },
                    onClick = {
                        menuExpanded = false
                        onEnqueue()
                    },
                )
                menuActions.onToggleFavorite?.let { toggleFav ->
                    DropdownMenuItem(
                        text = { Text(if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos") },
                        onClick = {
                            menuExpanded = false
                            toggleFav(track)
                        },
                    )
                }
                menuActions.onAddToPlaylist?.let { addToPlaylist ->
                    DropdownMenuItem(
                        text = { Text("Guardar en playlist") },
                        onClick = {
                            menuExpanded = false
                            addToPlaylist(track)
                        },
                    )
                }
                DownloadAction(track, asMenu = true) { menuExpanded = false }
                if (onGoToAlbum != null && track.albumId.isNotBlank() && !track.albumId.startsWith("yt_alb_")) {
                    DropdownMenuItem(
                        text = { Text("Ir al álbum") },
                        onClick = {
                            menuExpanded = false
                            onGoToAlbum()
                        },
                    )
                }
                if (onGoToArtist != null && track.artistId.isNotBlank() && !track.artistId.startsWith("yt_art_")) {
                    DropdownMenuItem(
                        text = { Text("Ir al artista") },
                        onClick = {
                            menuExpanded = false
                            onGoToArtist()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun MediaSquareCard(
    title: String,
    subtitle: String,
    palette: CoverPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    thumbnailUrl: String? = null,
    cardWidth: Dp = 148.dp,
) {
    Column(
        modifier = modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        ArtworkCover(
            palette = palette,
            title = title,
            thumbnailUrl = thumbnailUrl,
            size = cardWidth,
            shape = RoundedCornerShape(16.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ArtistCircleCard(
    artist: ArtistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(108.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        ArtworkCover(
            palette = artist.palette,
            title = artist.name,
            thumbnailUrl = artist.thumbnailUrl,
            size = 92.dp,
            shape = CircleShape,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "Artista",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
