package com.example.paintmusic.feature.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertTrue

class PlayerAccentTest {
    @Test
    fun darkAndBrightCoversKeepHighlightedControlsReadable() {
        val covers = listOf(Color.Black, Color.White, Color.Red, Color.Yellow, Color.Blue, Color(0xFF873C2A))
        val themes = listOf(
            Color(0xFF0E0E15) to Color(0xFFE6E1EE),
            Color(0xFFF9F8FE) to Color(0xFF1B1A23),
        )

        for ((background, ink) in themes) {
            for (tint in covers) {
                val panel = lerp(background, tint, if (background.luminance() > 0.5f) 0.09f else 0.19f)
                val accent = playerAccent(tint, panel, ink).luminance() + 0.05f
                for (surface in listOf(panel, background)) {
                    val base = surface.luminance() + 0.05f
                    val ratio = maxOf(accent, base) / minOf(accent, base)
                    assertTrue(ratio >= 4.5f, "Contrast $ratio with tint $tint on $surface")
                }
            }
        }
    }
}
