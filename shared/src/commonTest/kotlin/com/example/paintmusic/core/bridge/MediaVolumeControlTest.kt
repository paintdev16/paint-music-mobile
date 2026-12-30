package com.example.paintmusic.core.bridge

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaVolumeControlTest {
    @Test
    fun readsHardwareChangesWithoutOpeningThePanel() {
        var index = 11
        val control = MediaVolumeControl(0, 15, { index }) { error("Unexpected volume panel") }

        assertEquals(11 / 15f, control.read())
        index = 0
        assertEquals(0f, control.read())
        index = 15
        assertEquals(1f, control.read())
    }

    @Test
    fun eachTapRequestsTheSystemPanelWithoutChangingTheLevel() {
        var requests = 0
        val control = MediaVolumeControl(0, 15, { 9 }) { requests++ }

        control.showPanel()
        assertEquals(1, requests)
        control.showPanel()
        assertEquals(2, requests)
        assertEquals(0.6f, control.read())
    }

    @Test
    fun normalizesTheSystemRangeWithNonzeroMinimum() {
        var index = 11
        val control = MediaVolumeControl(3, 13, { index }) {}

        assertEquals(0.8f, control.read())
        index = 3
        assertEquals(0f, control.read())
        index = 13
        assertEquals(1f, control.read())
    }
}
