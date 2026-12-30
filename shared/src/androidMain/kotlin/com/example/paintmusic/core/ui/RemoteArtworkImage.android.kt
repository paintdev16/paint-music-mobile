package com.example.paintmusic.core.ui

import android.os.Build
import androidx.compose.ui.graphics.Color
import coil3.BitmapImage
import coil3.request.allowHardware
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision

@Composable
actual fun RemoteArtworkImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier,
    softFocus: Boolean,
    fitContent: Boolean,
    onArtworkColor: ((Color) -> Unit)?,
    onArtworkAspectRatio: ((Float) -> Unit)?,
) {
    BoxWithConstraints(modifier = modifier) {
        val targetPixels = maxOf(
            if (constraints.hasBoundedWidth) constraints.maxWidth else 0,
            if (constraints.hasBoundedHeight) constraints.maxHeight else 0,
        )
        val largerUrl = remember(url, targetPixels) { largerArtworkUrl(url, targetPixels) }
        var useOriginal by remember(url, largerUrl) { mutableStateOf(false) }
        val source = if (useOriginal) url else largerUrl ?: url
        val needsSoftDecode = softFocus && Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        val context = LocalPlatformContext.current
        val sampleColor = onArtworkColor != null
        val model = remember(source, needsSoftDecode, context, sampleColor) {
            if (needsSoftDecode) {
                // Older Android versions do not render Compose's blur effect.
                ImageRequest.Builder(context)
                    .data(source)
                    .allowHardware(false)
                    .size(24)
                    .precision(Precision.EXACT)
                    .build()
            } else if (sampleColor) {
                ImageRequest.Builder(context).data(source).allowHardware(false).build()
            } else {
                source
            }
        }

        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = if (fitContent) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            filterQuality = if (needsSoftDecode) FilterQuality.High else FilterQuality.Low,
            onSuccess = { result ->
                val image = result.result.image
                if (onArtworkAspectRatio != null && image.width > 0 && image.height > 0) {
                    onArtworkAspectRatio(image.width.toFloat() / image.height.toFloat())
                }
                val bitmap = (image as? BitmapImage)?.bitmap
                if (onArtworkColor != null && bitmap != null) {
                    // Sample a fixed grid, independent of the original cover resolution.
                    val samples = IntArray(100) { index ->
                        val x = (index % 10 * 2 + 1) * bitmap.width / 20
                        val y = (index / 10 * 2 + 1) * bitmap.height / 20
                        bitmap.getPixel(x, y)
                    }
                    artworkTint(samples)?.let(onArtworkColor)
                }
            },
            onError = {
                if (largerUrl != null) useOriginal = true
            },
        )
    }
}
