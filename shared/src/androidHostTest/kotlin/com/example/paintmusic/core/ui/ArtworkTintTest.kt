package com.example.paintmusic.core.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtworkTintTest {
    @Test
    fun prefersRepeatedCoverColorsOverBordersAndTransparentPixels() {
        val blue = 0xff267ac8.toInt()
        val samples = intArrayOf(0, -1, -1, 0xff000000.toInt(), blue, blue, 0xffff0000.toInt())
        assertEquals(Color(blue), artworkTint(samples))
    }

    @Test
    fun neutralCoverKeepsTheTrackPalette() {
        assertNull(artworkTint(intArrayOf(0, -1, 0xff555555.toInt())))
    }
}
