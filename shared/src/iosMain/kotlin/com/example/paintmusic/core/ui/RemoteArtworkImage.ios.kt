package com.example.paintmusic.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

@Composable
actual fun RemoteArtworkImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    softFocus: Boolean,
    fitContent: Boolean,
    targetSizePx: Int,
    onFailed: (() -> Unit)?,
    onArtworkColor: ((androidx.compose.ui.graphics.Color) -> Unit)?,
    onArtworkAspectRatio: ((Float) -> Unit)?,
) {
    // Pendiente de conectar cargador remoto en iOS; activa el fallback procedural.
    LaunchedEffect(url, onFailed) {
        onFailed?.invoke()
    }
}
