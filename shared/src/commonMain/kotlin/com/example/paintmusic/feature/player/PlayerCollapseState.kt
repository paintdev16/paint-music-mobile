package com.example.paintmusic.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class PlayerCollapseState(private val scope: CoroutineScope) {
    var offsetPx by mutableFloatStateOf(0f)
        private set
    private var closing = false
    private var returnJob: Job? = null

    fun dragBy(delta: Float) {
        if (closing) return
        returnJob?.cancel()
        returnJob = null
        offsetPx = (offsetPx + delta).coerceAtLeast(0f)
    }

    fun endDrag(thresholdPx: Float, onCollapse: () -> Unit) {
        if (closing) return
        if (offsetPx < thresholdPx) {
            cancelDrag()
            return
        }
        // AnimatedVisibility suma su desplazamiento al último cuadro del gesto.
        closing = true
        onCollapse()
    }

    fun cancelDrag() {
        if (closing || offsetPx == 0f || returnJob?.isActive == true) return
        returnJob = scope.launch {
            Animatable(offsetPx).animateTo(0f, tween(200)) {
                offsetPx = value
            }
        }
    }

    fun onReopen() {
        // Si se revierte la salida antes de terminar, Compose conserva esta instancia.
        if (!closing) return
        closing = false
        cancelDrag()
    }
}
