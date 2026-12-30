package com.example.paintmusic.core.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.AppSettingsController
import com.example.paintmusic.core.model.TrackUi

internal val LocalDownloads = compositionLocalOf<AppSettingsController?> { null }
private val downloadableId = Regex("[a-zA-Z0-9_-]{11}")

@Composable
internal fun DownloadAction(track: TrackUi, asMenu: Boolean = false, closeMenu: () -> Unit = {}) {
    val settings = LocalDownloads.current ?: return
    val state by settings.state.collectAsState()
    val offline = state.offline
    if (!offline.isSupported || !downloadableId.matches(track.id)) return
    val saved = offline.offlineTracks.any { it.id == track.id }
    val pending = offline.pendingDownloadId == track.id
    val enabled = !offline.isBusy && !offline.offlineModeEnabled
    val label = when {
        pending -> "Procesando…"
        saved -> "Eliminar descarga"
        else -> "Descargar"
    }
    var confirm by remember(track.id, saved) { mutableStateOf(false) }
    val icon: @Composable () -> Unit = {
        if (pending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(if (saved) PaintIcons.Trash else PaintIcons.Download, contentDescription = label)
    }
    if (asMenu) {
        DropdownMenuItem(text = { Text(label) }, leadingIcon = icon, enabled = enabled, onClick = { confirm = true })
    } else {
        IconButton(
            enabled = enabled,
            onClick = {
                if (saved) confirm = true else settings.download(track)
            },
        ) { icon() }
    }
    if (confirm) {
        val dismiss = { confirm = false; closeMenu() }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(track.title) },
            text = { Text(if (saved) "Se eliminará la copia de este dispositivo."
                else "Descarga solo audio que tengas autorización para guardar.") },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    dismiss()
                    if (saved) settings.removeDownload(track) else settings.download(track)
                }) { Text(label) }
            },
        )
    }
}
