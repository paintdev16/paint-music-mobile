package com.example.paintmusic.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.DownloadItemUi
import com.example.paintmusic.core.model.DownloadStatusUi
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.formatByteSize
import com.example.paintmusic.core.model.formatDownloadEta
import com.example.paintmusic.core.model.formatDownloadSpeed
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackArtwork

@Composable
internal fun LibraryHeader(
    authState: AuthUiState,
    isSyncing: Boolean,
    onRefresh: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val isConnected = authState.status == AuthStatusUi.AUTHENTICATED
    val statusText = when {
        isConnected && isSyncing -> "Sincronizando con YouTube Music…"
        isConnected -> "Sincronizada con YouTube Music"
        else -> "Colección local"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Biblioteca",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.45f),
                        ),
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isConnected && onRefresh != null) {
            IconButton(
                onClick = onRefresh,
                enabled = !isSyncing,
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = PaintIcons.Refresh,
                        contentDescription = "Sincronizar biblioteca",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibrarySyncErrorBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.errorContainer.copy(alpha = 0.7f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onErrorContainer,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
            )
            TextButton(onClick = onRetry) {
                Text("Reintentar")
            }
        }
    }
}

@Composable
internal fun AnonymousLibraryBanner(
    authState: AuthUiState,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isAuthenticating = authState.status == AuthStatusUi.AUTHENTICATING
    val isExpired = authState.status == AuthStatusUi.EXPIRED

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isExpired) {
                        "Sesión de YouTube Music expirada"
                    } else {
                        "Sincroniza tu biblioteca"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isAuthenticating) {
                        "Completando inicio de sesión…"
                    } else {
                        "Inicia sesión para ver tus playlists, Me gusta, álbumes y artistas."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            if (isAuthenticating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                FilledTonalButton(
                    onClick = onSignIn,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(if (isExpired) "Reconectar" else "Acceder")
                }
            }
        }
    }
}

