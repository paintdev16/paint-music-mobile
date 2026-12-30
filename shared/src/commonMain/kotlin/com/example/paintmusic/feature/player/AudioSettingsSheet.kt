package com.example.paintmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.AudioSettingsUi
import com.example.paintmusic.core.model.EqualizerPresetUi
import com.example.paintmusic.core.ui.PaintIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SpeedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val Presets = EqualizerPresetUi.entries.filterNot { it == EqualizerPresetUi.Custom }
private const val CrossfadeSeconds = 12

enum class PlayerAudioPanel { SETTINGS, SLEEP_TIMER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerAudioSheet(
    title: String,
    onDismiss: () -> Unit,
    onStop: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    var closing by remember(sheetState) { mutableStateOf(false) }

    // Los botones deben esperar a que el panel y el fondo terminen de salir.
    fun closeAfterAnimation(onHidden: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            try {
                sheetState.hide()
                if (!sheetState.isVisible) onHidden()
            } finally {
                closing = false
            }
        }
    }

    ModalBottomSheet(
        // Material ya oculta el panel al deslizarlo o pulsar Atrás.
        onDismissRequest = { if (!closing && !sheetState.isVisible) onDismiss() },
        sheetState = sheetState,
        sheetGesturesEnabled = !closing,
        containerColor = colors.surface,
        contentColor = colors.onSurface,
        dragHandle = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(colors.outlineVariant, CircleShape),
            )
        },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { closeAfterAnimation(onDismiss) }) {
                Icon(PaintIcons.Close, contentDescription = "Cerrar ${title.lowercase()}", modifier = Modifier.size(22.dp))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 12.dp, bottom = 12.dp),
        ) {
            content()
            if (onStop != null) {
                SectionDivider()
                TextButton(onClick = { closeAfterAnimation(onStop) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.size(11.dp).background(colors.error, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text("Detener reproducción", style = MaterialTheme.typography.labelLarge, color = colors.error)
                }
            }
        }
    }
}

@Composable
fun AudioSettingsSheet(
    settings: AudioSettingsUi,
    onDismiss: () -> Unit,
    onSetEqualizerPreset: (EqualizerPresetUi) -> Unit,
    onSetCrossfade: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetPreservePitch: (Boolean) -> Unit,
    onSetNormalization: (Boolean) -> Unit,
    onStop: (() -> Unit)?,
    supportsPlaybackSpeed: Boolean = true,
    onSetPitchSemitones: (Int) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    PlayerAudioSheet(title = "Ajustes de audio", onDismiss = onDismiss, onStop = onStop) {
        if (settings.supportsNativeEffects) {
            CrossfadeLevel(settings.crossfadeMillis, onSetCrossfade)
            SectionLabel("Ecualizador", settings.equalizerPreset.label)
            Spacer(Modifier.height(6.dp))
            AudioOptions(
                options = Presets,
                selected = settings.equalizerPreset,
                label = { preset ->
                    when (preset) {
                        EqualizerPresetUi.BassBoost -> "Graves"
                        EqualizerPresetUi.TrebleBoost -> "Agudos"
                        EqualizerPresetUi.Electronic -> "Electro"
                        else -> preset.label
                    }
                },
                onSelect = onSetEqualizerPreset,
            ) { preset, color ->
                EqualizerPreview(preset, color, Modifier.size(width = 38.dp, height = 16.dp))
            }
            SectionDivider()
        }

        SectionLabel("Velocidad")
        if (!supportsPlaybackSpeed) {
            Text(
                text = "La salida actual solo admite la velocidad original.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        AudioOptions(
            options = SpeedOptions,
            selected = if (supportsPlaybackSpeed) settings.playbackSpeed else 1f,
            label = { it.toString().removeSuffix(".0") + "×" },
            enabled = supportsPlaybackSpeed,
            onSelect = onSetSpeed,
        )
        Spacer(Modifier.height(8.dp))
        ToggleSettingRow(
            title = "Conservar tono",
            subtitle = "Mantiene la afinación al cambiar la velocidad",
            checked = settings.preservePitch,
            enabled = supportsPlaybackSpeed,
            onCheckedChange = onSetPreservePitch,
        )
        if (settings.supportsNativeEffects) {
            Spacer(Modifier.height(6.dp))
            PitchSemitonesControl(
                semitones = settings.pitchSemitones,
                onChange = onSetPitchSemitones,
            )
            ToggleSettingRow(
                title = "Normalizar volumen",
                subtitle = "Equilibra las canciones a −14 LUFS",
                checked = settings.normalizationEnabled,
                onCheckedChange = onSetNormalization,
            )
        }
    }
}

@Composable
private fun PitchSemitonesControl(
    semitones: Int,
    onChange: (Int) -> Unit,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val clamped = semitones.coerceIn(-12, 12)
    val level = drag ?: ((clamped + 12) / 24f)
    val displayValue = ((level * 24f) - 12f).roundToInt().coerceIn(-12, 12)
    val label = when {
        displayValue > 0 -> "+$displayValue st"
        displayValue < 0 -> "$displayValue st"
        else -> "0 st"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Tono", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (clamped != 0 || displayValue != 0) {
                TextButton(onClick = {
                    drag = null
                    onChange(0)
                }) {
                    Text("Restablecer")
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        PlayerSlider(
            accent = MaterialTheme.colorScheme.primary,
            value = level,
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let { fraction ->
                    val next = ((fraction * 24f) - 12f).roundToInt().coerceIn(-12, 12)
                    onChange(next)
                }
                drag = null
            },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Tono en semitonos"
                stateDescription = label
            },
        )
    }
}

@Composable
private fun CrossfadeLevel(millis: Long, onCommit: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val level = drag ?: (millis / (CrossfadeSeconds * 1000f)).coerceIn(0f, 1f)
    val seconds = (level * CrossfadeSeconds).roundToInt()
    val display = if (seconds == 0) "Desactivado" else "$seconds s"

    SectionLabel("Crossfade", display, Modifier.clearAndSetSemantics {})
    PlayerSlider(
        accent = MaterialTheme.colorScheme.primary,
        value = level,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { onCommit((it * CrossfadeSeconds).roundToInt() * 1000L) }
            drag = null
        },
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Crossfade"
            stateDescription = display
        },
    )
}

@Composable
private fun SectionLabel(title: String, value: String? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val disabled = colors.onSurface.copy(alpha = 0.48f)
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) colors.onSurface else disabled,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) colors.onSurfaceVariant else disabled,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                uncheckedTrackColor = colors.surfaceContainerHighest,
                uncheckedThumbColor = colors.onSurfaceVariant,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
