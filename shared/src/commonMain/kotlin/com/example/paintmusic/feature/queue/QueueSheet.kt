package com.example.paintmusic.feature.queue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.core.model.PlaybackEntryUi
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.artistAndDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    playbackState: PlaybackUiState,
    onDismiss: () -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onPlayEntry: (Long) -> Unit,
    onMoveEntry: (entryId: Long, moveUp: Boolean) -> Unit,
    onRemoveEntry: (Long) -> Unit,
    onSelectRadioMix: (String?) -> Unit = {},
    onClearQueue: (() -> Unit)? = null,
    onSaveQueueAsPlaylist: (() -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colors = MaterialTheme.colorScheme
    var showPlayed by remember { mutableStateOf(false) }

    val hasRadio = playbackState.autoplayLoading ||
        playbackState.autoplayQueue.isNotEmpty() ||
        playbackState.radioChips.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLowest,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.28f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // Ultra-minimalist header (Apple Music / Spotify style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Cola",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                // Infinity (Autoplay) toggle icon button
                AutoplayInfinityButton(
                    enabled = playbackState.autoplayEnabled,
                    onClick = { onToggleAutoplay(!playbackState.autoplayEnabled) },
                )
            }

            // Pinned Now Playing row above the scrolling queue
            playbackState.current?.let { current ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    QueueSectionHeader(
                        title = "Sonando ahora",
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    NowPlayingRow(
                        entry = current,
                        isPlaying = playbackState.isPlaying,
                        isLoading = playbackState.isLoading,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Collapsible Played History
                if (playbackState.played.isNotEmpty()) {
                    item(key = "sec_played_toggle") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showPlayed = !showPlayed }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Ya reproducidas (${playbackState.played.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant.copy(alpha = 0.78f),
                            )
                            Icon(
                                imageVector = PaintIcons.ChevronDown,
                                contentDescription = if (showPlayed) "Ocultar historial" else "Mostrar historial",
                                tint = colors.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(if (showPlayed) 180f else 0f),
                            )
                        }
                    }

                    item(key = "played_list") {
                        AnimatedVisibility(
                            visible = showPlayed,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
                                playbackState.played.forEach { entry ->
                                    MinimalQueueRow(
                                        entry = entry,
                                        alpha = 0.56f,
                                        onPlay = { onPlayEntry(entry.entryId) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Up Next (user-curated tracks)
                if (playbackState.upNext.isNotEmpty() || !hasRadio) {
                    item(key = "sec_up_next") {
                        QueueSectionHeader(
                            title = "A continuación",
                            count = playbackState.upNext.size.takeIf { it > 0 },
                            trailingAction = if (playbackState.upNext.isNotEmpty() &&
                                (onSaveQueueAsPlaylist != null || onClearQueue != null)
                            ) {
                                {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (onSaveQueueAsPlaylist != null) {
                                            TextButton(
                                                onClick = onSaveQueueAsPlaylist,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(30.dp),
                                            ) {
                                                Text("Guardar", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        if (onClearQueue != null) {
                                            TextButton(
                                                onClick = onClearQueue,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(30.dp),
                                            ) {
                                                Text(
                                                    "Limpiar",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.error,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                        )
                    }
                }

                if (playbackState.upNext.isEmpty() && !hasRadio) {
                    item(key = "up_next_empty") {
                        QueueEndState(
                            autoplayEnabled = playbackState.autoplayEnabled,
                            onEnableAutoplay = { onToggleAutoplay(true) },
                        )
                    }
                } else {
                    itemsIndexed(
                        items = playbackState.upNext,
                        key = { _, e -> "up_${e.entryId}" },
                    ) { index, entry ->
                        MinimalQueueRow(
                            entry = entry,
                            canMoveUp = index > 0,
                            canMoveDown = index < playbackState.upNext.lastIndex,
                            onPlay = { onPlayEntry(entry.entryId) },
                            onMoveUp = { onMoveEntry(entry.entryId, true) },
                            onMoveDown = { onMoveEntry(entry.entryId, false) },
                            onRemove = { onRemoveEntry(entry.entryId) },
                        )
                    }
                }

                // Autoplay / Infinite Queue
                if (hasRadio) {
                    item(key = "radio_heading") {
                        QueueSectionHeader(
                            title = "Reproducción automática",
                            count = playbackState.autoplayQueue.size.takeIf { it > 0 },
                            leadingIcon = {
                                Icon(
                                    imageVector = PaintIcons.Infinity,
                                    contentDescription = null,
                                    tint = colors.primary.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                        )
                    }
                    if (playbackState.radioChips.isNotEmpty()) {
                        item(key = "radio_chips") {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(
                                    items = playbackState.radioChips,
                                    key = { it.mix },
                                ) { chip ->
                                    FilterChip(
                                        selected = chip.selected,
                                        onClick = {
                                            val target = if (chip.mix.startsWith("RDAT")) chip.mix else null
                                            onSelectRadioMix(target)
                                        },
                                        label = {
                                            Text(
                                                text = chip.title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = playbackState.autoplayQueue,
                        key = { _, e -> "radio_${e.entryId}" },
                    ) { _, entry ->
                        MinimalQueueRow(
                            entry = entry,
                            alpha = 0.82f,
                            onPlay = { onPlayEntry(entry.entryId) },
                            onRemove = { onRemoveEntry(entry.entryId) },
                        )
                    }
                    if (playbackState.autoplayLoading) {
                        item(key = "radio_loading") {
                            val phase = com.example.paintmusic.core.ui.rememberSkeletonPhase()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                com.example.paintmusic.core.ui.TrackRowSkeleton(
                                    phase = phase,
                                    artworkSize = 44.dp,
                                    titleFraction = 0.64f,
                                    subtitleFraction = 0.38f,
                                )
                                com.example.paintmusic.core.ui.TrackRowSkeleton(
                                    phase = phase,
                                    artworkSize = 44.dp,
                                    titleFraction = 0.52f,
                                    subtitleFraction = 0.32f,
                                )
                                com.example.paintmusic.core.ui.TrackRowSkeleton(
                                    phase = phase,
                                    artworkSize = 44.dp,
                                    titleFraction = 0.72f,
                                    subtitleFraction = 0.42f,
                                )
                            }
                        }
                    }
                }

                item(key = "queue_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun AutoplayInfinityButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (enabled) colors.primaryContainer.copy(alpha = 0.72f) else Color.Transparent,
        label = "autoplay_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.72f),
        label = "autoplay_content",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Switch
                selected = enabled
                contentDescription = if (enabled) {
                    "Reproducción automática activada"
                } else {
                    "Reproducción automática desactivada"
                }
            },
    ) {
        Icon(
            imageVector = PaintIcons.Infinity,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun QueueSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leadingIcon?.invoke()
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                letterSpacing = 0.9.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
        }
        trailingAction?.invoke()
    }
}

@Composable
private fun NowPlayingRow(
    entry: PlaybackEntryUi,
    isPlaying: Boolean,
    isLoading: Boolean,
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.68f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkCover(
                palette = entry.track.palette,
                title = entry.track.title,
                thumbnailUrl = entry.track.thumbnailUrl,
                size = 46.dp,
                shape = RoundedCornerShape(9.dp),
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.track.artistAndDuration(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
            } else {
                NowPlayingBars(
                    isPlaying = isPlaying,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun MinimalQueueRow(
    entry: PlaybackEntryUi,
    onPlay: () -> Unit,
    alpha: Float = 1f,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }
    val hasMenu = onMoveUp != null || onMoveDown != null || onRemove != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(start = 10.dp, end = if (hasMenu) 2.dp else 10.dp, top = 7.dp, bottom = 7.dp)
            .alpha(alpha),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkCover(
            palette = entry.track.palette,
            title = entry.track.title,
            thumbnailUrl = entry.track.thumbnailUrl,
            size = 42.dp,
            shape = RoundedCornerShape(8.dp),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.track.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = entry.track.artistAndDuration(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (hasMenu) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = PaintIcons.MoreVert,
                        contentDescription = "Opciones de pista",
                        tint = colors.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Reproducir ahora") },
                        leadingIcon = {
                            Icon(
                                imageVector = PaintIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onPlay()
                        },
                    )
                    if (onMoveUp != null && canMoveUp) {
                        DropdownMenuItem(
                            text = { Text("Mover arriba") },
                            leadingIcon = {
                                Icon(
                                    imageVector = PaintIcons.ArrowUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (onMoveDown != null && canMoveDown) {
                        DropdownMenuItem(
                            text = { Text("Mover abajo") },
                            leadingIcon = {
                                Icon(
                                    imageVector = PaintIcons.ChevronDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            },
                        )
                    }
                    if (onRemove != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Quitar de la cola",
                                    color = colors.error,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = PaintIcons.Trash,
                                    contentDescription = null,
                                    tint = colors.error,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRemove()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueEndState(
    autoplayEnabled: Boolean,
    onEnableAutoplay: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = if (autoplayEnabled) {
                "Cargando pistas similares…"
            } else {
                "Fin de la cola"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        if (!autoplayEnabled) {
            TextButton(onClick = onEnableAutoplay) {
                Icon(
                    imageVector = PaintIcons.Infinity,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Activar reproducción automática")
            }
        }
    }
}

@Composable
private fun NowPlayingBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    val bars = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "queue_eq")
        val h1 by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "eq_1",
        )
        val h2 by transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(360, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "eq_2",
        )
        val h3 by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "eq_3",
        )
        listOf(h1, h2, h3)
    } else {
        listOf(0.4f, 0.7f, 0.4f)
    }

    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((14.dp * fraction).coerceAtLeast(3.5.dp))
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}
