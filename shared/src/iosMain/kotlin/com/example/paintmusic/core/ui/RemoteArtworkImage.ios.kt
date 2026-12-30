package com.example.paintmusic.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun RemoteArtworkImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    softFocus: Boolean,
    fitContent: Boolean,
    onArtworkColor: ((androidx.compose.ui.graphics.Color) -> Unit)?,
    onArtworkAspectRatio: ((Float) -> Unit)?,
) {
    // Pendiente de conectar cargador remoto en iOS; se muestra el fallback procedural debajo.
}
