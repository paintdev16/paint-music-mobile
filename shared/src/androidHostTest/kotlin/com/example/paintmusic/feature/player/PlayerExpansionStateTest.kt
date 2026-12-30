package com.example.paintmusic.feature.player

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerExpansionStateTest {
    @Test
    fun miniAndPanelMoveTogetherAndFollowDirectionChanges() = runBlocking {
        val state = PlayerExpansionState(this).apply { travelPx = 800f }
        state.dragBy(-240f)
        assertEquals(-240f, state.miniOffsetPx)
        assertEquals(560f, state.panelOffsetPx)
        state.dragBy(60f)
        assertEquals(-180f, state.miniOffsetPx)
        assertEquals(620f, state.panelOffsetPx)
        state.dragBy(-900f)
        assertEquals(0f, state.panelOffsetPx)
        state.dragBy(900f)
        assertEquals(0f, state.miniOffsetPx)
        assertFalse(state.showPreview)
    }

    @Test
    fun openingContinuesFromTheReleasePointAndCommitsOnce() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerExpansionState(this).apply { travelPx = 800f }
            var opens = 0
            state.dragBy(-80f)
            state.endDrag(80f) { opens++ }
            state.cancelDrag()
            assertEquals(0, opens)
            assertEquals(720f, state.panelOffsetPx)
            assertTrue(state.manualTransition)
            assertTrue(state.panelAlpha > 0f && state.panelAlpha < 1f)
            clock.frame(0)
            clock.frame(120)
            assertTrue(state.panelOffsetPx > 0f && state.panelOffsetPx < 720f)
            assertTrue(state.showPreview)
            clock.frame(500)
            assertEquals(1, opens)
            assertEquals(0f, state.panelOffsetPx)
            assertEquals(0f, state.miniOffsetPx)
            assertFalse(state.showPreview)
            assertFalse(state.manualTransition)
            assertEquals(1f, state.panelAlpha)
        }
    }

    @Test
    fun shortDragReturnsSmoothlyWithoutOpening() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerExpansionState(this).apply { travelPx = 800f }
            state.dragBy(-39f)
            state.endDrag(40f) { error("El gesto no alcanzó el umbral") }
            assertEquals(-39f, state.miniOffsetPx)
            clock.frame(0)
            clock.frame(80)
            assertTrue(state.miniOffsetPx > -39f && state.miniOffsetPx < 0f)
            clock.frame(500)
            assertEquals(0f, state.miniOffsetPx)
            assertFalse(state.showPreview)
            assertEquals(0f, state.panelAlpha, 0.001f)
            var tapped = false
            state.open { tapped = true }
            assertTrue(tapped)
            assertFalse(state.manualTransition)
            assertEquals(0f, state.panelOffsetPx)
        }
    }

    @Test
    fun playbackEndingDuringTheAnimationCannotOpenAStalePlayer() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerExpansionState(this).apply { travelPx = 800f }
            state.dragBy(-120f)
            state.endDrag(40f) { error("La pista ya no está disponible") }
            clock.frame(0)
            state.reset()
            clock.frame(500)
            assertEquals(0f, state.miniOffsetPx)
            assertFalse(state.showPreview)
            assertFalse(state.manualTransition)
        }
    }

    @Test
    fun newDragInterruptsTheReturnAtItsCurrentPosition() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerExpansionState(this).apply { travelPx = 800f }
            state.dragBy(-200f)
            state.cancelDrag()
            clock.frame(0)
            clock.frame(80)
            val returning = state.miniOffsetPx
            assertTrue(returning > -200f && returning < 0f)
            state.dragBy(-24f)
            clock.frame(500)
            assertEquals(returning - 24f, state.miniOffsetPx, 0.001f)
        }
    }

    private suspend fun BroadcastFrameClock.frame(millis: Long) {
        yield()
        sendFrame(millis * 1_000_000L)
        yield()
    }
}
