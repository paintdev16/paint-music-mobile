package com.example.paintmusic.feature.player

import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.bridge.FakePlaybackController
import com.example.paintmusic.core.bridge.PlaybackSleepTimer
import com.example.paintmusic.core.model.PlaybackUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class SleepTimerTest {
    @Test
    fun wheelsStartAtZeroAndWrapInBothDirections() {
        for (unit in TimerUnit.entries) {
            val start = unit.startIndex
            assertEquals(0, unit.valueAt(start))
            assertEquals(1, unit.valueAt(start + 1))
            assertEquals(unit.count - 1, unit.valueAt(start - 1))
            assertEquals(0, unit.valueAt(start + unit.count))
            assertEquals(0, unit.valueAt(start - unit.count))
        }
    }

    @Test
    fun acceptsHoursOrMinutesAndRejectsZeroOrInvalidDurations() {
        assertEquals(1, manualTimerMinutes(0, 1))
        assertEquals(120, manualTimerMinutes(2, 0))
        assertEquals(95, manualTimerMinutes(1, 35))
        assertEquals(5999, manualTimerMinutes(99, 59))
        assertNull(manualTimerMinutes(0, 0))
        assertNull(manualTimerMinutes(1, 60))
        assertNull(manualTimerMinutes(100, 5))
        assertNull(manualTimerMinutes(-1, 12))
        assertNull(manualTimerMinutes(1, -1))
    }

    @Test
    fun countdownUsesElapsedTimeAndExpiresWhileLoading() = runBlocking {
        var now = 42L
        val state = MutableStateFlow(PlaybackUiState(isLoading = true))
        var pauses = 0
        val timer = PlaybackSleepTimer(this, state, { now }) { pauses++ }
        timer.set(1)
        val active = state.value.audioSettings.sleepTimer!!
        assertEquals(60, active.remainingSeconds)
        now += 59_999L
        assertEquals(1, active.remainingSeconds)
        assertEquals(0, pauses)
        now += 1L
        yield()
        assertEquals(0, active.remainingSeconds)
        assertNull(state.value.audioSettings.sleepTimer)
        assertEquals(1, pauses)
    }

    @Test
    fun replacingThenCancellingPreventsOldDeadlineFromPausing() = runBlocking {
        var now = 0L
        val state = MutableStateFlow(PlaybackUiState(isPlaying = true))
        val timer = PlaybackSleepTimer(this, state, { now }) { error("Temporizador cancelado") }
        timer.set(15)
        yield()
        now += 60_000L
        timer.set(30)
        now += 14 * 60_000L
        yield()
        assertEquals(16 * 60, state.value.audioSettings.sleepTimer?.remainingSeconds)
        timer.set(null)
        now += 30 * 60_000L
        yield()
        assertNull(state.value.audioSettings.sleepTimer)
        assertTrue(state.value.isPlaying)
    }

    @Test
    fun waitsForFinalFractionOfASecondAndExpiresOnce() = runBlocking {
        val state = MutableStateFlow(PlaybackUiState(isPlaying = true))
        val expired = CompletableDeferred<Unit>()
        val start = TimeSource.Monotonic.markNow()
        var offset = 0L
        val timer = PlaybackSleepTimer(this, state, { offset + start.elapsedNow().inWholeMilliseconds }) {
            assertTrue(expired.complete(Unit))
        }
        timer.set(1)
        offset = 59_950L
        withTimeout(3_000L) { expired.await() }
        assertTrue(start.elapsedNow().inWholeMilliseconds >= 50L)
        assertNull(state.value.audioSettings.sleepTimer)
    }

    @Test
    fun stoppingPlaybackCancelsTimerForNextTrack() = runBlocking {
        var now = 0L
        val catalog = FakeCatalogGateway()
        val player = FakePlaybackController(catalog, this) { now }
        player.setSleepTimer(1)
        player.stop()
        player.playTrack(catalog.allTracks().last())
        now += 60_000L
        yield()
        assertNull(player.state.value.audioSettings.sleepTimer)
        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun expiryPausesCurrentTrackAndNeverResumesPausedMusic() = runBlocking {
        var now = 0L
        val player = FakePlaybackController(FakeCatalogGateway(), this) { now }
        player.togglePlayPause()
        player.setSleepTimer(75)
        player.skipNext()
        val current = player.state.value.current
        assertTrue(player.state.value.isPlaying)
        now += 75 * 60_000L
        yield()
        assertEquals(current, player.state.value.current)
        assertFalse(player.state.value.isPlaying)
        player.setSleepTimer(1)
        now += 60_000L
        yield()
        assertFalse(player.state.value.isPlaying)
        assertNull(player.state.value.audioSettings.sleepTimer)
    }
}
