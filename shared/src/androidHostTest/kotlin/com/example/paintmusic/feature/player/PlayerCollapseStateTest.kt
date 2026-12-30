package com.example.paintmusic.feature.player

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerCollapseStateTest {
    @Test
    fun confirmedExitKeepsTheLastFrameEvenWhenTheDetectorIsRemoved() = runBlocking {
        val state = PlayerCollapseState(this)
        state.dragBy(160f)
        val lastFrame = state.offsetPx
        var collapses = 0
        state.endDrag(160f) { collapses++ }
        assertTrue(lastFrame > 0f)
        assertEquals(lastFrame, state.offsetPx)
        state.cancelDrag()
        state.dragBy(50f)
        state.endDrag(160f) { collapses++ }
        assertEquals(1, collapses)
        assertEquals(lastFrame, state.offsetPx)
    }

    @Test
    fun shortDragReturnsThroughIntermediateFrames() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerCollapseState(this)
            state.dragBy(79f)
            val released = state.offsetPx
            state.endDrag(80f) { error("Gesto demasiado corto") }
            assertEquals(released, state.offsetPx)
            clock.frame(0)
            clock.frame(80)
            assertTrue(state.offsetPx > 0f && state.offsetPx < released)
            clock.frame(500)
            assertEquals(0f, state.offsetPx)
        }
    }

    @Test
    fun cancelledLongDragCanBeResumedWithoutAnOldAnimationMovingIt() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerCollapseState(this)
            state.dragBy(200f)
            val released = state.offsetPx
            state.cancelDrag()
            assertEquals(released, state.offsetPx)
            clock.frame(0)
            clock.frame(80)
            val midReturn = state.offsetPx
            assertTrue(midReturn > 0f && midReturn < released)
            state.dragBy(10f)
            val resumed = state.offsetPx
            assertTrue(resumed > midReturn)
            clock.frame(500)
            assertEquals(resumed, state.offsetPx)
        }
    }

    @Test
    fun longDragsKeepTrackingAndUpwardMotionStopsAtTheOrigin() = runBlocking {
        val state = PlayerCollapseState(this)
        state.dragBy(500f)
        val before = state.offsetPx
        state.dragBy(120f)
        assertTrue(state.offsetPx > before)
        state.dragBy(-700f)
        assertEquals(0f, state.offsetPx)
    }

    @Test
    fun reopeningDuringExitSettlesAtZeroAndEnablesTheNextGesture() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val state = PlayerCollapseState(this)
            state.dragBy(180f)
            state.endDrag(160f) {}
            state.onReopen()
            assertEquals(180f, state.offsetPx)
            clock.frame(0)
            clock.frame(500)
            assertEquals(0f, state.offsetPx)
            state.dragBy(40f)
            assertEquals(40f, state.offsetPx)
        }
    }

    private suspend fun BroadcastFrameClock.frame(millis: Long) {
        yield()
        sendFrame(millis * 1_000_000L)
        yield()
    }
}
