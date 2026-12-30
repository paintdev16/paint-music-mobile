package com.example.paintmusic.core.bridge

import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.SleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Vive en el reproductor, incluso con el panel de ajustes cerrado. */
class PlaybackSleepTimer(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackUiState>,
    private val nowMillis: () -> Long,
    private val onExpire: () -> Unit,
) {
    private var job: Job? = null

    fun set(minutes: Int?) {
        job?.cancel()
        job = null
        val timer = minutes?.takeIf { it > 0 }?.let { SleepTimer(it, nowMillis) }
        publish(timer)
        if (timer == null) return
        job = scope.launch {
            // Recalcula el plazo después de una suspensión del dispositivo.
            while (true) {
                val remaining = timer.remainingMillis
                if (remaining == 0L) break
                delay(remaining.coerceAtMost(1000L))
            }
            job = null
            publish(null)
            onExpire()
        }
    }

    private fun publish(timer: SleepTimer?) {
        state.update { it.copy(audioSettings = it.audioSettings.copy(sleepTimer = timer)) }
    }
}
