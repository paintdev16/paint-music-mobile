package com.example.paintmusic.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.SleepTimer
import com.example.paintmusic.core.model.formatDuration
import kotlinx.coroutines.delay

private val SleepTimerOptions = listOf(null, 15, 30, 45, 60)

@Composable
internal fun SleepTimerSheet(timer: SleepTimer?, onSet: (Int?) -> Unit, onDismiss: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    PlayerAudioSheet(title = "Temporizador", onDismiss = onDismiss) {
        AudioOptions(
            options = SleepTimerOptions,
            selected = timer?.minutes,
            label = { minutes -> minutes?.let { "$it min" } ?: "Nunca" },
            onSelect = onSet,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (timer != null) {
                Text(
                    text = "Pausa en ${remainingTime(timer)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
            TextButton(onClick = { editing = true }) {
                Text(if (timer == null) "Personalizar" else "Editar tiempo")
            }
        }
    }
    if (editing) {
        SleepTimerDialog(
            restarting = timer != null,
            onDismiss = { editing = false },
            onConfirm = { minutes ->
                editing = false
                onSet(minutes)
            },
        )
    }
}

@Composable
internal fun remainingTime(timer: SleepTimer): String {
    var seconds by remember(timer) { mutableIntStateOf(timer.remainingSeconds) }
    LaunchedEffect(timer) {
        while (seconds > 0) {
            delay(1000L)
            seconds = timer.remainingSeconds
        }
    }
    return formatDuration(seconds)
}
