package com.example.paintmusic.bridge

import kotlin.time.TimeSource

internal enum class RecoveryStep { WAIT, SEEK, RESUME, FAIL }

/** The replacement source stays muted until the seek to the last audible position settles. */
internal class PlaybackRecovery(val target: Long) {
    private val started = TimeSource.Monotonic.markNow()
    private var seekSent = false

    fun step(state: String, seekStatus: String): RecoveryStep {
        if (started.elapsedNow().inWholeSeconds >= 30) return RecoveryStep.FAIL
        if (state == "loading" || state == "seeking") return RecoveryStep.WAIT
        if (state != "playing" && state != "paused") return RecoveryStep.FAIL
        if (!seekSent) {
            seekSent = true
            return RecoveryStep.SEEK
        }
        return when (seekStatus) {
            "confirmed" -> RecoveryStep.RESUME
            "pending" -> RecoveryStep.WAIT
            else -> RecoveryStep.FAIL
        }
    }
}