@Composable
internal fun LibraryQuickShortcuts(
    likedCount: Int,
    offlineState: OfflineStorageUiState,
    onSelectLiked: () -> Unit,
    onSelectDownloads: () -> Unit,
    onOpenLocalAudio: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val downloadsSubtitle = when {
        offlineState.offlineModeEnabled -> "Modo offline activo"
        offlineState.offlineTracks.isNotEmpty() -> {
            val count = offlineState.offlineTracks.size
            if (count == 1) "1 pista" else "$count pistas"
        }
        offlineState.cachedBytes > 0L -> formatByteSize(offlineState.cachedBytes)
        onOpenLocalAudio != null -> "Audio local y offline"
        else -> "Disponible offline"
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuickShortcutTile(
            icon = PaintIcons.HeartFilled,
            iconContainer = colors.secondaryContainer,
            iconTint = colors.onSecondaryContainer,
            title = "Me gusta",
            subtitle = if (likedCount == 1) "1 canción" else "$likedCount canciones",
            onClick = onSelectLiked,
            modifier = Modifier.weight(1f),
        )

        QuickShortcutTile(
            icon = PaintIcons.Download,
            iconContainer = if (offlineState.offlineModeEnabled) {
                colors.primaryContainer
            } else {
                colors.tertiaryContainer
            },
            iconTint = if (offlineState.offlineModeEnabled) {
                colors.onPrimaryContainer
            } else {
                colors.onTertiaryContainer
            },
            title = "Descargas",
            subtitle = downloadsSubtitle,
            onClick = onSelectDownloads,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickShortcutTile(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = iconContainer,
                contentColor = iconTint,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun RecentlyPlayedShelf(
    tracks: List<TrackUi>,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayTracks: (List<TrackUi>, Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Recientes",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                val isCurrent = track.id == currentTrackId
                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPlayTracks(tracks, index) }
                        .padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TrackArtwork(track, isCurrent, isPlaying, isLoading, side = 96.dp)
                    Text(
                        text = track.title,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isCurrent) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.primaryArtistName?.takeIf { it.isNotBlank() } ?: track.artistName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibraryFilterBar(
    selected: LibraryFilter,
    counts: Map<LibraryFilter, Int>,
    onSelect: (LibraryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val rowState = rememberLazyListState()
    val selectedIndex = remember(selected) { LibraryFilter.entries.indexOf(selected) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            rowState.animateScrollToItem(selectedIndex)
        }
    }

    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LibraryFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selected
            val count = counts[filter] ?: 0
            Surface(
                onClick = { onSelect(filter) },
                shape = RoundedCornerShape(50),
                color = if (isSelected) colors.primary else colors.surfaceContainerHigh,
                contentColor = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) {
                                colors.onPrimary.copy(alpha = 0.85f)
                            } else {
                                colors.onSurfaceVariant.copy(alpha = 0.75f)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SongsScopeRow(
    selected: SongsLibraryScope,
    likedCount: Int,
    libraryCount: Int,
    onSelect: (SongsLibraryScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SongsLibraryScope.entries, key = { it.name }) { scope ->
            val count = when (scope) {
                SongsLibraryScope.ALL -> null
                SongsLibraryScope.LIKED -> likedCount
                SongsLibraryScope.LIBRARY -> libraryCount
            }
            val label = if (count != null && count > 0) "${scope.label} ($count)" else scope.label
            FilterChip(
                selected = selected == scope,
                onClick = { onSelect(scope) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
internal fun LibrarySortRow(
    filter: LibraryFilter,
    resultCount: Int,
    selectedSort: LibrarySort,
    onSelectSort: (LibrarySort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "${filter.label} · $resultCount",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )

        Box {
            Surface(
                onClick = { menuExpanded = true },
                shape = RoundedCornerShape(50),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedSort.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurface,
                    )
                    Icon(
                        imageVector = PaintIcons.ChevronDown,
                        contentDescription = "Ordenar",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                LibrarySort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = sort.label,
                                fontWeight = if (sort == selectedSort) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (sort == selectedSort) colors.primary else colors.onSurface,
                            )
                        },
                        onClick = {
                            onSelectSort(sort)
                            menuExpanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DownloadQueueCard(
    downloads: DownloadsUiState,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queue = downloads.queueItems
    if (queue.isEmpty()) return
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (downloads.waitingForWifi) "Esperando Wi-Fi" else "Cola de descargas",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                    )
                    Text(
                        text = buildString {
                            if (downloads.activeCount > 0) append("${downloads.activeCount} activas")
                            if (downloads.pausedCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${downloads.pausedCount} en pausa")
                            }
                            if (downloads.failedCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${downloads.failedCount} con error")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (downloads.activeCount > 0) {
                    TextButton(onClick = onPauseAll) { Text("Pausar todo") }
                } else if (downloads.pausedCount > 0 || downloads.failedCount > 0) {
                    TextButton(onClick = onResumeAll) { Text("Reanudar") }
                }
            }

            queue.forEach { item ->
                DownloadQueueRow(
                    item = item,
                    onPause = { onPause(item.mediaId) },
                    onResume = { onResume(item.mediaId) },
                    onRetry = { onRetry(item.mediaId) },
                    onCancel = { onCancel(item.mediaId) },
                )
            }
        }
    }
}

@Composable
private fun DownloadQueueRow(
    item: DownloadItemUi,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val statusDetail = when (item.status) {
        DownloadStatusUi.DOWNLOADING -> buildString {
            val pct = item.progressFraction?.let { "${(it * 100).toInt()}%" }
            if (pct != null) append(pct)
            val speed = formatDownloadSpeed(item.speedBytesPerSec)
            if (speed.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(speed)
            }
            val eta = formatDownloadEta(item.etaSeconds)
            if (eta.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(eta)
            }
            if (isEmpty()) append("Descargando…")
        }
        DownloadStatusUi.FAILED -> item.errorMessage?.takeIf(String::isNotBlank) ?: "Error al descargar"
        DownloadStatusUi.PAUSED -> if (item.downloadedBytes > 0L) {
            "En pausa · ${formatByteSize(item.downloadedBytes)}"
        } else {
            "En pausa"
        }
        else -> item.status.label
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == DownloadStatusUi.FAILED) colors.error else colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when (item.status) {
                DownloadStatusUi.QUEUED,
                DownloadStatusUi.RESOLVING,
                DownloadStatusUi.DOWNLOADING,
                DownloadStatusUi.RETRYING,
                DownloadStatusUi.VERIFYING,
                -> {
                    IconButton(onClick = onPause) {
                        Icon(PaintIcons.Pause, contentDescription = "Pausar", modifier = Modifier.size(18.dp))
                    }
                }
                DownloadStatusUi.PAUSED -> {
                    IconButton(onClick = onResume) {
                        Icon(PaintIcons.Play, contentDescription = "Reanudar", modifier = Modifier.size(18.dp))
                    }
                }
                DownloadStatusUi.FAILED -> {
                    IconButton(onClick = onRetry) {
                        Icon(PaintIcons.Refresh, contentDescription = "Reintentar", modifier = Modifier.size(18.dp))
                    }
                }
                else -> Unit
            }

            IconButton(onClick = onCancel) {
                Icon(PaintIcons.Close, contentDescription = "Cancelar", modifier = Modifier.size(18.dp))
            }
        }

        if (item.status.isActive) {
            val progress = item.progressFraction
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
                )
            }
        }
    }
}

@Composable
internal fun DownloadsSummaryCard(
    trackCount: Int,
    cachedBytes: Long,
    offlineModeEnabled: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onOpenLocalAudio: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val countLabel = if (trackCount == 1) "1 canción" else "$trackCount canciones"
    val metaLabel = buildString {
        append(countLabel)
        if (cachedBytes > 0L) {
            append(" · ")
            append(formatByteSize(cachedBytes))
        }
        if (offlineModeEnabled) {
            append(" · Sin conexión")
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (offlineModeEnabled) colors.primaryContainer else colors.tertiaryContainer,
                    contentColor = if (offlineModeEnabled) colors.onPrimaryContainer else colors.onTertiaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = PaintIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descargas",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onOpenLocalAudio != null) {
                    FilledTonalIconButton(
                        onClick = onOpenLocalAudio,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Plus,
                            contentDescription = "Abrir audio local",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = onPlayAll,
                    shape = RoundedCornerShape(50),
                    color = colors.onBackground,
                    contentColor = colors.background,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Play,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Reproducir",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    onClick = onShuffleAll,
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Aleatorio",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistLibraryCard(
    playlist: PlaylistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val trackCount = playlist.trackIds.size
    val origin = if (playlist.id.startsWith("pl_local_")) "Local" else playlist.author
    val subtitle = if (trackCount > 0) {
        val countLabel = if (trackCount == 1) "1 canción" else "$trackCount canciones"
        "$origin · $countLabel"
    } else {
        origin
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = playlist.palette,
                title = playlist.title,
                thumbnailUrl = playlist.thumbnailUrl,
                size = 54.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun AlbumLibraryCard(
    album: AlbumUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val subtitle = buildString {
        append(album.artistName.ifBlank { album.subtitle })
        if (album.year.isNotBlank()) {
            append(" · ")
            append(album.year)
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = album.palette,
                title = album.title,
                thumbnailUrl = album.thumbnailUrl,
                size = 54.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ArtistLibraryCard(
    artist: ArtistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = artist.palette,
                title = artist.name,
                thumbnailUrl = artist.thumbnailUrl,
                size = 50.dp,
                shape = CircleShape,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                artist.monthlyListeners.takeIf(String::isNotBlank)?.let { summary ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibraryEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurfaceVariant,
            shape = CircleShape,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
            ) {
                Icon(
                    imageVector = PaintIcons.Plus,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}
