package com.example.paintmusic.feature.player

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.AudioSettingsUi
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.ui.PaintIcons
import kotlin.math.roundToInt

@Composable
internal fun PlaybackControls(
    playing: Boolean,
    loading: Boolean,
    canGoPrevious: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatModeUi,
    compact: Boolean,
    accent: Color,
    onToggleShuffle: () -> Unit,
    onSkipPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ModeButton(
            icon = PaintIcons.Shuffle,
            label = "Aleatorio",
            state = if (shuffle) "Activado" else "Desactivado",
            active = shuffle,
            accent = accent,
            onClick = onToggleShuffle,
        )
        IconButton(onClick = onSkipPrevious, enabled = canGoPrevious) {
            Icon(
                PaintIcons.SkipPrevious,
                contentDescription = "Anterior",
                modifier = Modifier.size(36.dp),
            )
        }
        Surface(
            onClick = onTogglePlayPause,
            shape = CircleShape,
            color = accent,
            contentColor = colors.background,
            modifier = Modifier.size(if (compact) 60.dp else 72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp).semantics {
                            contentDescription = "Cargando audio. Toca para cancelar"
                        },
                        color = colors.background,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Crossfade(playing, label = "playPause") { isPlaying ->
                        Icon(
                            imageVector = if (isPlaying) PaintIcons.Pause else PaintIcons.Play,
                            contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
        }
        IconButton(onClick = onSkipNext) {
            Icon(PaintIcons.SkipNext, contentDescription = "Siguiente", modifier = Modifier.size(36.dp))
        }
        ModeButton(
            icon = PaintIcons.Repeat,
            label = "Repetir",
            state = repeatMode.label,
            active = repeatMode != RepeatModeUi.OFF,
            showOne = repeatMode == RepeatModeUi.TRACK,
            accent = accent,
            onClick = onCycleRepeat,
        )
    }
}

@Composable
private fun ModeButton(
    icon: ImageVector,
    label: String,
    state: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    showOne: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = state }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BadgedBox(
                badge = {
                    if (showOne) {
                        Badge(
                            containerColor = accent,
                            contentColor = colors.background,
                            modifier = Modifier.clearAndSetSemantics {},
                        ) { Text("1") }
                    }
                },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) accent else colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (active && !showOne) {
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                        .size(4.dp).background(accent, CircleShape),
                )
            }
        }
    }
}

@Composable
internal fun PlayerActions(
    queueCount: Int,
    showingLyrics: Boolean,
    audioSettings: AudioSettingsUi,
    accent: Color,
    onOpenQueue: () -> Unit,
    onShowVolume: () -> Unit,
    onOpenAudioPanel: (PlayerAudioPanel) -> Unit,
    onAddToPlaylist: (() -> Unit)?,
    onToggleLyrics: (() -> Unit)?,
) {
    HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f))
    Row(Modifier.fillMaxWidth()) {
        if (audioSettings.supportsVolumeControl) {
            PlayerAction(
                label = "Volumen",
                icon = PaintIcons.Volume,
                onClick = onShowVolume,
                modifier = Modifier.weight(1f).semantics {
                    stateDescription = "${(audioSettings.volume * 100).roundToInt()} %"
                },
            )
        }
        PlayerAction(
            label = if (queueCount > 0) "Cola · $queueCount" else "Cola",
            icon = PaintIcons.Queue,
            onClick = onOpenQueue,
            modifier = Modifier.weight(1f),
        )
        if (onAddToPlaylist != null) {
            PlayerAction(
                label = "Guardar",
                icon = PaintIcons.Plus,
                onClick = onAddToPlaylist,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Guardar en playlist" },
            )
        }
        PlayerAction(
            label = "Letra",
            icon = PaintIcons.Lyrics,
            onClick = onToggleLyrics,
            highlight = if (showingLyrics) accent else null,
            modifier = Modifier.weight(1f).semantics { selected = showingLyrics },
        )
        BoxWithConstraints(Modifier.weight(1.3f)) {
            val timer = audioSettings.sleepTimer
            val remaining = if (timer != null) remainingTime(timer) else null
            val title = "Temporizador"
            val label = if (remaining != null) {
                remaining
            } else {
                val style = MaterialTheme.typography.labelMedium
                val width = rememberTextMeasurer().measure(title, style, softWrap = false).size.width
                if (width <= constraints.maxWidth) title else "Dormir"
            }
            PlayerAction(
                label = label,
                icon = PaintIcons.Timer,
                onClick = { onOpenAudioPanel(PlayerAudioPanel.SLEEP_TIMER) },
                highlight = if (timer != null) accent else null,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = title
                    stateDescription = if (remaining == null) "Desactivado" else "Pausa en $remaining"
                },
            )
        }
    }
}

@Composable
private fun PlayerAction(
    label: String,
    icon: ImageVector,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    highlight: Color? = null,
) {
    val color = if (onClick == null) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    } else {
        highlight ?: MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = color,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.width(28.dp).height(3.dp)
                    .background(highlight ?: Color.Transparent, CircleShape),
            )
            Spacer(Modifier.height(9.dp))
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp, bottom = 4.dp),
            )
        }
    }
}
