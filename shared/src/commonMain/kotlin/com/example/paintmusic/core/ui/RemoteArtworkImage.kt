package com.example.paintmusic.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun RemoteArtworkImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    softFocus: Boolean = false,
    fitContent: Boolean = false,
    onArtworkColor: ((androidx.compose.ui.graphics.Color) -> Unit)? = null,
    onArtworkAspectRatio: ((Float) -> Unit)? = null,
)
