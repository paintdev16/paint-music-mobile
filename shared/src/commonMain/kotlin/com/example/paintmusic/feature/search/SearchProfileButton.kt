package com.example.paintmusic.feature.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.ui.RemoteArtworkImage

@Composable
internal fun SearchProfileButton(avatarUrl: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    IconButton(
        onClick = {
            focus.clearFocus()
            keyboard?.hide()
            onClick()
        },
        modifier = Modifier.padding(end = 4.dp).size(48.dp).semantics {
            contentDescription = "Abrir perfil en Ajustes"
        },
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(colors.primaryContainer)) {
            Canvas(Modifier.fillMaxSize()) {
                val unit = size.minDimension
                drawCircle(colors.onPrimaryContainer, unit * 0.145f, Offset(center.x, unit * 0.36f))
                drawRoundRect(
                    color = colors.onPrimaryContainer,
                    topLeft = Offset(unit * 0.235f, unit * 0.56f),
                    size = Size(unit * 0.53f, unit * 0.4f),
                    cornerRadius = CornerRadius(unit * 0.2f),
                )
            }
            if (!avatarUrl.isNullOrBlank()) {
                RemoteArtworkImage(
                    url = avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
