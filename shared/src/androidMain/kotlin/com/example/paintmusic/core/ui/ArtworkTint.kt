package com.example.paintmusic.core.ui

import androidx.compose.ui.graphics.Color

internal fun artworkTint(samples: IntArray): Color? {
    val colors = samples.filter { pixel ->
        val red = pixel ushr 16 and 255
        val green = pixel ushr 8 and 255
        val blue = pixel and 255
        pixel ushr 24 >= 192 && maxOf(red, green, blue) - minOf(red, green, blue) >= 32
    }
    // Group similar shades so small JPEG variations count towards the same color.
    val dominant = colors.groupBy { it and 0x00E0E0E0 }.values.maxByOrNull { it.size }
        ?: return null
    fun channel(shift: Int) = dominant.sumOf { it ushr shift and 255 } / dominant.size
    return Color(channel(16), channel(8), channel(0))
}
