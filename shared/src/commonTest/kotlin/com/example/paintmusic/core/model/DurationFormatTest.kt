package com.example.paintmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DurationFormatTest {
    @Test
    fun formatsElapsedTimeAndTotalsAcrossHourBoundary() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:05", formatDuration(5))
        assertEquals("3:45", formatDuration(225))
        assertEquals("59:59", formatDuration(3599))
        assertEquals("1:00:00", formatDuration(3600))
        assertEquals("1:02:30", formatDuration(3750))
        assertEquals("24:00:01", formatDuration(86401))
    }

    @Test
    fun onlySeparatesNonEmptyLabelsAndKnownDurations() {
        assertEquals("Artista", durationSubtitle("Artista", 0))
        assertEquals("Artista", durationSubtitle("Artista", -1))
        assertEquals("Episodio", durationSubtitle("Episodio", null))
        assertEquals("3:45", durationSubtitle("", 225))
        assertEquals("Artista · 3:45", durationSubtitle("Artista", 225))
        assertEquals("Episodio · 1:02:30", durationSubtitle("Episodio", 3750))
    }
}
