package com.example.paintmusic.bridge

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object PaintCorePlaybackNative {
    val isAvailable: Boolean by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            false
        } else {
            try {
                System.loadLibrary("paint_core_playback")
                true
            } catch (error: UnsatisfiedLinkError) {
                Log.w("PaintCorePlayer", "PlaybackService no está disponible", error)
                false
            }
        }
    }

    external fun open(context: Context): Long
    external fun command(handle: Long, action: String, argument: String): Boolean
    external fun snapshot(handle: Long): String
    external fun close(handle: Long)
    external fun offlineMedia(directory: String, limit: Long, action: String, mediaId: String): String
}

internal data class NativePlaybackUpdate(
    val request: Long,
    val state: String,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val seekRequest: Long? = null,
    val seekStatus: String? = null,
    val failedPositionMillis: Long = 0,
)

internal enum class NativeStart(val action: String) {
    PLAY("play"), ADVANCE("advance"), FOLLOW("follow"), RECOVER("recover"),
}

/** Serializes JNI calls off the main thread and keeps one native output for the activity. */
internal class NativeAudioSession(
    context: Context,
    private val onUpdate: (NativePlaybackUpdate) -> Unit,
) {
    private data class Command(
        val action: String,
        val argument: String = "",
        val request: Long? = null,
        val seekRequest: Long? = null,
        val resumeMillis: Long = 0,
    )
    private data class PlaybackClock(val request: Long, val positionMillis: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = Channel<Command>(Channel.UNLIMITED)
    @Volatile private var clock: PlaybackClock? = null

    init {
        scope.launch {
            val handle = PaintCorePlaybackNative.open(context.applicationContext)
            try {
                var request: Long? = null
                var lastUpdate: NativePlaybackUpdate? = null
                var seekRequest: Long? = null
                var seekRejected = false
                var recovery: PlaybackRecovery? = null
                while (isActive) {
                    val command = if (request == null) commands.receive() else receiveOrPoll()
                    if (command != null) {
                        if (command.action == "prepare" && command.request != request) continue
                        val accepted = handle != 0L &&
                            PaintCorePlaybackNative.command(handle, command.action, command.argument)
                        when (command.action) {
                            "play", "advance", "follow", "recover" -> {
                                request = command.request.takeIf { accepted }
                                lastUpdate = null
                                seekRequest = null
                                seekRejected = false
                                recovery = if (accepted && command.action == "recover") {
                                    PlaybackRecovery(command.resumeMillis)
                                } else null
                                clock = request?.let { PlaybackClock(it, command.resumeMillis) }
                                if (!accepted && command.request != null) {
                                    if (handle != 0L) PaintCorePlaybackNative.command(handle, "stop", "")
                                    val state = if (handle == 0L) "unavailable" else "failed"
                                    publish(NativePlaybackUpdate(command.request, state, failedPositionMillis = command.resumeMillis))
                                }
                            }
                            "stop" -> {
                                recovery = null
                                request = null
                                seekRequest = null
                                seekRejected = false
                                clock = null
                            }
                            "seek" -> {
                                seekRequest = command.seekRequest
                                seekRejected = !accepted
                            }
                        }
                    }

                    val current = request ?: continue
                    val json = runCatching {
                        JSONObject(PaintCorePlaybackNative.snapshot(handle))
                    }.getOrNull()
                    if (json?.optString("state") == "transition") continue
                    var update = runCatching {
                        requireNotNull(json)
                        val positionSec = json.optInt("position_sec")
                        val state = json.getString("state")
                        val restore = recovery
                        if (restore != null) {
                            when (restore.step(state, json.optString("seek_status"))) {
                                RecoveryStep.WAIT -> return@runCatching NativePlaybackUpdate(current, "loading", (restore.target / 1000).toInt())
                                RecoveryStep.SEEK -> {
                                    check(PaintCorePlaybackNative.command(handle, "seek", restore.target.toString()))
                                    return@runCatching NativePlaybackUpdate(current, "loading", (restore.target / 1000).toInt())
                                }
                                RecoveryStep.RESUME -> {
                                    check(PaintCorePlaybackNative.command(handle, "audible", ""))
                                    recovery = null
                                }
                                RecoveryStep.FAIL -> return@runCatching NativePlaybackUpdate(current, "failed")
                            }
                        }
                        if (state == "playing" || state == "paused") {
                            clock = PlaybackClock(current, json.optLong("position_ms", positionSec * 1000L))
                        }
                        NativePlaybackUpdate(
                            current,
                            state,
                            positionSec,
                            json.optInt("duration_sec"),
                            seekRequest = seekRequest,
                            seekStatus = if (seekRejected) "failed" else {
                                json.optString("seek_status").takeIf { it.isNotEmpty() }
                            },
                        )
                    }.getOrElse {
                        NativePlaybackUpdate(current, "failed")
                    }
                    if (update.state == "failed") {
                        // The output may already be playing the staged track after a stream error.
                        update = update.copy(failedPositionMillis = positionMillis(current) ?: 0L)
                        recovery = null
                        PaintCorePlaybackNative.command(handle, "stop", "")
                    }
                    if (update != lastUpdate) {
                        lastUpdate = update
                        publish(update)
                    }
                    if (update.state in TERMINAL_STATES) request = null
                }
            } finally {
                if (handle != 0L) PaintCorePlaybackNative.close(handle)
            }
        }
    }

    fun play(videoId: String, request: Long, start: NativeStart, resumeMillis: Long) {
        commands.trySend(Command(start.action, videoId, request, resumeMillis = resumeMillis))
    }

    fun prepareNext(videoId: String?, request: Long) {
        commands.trySend(Command("prepare", videoId.orEmpty(), request))
    }

    fun stop() { commands.trySend(Command("stop")) }
    fun pause() { commands.trySend(Command("pause")) }
    fun resume() { commands.trySend(Command("resume")) }

    fun seek(positionMillis: Long, seekRequest: Long) {
        commands.trySend(Command("seek", positionMillis.toString(), seekRequest = seekRequest))
    }

    fun positionMillis(request: Long): Long? =
        clock?.takeIf { it.request == request }?.positionMillis

    fun release() {
        scope.cancel()
        commands.close()
    }

    private suspend fun publish(update: NativePlaybackUpdate) {
        withContext(Dispatchers.Main) { onUpdate(update) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun receiveOrPoll(): Command? = select {
        commands.onReceive { it }
        onTimeout(SNAPSHOT_INTERVAL_MS) { null }
    }

    private companion object {
        const val SNAPSHOT_INTERVAL_MS = 100L
        val TERMINAL_STATES = setOf("finished", "failed", "idle")
    }
}
