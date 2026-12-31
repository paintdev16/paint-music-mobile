package com.example.paintmusic.core.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.paintmusic.core.model.DownloadStatusUi
import com.example.paintmusic.core.model.TrackUi

internal val LocalDownloads = compositionLocalOf<AppSettingsController?> { null }
private val downloadableId = Regex("[a-zA-Z0-9_-]{11}")

@Composable
internal fun DownloadAction(track: TrackUi, asMenu: Boolean = false, closeMenu: () -> Unit = {}) {
    val settings = LocalDownloads.current ?: return
    val state by settings.state.collectAsState()
    val downloads by settings.downloads.collectAsState()
    val offline = state.offline
    if (!offline.isSupported || !downloadableId.matches(track.id)) return

    val item = downloads.itemFor(track.id)
    val status = item?.status
    val saved = offline.offlineTracks.any { it.id == track.id } || status == DownloadStatusUi.COMPLETED
    val isActive = status?.isActive == true
    val isPaused = status == DownloadStatusUi.PAUSED
    val isFailed = status == DownloadStatusUi.FAILED
    val enabled = !offline.offlineModeEnabled

    val label = when {
        isActive -> {
            val pct = item.progressFraction?.let { " ${(it * 100).toInt()}%" }.orEmpty()
            "Pausar descarga$pct"
        }
        isPaused -> "Reanudar descarga"
        isFailed -> "Reintentar descarga"
        saved -> "Eliminar descarga"
        else -> "Descargar"
    }

    var dialogMode by remember(track.id) { mutableStateOf<String?>(null) }

    val icon: @Composable () -> Unit = {
        when {
            isActive -> {
                val progress = item.progressFraction
                if (progress != null) {
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
            isPaused -> Icon(PaintIcons.Play, contentDescription = label)
            isFailed -> Icon(
                PaintIcons.Refresh,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.error,
            )
            saved -> Icon(PaintIcons.Check, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
            else -> Icon(PaintIcons.Download, contentDescription = label)
        }
    }

    val performPrimary: () -> Unit = {
        when {
            isActive -> settings.pauseDownload(track.id)
            isPaused -> settings.resumeDownload(track.id)
            isFailed -> dialogMode = "error"
            saved -> dialogMode = "remove"
            else -> settings.download(track)
        }
    }

    if (asMenu) {
        DropdownMenuItem(
            text = { Text(label) },
            leadingIcon = icon,
            enabled = enabled,
            onClick = {
                if (isActive || isPaused || isFailed || saved) {
                    performPrimary()
                    if (dialogMode == null) closeMenu()
                } else {
                    dialogMode = "confirm"
                }
            },
        )
        if (isActive || isPaused) {
            DropdownMenuItem(
                text = { Text("Cancelar descarga") },
                leadingIcon = { Icon(PaintIcons.Close, contentDescription = null) },
                enabled = enabled,
                onClick = {
                    settings.cancelDownload(track.id)
                    closeMenu()
                },
            )
        }
    } else {
        IconButton(enabled = enabled, onClick = performPrimary) { icon() }
    }

    when (dialogMode) {
        "confirm" -> {
            val dismiss = { dialogMode = null; closeMenu() }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(track.title) },
                text = { Text("Descarga solo audio que tengas autorización para guardar.") },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
                confirmButton = {
                    TextButton(enabled = enabled, onClick = {
                        dismiss()
                        settings.download(track)
                    }) { Text("Descargar") }
                },
            )
        }
        "remove" -> {
            val dismiss = { dialogMode = null; closeMenu() }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(track.title) },
                text = { Text("Se eliminará la copia descargada de este dispositivo.") },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
                confirmButton = {
                    TextButton(enabled = enabled, onClick = {
                        dismiss()
                        settings.removeDownload(track)
                    }) { Text("Eliminar") }
                },
            )
        }
        "error" -> {
            val dismiss = { dialogMode = null; closeMenu() }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Error de descarga") },
                text = { Text(item?.errorMessage ?: "No se pudo completar la descarga.") },
                dismissButton = {
                    TextButton(onClick = {
                        dismiss()
                        settings.cancelDownload(track.id)
                    }) { Text("Descartar") }
                },
                confirmButton = {
                    TextButton(enabled = enabled, onClick = {
                        dismiss()
                        settings.retryDownload(track.id)
                    }) { Text("Reintentar") }
                },
            )
        }
    }
}

@Composable
internal fun CollectionDownloadAction(
    tracks: List<TrackUi>,
    modifier: Modifier = Modifier,
) {
    val settings = LocalDownloads.current ?: return
    val state by settings.state.collectAsState()
    val downloads by settings.downloads.collectAsState()
    if (!state.offline.isSupported) return

    val eligible = remember(tracks) {
        tracks.filter { downloadableId.matches(it.id) }.distinctBy { it.id }
    }
    if (eligible.isEmpty()) return

    val summary = remember(downloads, eligible) {
        downloads.collectionProgress(eligible.map { it.id })
    }
    val enabled = !state.offline.offlineModeEnabled

    val label = when {
        summary.allCompleted -> "Descargado (${summary.total})"
        summary.isInProgress -> {
            val pct = summary.progressFraction?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
            "Descargando ${summary.completed}/${summary.total}$pct"
        }
        summary.paused > 0 -> "Reanudar descarga (${summary.completed}/${summary.total})"
        summary.failed > 0 -> "Reintentar (${summary.failed} con error)"
        summary.completed > 0 -> "Descargar restantes (${summary.total - summary.completed})"
        else -> "Descargar (${summary.total})"
    }

    OutlinedButton(
        onClick = {
            when {
                summary.allCompleted -> Unit
                summary.isInProgress -> eligible.forEach { settings.pauseDownload(it.id) }
                summary.paused > 0 -> eligible.forEach { settings.resumeDownload(it.id) }
                summary.failed > 0 -> eligible.forEach {
                    val status = downloads.itemFor(it.id)?.status
                    if (status == DownloadStatusUi.FAILED) settings.retryDownload(it.id)
                    else if (status != DownloadStatusUi.COMPLETED) settings.download(it)
                }
                else -> settings.downloadTracks(eligible)
            }
        },
        enabled = enabled && !summary.allCompleted,
        modifier = modifier.fillMaxWidth(),
    ) {
        when {
            summary.isInProgress -> CircularProgressIndicator(
                progress = { summary.progressFraction ?: 0f },
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
            summary.allCompleted -> Icon(PaintIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            summary.paused > 0 -> Icon(PaintIcons.Play, contentDescription = null, modifier = Modifier.size(16.dp))
            summary.failed > 0 -> Icon(PaintIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            else -> Icon(PaintIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
