package com.example.paintmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

internal enum class TimerUnit(val label: String, val count: Int) {
    HOURS("Horas", 100),
    MINUTES("Minutos", 60);

    // Empezar en un múltiplo del ciclo permite girar desde 00 en ambas direcciones.
    val startIndex = count * 1_000
    val itemCount = startIndex * 2

    fun valueAt(index: Int): Int = index % count
}

internal fun manualTimerMinutes(hours: Int, minutes: Int): Int? {
    if (hours !in 0 until TimerUnit.HOURS.count || minutes !in 0 until TimerUnit.MINUTES.count) return null
    return (hours * 60 + minutes).takeIf { it > 0 }
}

@Composable
internal fun SleepTimerDialog(restarting: Boolean, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val hours = rememberLazyListState(initialFirstVisibleItemIndex = TimerUnit.HOURS.startIndex)
    val minutes = rememberLazyListState(initialFirstVisibleItemIndex = TimerUnit.MINUTES.startIndex)
    val lineHeight = MaterialTheme.typography.headlineLarge.lineHeight
    val rowHeight = with(LocalDensity.current) {
        maxOf(48.dp, lineHeight.toDp() + 8.dp).roundToPx().toDp()
    }
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx() }
    val duration = if (hours.isScrollInProgress || minutes.isScrollInProgress) null else {
        manualTimerMinutes(
            TimerUnit.HOURS.valueAt(hours.centerIndex(rowPx)),
            TimerUnit.MINUTES.valueAt(minutes.centerIndex(rowPx)),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Pausar música en") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth()) {
                    TimerUnit.entries.forEach { unit ->
                        Text(
                            text = unit.label,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).clearAndSetSemantics {},
                        )
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.fillMaxWidth().height(rowHeight)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), RoundedCornerShape(16.dp)),
                    )
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Row(Modifier.fillMaxWidth()) {
                        TimerWheel(TimerUnit.HOURS, hours, rowHeight, Modifier.weight(1f))
                        TimerWheel(TimerUnit.MINUTES, minutes, rowHeight, Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { duration?.let(onConfirm) }, enabled = duration != null) {
                Text(if (restarting) "Reiniciar" else "Iniciar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// El relleno superior equivale a una fila, así que el primer índice sin relleno queda en el centro.
private fun LazyListState.centerIndex(rowPx: Int): Int =
    firstVisibleItemIndex + if (firstVisibleItemScrollOffset * 2 >= rowPx) 1 else 0

@Composable
private fun TimerWheel(unit: TimerUnit, state: LazyListState, rowHeight: Dp, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx() }
    val selected by remember(state, rowPx) { derivedStateOf { state.centerIndex(rowPx) } }
    val colors = MaterialTheme.colorScheme

    fun select(index: Int): Boolean {
        if (index !in 0 until unit.itemCount) return false
        scope.launch { state.animateScrollToItem(index) }
        return true
    }

    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = rowHeight),
        modifier = modifier.height(rowHeight * 3).clearAndSetSemantics {
            contentDescription = unit.label
            stateDescription = unit.valueAt(selected).toString()
            customActions = listOf(
                CustomAccessibilityAction("Aumentar") { select(selected + 1) },
                CustomAccessibilityAction("Disminuir") { select(selected - 1) },
            )
        },
    ) {
        items(count = unit.itemCount) { index ->
            Box(
                modifier = Modifier.fillMaxWidth().height(rowHeight)
                    .clickable(enabled = index != selected) { select(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = unit.valueAt(index).toString().padStart(2, '0'),
                    color = if (index == selected) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        val distance = (index - state.firstVisibleItemIndex) -
                            state.firstVisibleItemScrollOffset.toFloat() / rowPx
                        val amount = abs(distance).coerceAtMost(1f)
                        alpha = 1f - amount * 0.52f
                        scaleX = 1f - amount * 0.24f
                        scaleY = scaleX
                        rotationX = -distance * 30f
                    },
                )
            }
        }
    }
}
