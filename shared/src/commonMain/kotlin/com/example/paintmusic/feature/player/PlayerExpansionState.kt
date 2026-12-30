package com.example.paintmusic.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class PlayerExpansionState(private val scope: CoroutineScope) {
    var travelPx by mutableFloatStateOf(0f)
    // null deja la transición a AnimatedVisibility. Cero es el final de un retorno manual.
    private var dragOffset by mutableStateOf<Float?>(null)
    private var animation: Job? = null
    private var opening = false

    val showPreview by derivedStateOf { miniOffsetPx < 0f }
    val manualTransition by derivedStateOf { dragOffset != null }
    val miniOffsetPx: Float get() = dragOffset ?: 0f
    val panelOffsetPx: Float get() = dragOffset?.let { (travelPx + it).coerceAtLeast(0f) } ?: 0f
    val panelAlpha: Float
        get() {
            val offset = dragOffset ?: return 1f
            val fadeDistance = (travelPx * 0.25f).coerceAtLeast(1f)
            return (-offset / fadeDistance).coerceIn(0f, 1f)
        }

    fun dragBy(delta: Float) {
        if (opening || travelPx <= 0f) return
        animation?.cancel()
        animation = null
        dragOffset = (miniOffsetPx + delta).coerceIn(-travelPx, 0f)
    }

    fun endDrag(thresholdPx: Float, onOpen: () -> Unit) {
        if (miniOffsetPx <= -thresholdPx) open(onOpen) else cancelDrag()
    }

    fun open(onOpen: () -> Unit) {
        if (opening) return
        if (!showPreview) {
            reset()
            onOpen()
            return
        }
        opening = true
        animateTo(-travelPx, 280) {
            // El panel ya cubre la pantalla cuando la barra recupera su posición.
            dragOffset = null
            opening = false
            onOpen()
        }
    }

    fun cancelDrag() {
        if (opening || !showPreview || animation?.isActive == true) return
        animateTo(0f, 200)
    }

    fun reset() {
        animation?.cancel()
        animation = null
        opening = false
        dragOffset = null
    }

    private fun animateTo(target: Float, duration: Int, finished: () -> Unit = {}) {
        animation?.cancel()
        animation = scope.launch {
            Animatable(miniOffsetPx).animateTo(target, tween(duration)) {
                dragOffset = value
            }
            finished()
        }
    }
}
