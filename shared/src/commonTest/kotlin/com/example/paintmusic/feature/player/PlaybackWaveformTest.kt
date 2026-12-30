package com.example.paintmusic.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackWaveformTest {
    @Test
    fun newestWindowIsOnTheRight() {
        val waveform = 0x00_40_80_c0_ffL
        assertEquals(
            listOf(0f, 64 / 255f, 128 / 255f, 192 / 255f, 1f),
            List(5) { waveformLevel(waveform, it) },
        )
    }

    @Test
    fun silenceProducesNoMotion() {
        repeat(5) { assertEquals(0f, waveformLevel(0L, it)) }
    }
}
