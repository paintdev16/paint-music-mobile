package com.example.paintmusic.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.util.LruCache
import com.example.paintmusic.MainActivity
import com.example.paintmusic.PaintMusicRuntime
import com.example.paintmusic.R
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.SleepTimer
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Servicio en primer plano (`mediaPlayback`) con [MediaSession] y notificación
 * [Notification.MediaStyle] nativa para controles en barra de notificaciones,
 * pantalla de bloqueo, auriculares y Bluetooth.
 */
class PaintMusicPlaybackService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var runtime: PaintMusicRuntime
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSession
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var pausedByFocusLoss = false
    private var lastSleepTimer: SleepTimer? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByFocusLoss = false
                runtime.playbackController.setDucked(false)
                if (runtime.playbackController.state.value.isPlaying) {
                    runtime.playbackController.togglePlayPause()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                runtime.playbackController.setDucked(false)
                if (runtime.playbackController.state.value.isPlaying) {
                    pausedByFocusLoss = true
                    runtime.playbackController.togglePlayPause()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val state = runtime.playbackController.state.value
                if (state.isPlaying || state.isLoading) {
                    runtime.playbackController.setDucked(true)
                }
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                runtime.playbackController.setDucked(false)
                if (pausedByFocusLoss) {
                    pausedByFocusLoss = false
                    val state = runtime.playbackController.state.value
                    if (lastSleepTimer?.remainingSeconds != 0 &&
                        state.current != null && !state.isPlaying && !state.isLoading
                    ) {
                        runtime.playbackController.togglePlayPause()
                    }
                }
            }
        }
    }

    private val artworkCache = LruCache<String, Bitmap>(8)
    private var artworkJob: Job? = null
    private var currentArtworkUrl: String? = null
    private var currentArtworkBitmap: Bitmap? = null

    private var lastMetadataKey: String? = null
    private var lastPlaybackKey: String? = null
    private var lastPublishedPositionMs: Long = -1L
    private var lastPublishedAtElapsedMs: Long = 0L
    private var lastPublishedSpeed: Float = 0f
    private var isInForeground = false
    private var startedAsForeground = false
    private var noisyReceiverRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (runtime.playbackController.state.value.isPlaying) {
                    runtime.playbackController.togglePlayPause()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        runtime = PaintMusicRuntime.get(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)
        ensureChannel()

        mediaSession = MediaSession(this, "PaintMusic").apply {
            setSessionActivity(contentIntent())
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    val state = runtime.playbackController.state.value
                    if (state.current != null && !state.isPlaying && !state.isLoading) {
                        runtime.playbackController.togglePlayPause()
                    }
                }

                override fun onPause() {
                    val state = runtime.playbackController.state.value
                    if (state.isPlaying) {
                        runtime.playbackController.togglePlayPause()
                    }
                }

                override fun onSkipToNext() {
                    runtime.playbackController.skipNext()
                }

                override fun onSkipToPrevious() {
                    runtime.playbackController.skipPrevious()
                }

                override fun onSeekTo(pos: Long) {
                    runtime.playbackController.seekToMillis(pos)
                }

                override fun onStop() {
                    runtime.playbackController.stop()
                    stopPlaybackService()
                }

                override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                    when (action) {
                        ACTION_TOGGLE_FAVORITE -> {
                            runtime.playbackController.state.value.current?.track?.id?.let { id ->
                                runtime.catalogGateway.toggleFavorite(id)
                            }
                        }

                        ACTION_CYCLE_REPEAT -> {
                            runtime.playbackController.cycleRepeatMode()
                        }
                    }
                }
            })
        }

        registerNoisyReceiver()
        observePlayback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START_FOREGROUND) {
            startedAsForeground = true
        }
        when (intent?.action) {
            ACTION_PREV -> runtime.playbackController.skipPrevious()
            ACTION_PLAY_PAUSE -> runtime.playbackController.togglePlayPause()
            ACTION_NEXT -> runtime.playbackController.skipNext()
            ACTION_TOGGLE_FAVORITE -> {
                runtime.playbackController.state.value.current?.track?.id?.let { id ->
                    runtime.catalogGateway.toggleFavorite(id)
                }
            }

            ACTION_CYCLE_REPEAT -> runtime.playbackController.cycleRepeatMode()
            ACTION_STOP -> {
                runtime.playbackController.stop()
                stopPlaybackService()
                return START_NOT_STICKY
            }
        }
        syncFromState(
            runtime.playbackController.state.value,
            runtime.catalogGateway.favoriteTrackIds.value,
        )
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!runtime.playbackController.state.value.isPlaying) {
            stopPlaybackService()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        artworkJob?.cancel()
        abandonAudioFocus()
        unregisterNoisyReceiver()
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observePlayback() {
        serviceScope.launch {
            combine(
                runtime.playbackController.state,
                runtime.catalogGateway.favoriteTrackIds,
            ) { state, favorites -> state to favorites }
                .collect { (state, favorites) ->
                    syncFromState(state, favorites)
                }
        }
    }

    private fun syncFromState(state: PlaybackUiState, favoriteIds: Set<String>) {
        // Si el plazo venció durante una interrupción, recuperar el foco no debe reanudar la música.
        if (pausedByFocusLoss && lastSleepTimer?.remainingSeconds == 0) {
            abandonAudioFocus()
        }
        lastSleepTimer = state.audioSettings.sleepTimer
        val current = state.current
        if (current == null) {
            stopPlaybackService()
            return
        }

        val track = current.track
        val isFavorite = track.id in favoriteIds
        val posMs = state.displayedPositionSec.coerceAtLeast(0) * 1000L
        val durationMs = track.durationSec.coerceAtLeast(0) * 1000L

        if (!mediaSession.isActive) {
            mediaSession.isActive = true
        }

        val metadataKey = "${track.id}|${track.title}|${track.artistName}|${track.albumTitle}|$durationMs|${track.thumbnailUrl}"
        if (metadataKey != lastMetadataKey) {
            lastMetadataKey = metadataKey
            updateArtworkIfNeeded(track)
            publishMetadata(track, durationMs, currentArtworkBitmap)
        }

        val playbackKey = "${current.entryId}|${state.isPlaying}|${state.isLoading}|${state.repeatMode}|$isFavorite|${state.audioSettings.playbackSpeed}"
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val expectedPosMs = if (lastPublishedPositionMs >= 0L) {
            lastPublishedPositionMs + ((nowElapsed - lastPublishedAtElapsedMs) * lastPublishedSpeed).toLong()
        } else {
            -1L
        }
        val jumped = expectedPosMs < 0L || abs(posMs - expectedPosMs) >= 1500L
        val shouldUpdateNotification = playbackKey != lastPlaybackKey

        if (shouldUpdateNotification || jumped) {
            lastPlaybackKey = playbackKey
            lastPublishedPositionMs = posMs
            lastPublishedAtElapsedMs = nowElapsed
            lastPublishedSpeed = if (state.isPlaying) state.audioSettings.playbackSpeed else 0f
            publishPlaybackState(state, posMs, isFavorite)
        }

        if (shouldUpdateNotification) {
            val active = state.isPlaying || state.isLoading
            if (active) {
                requestAudioFocus()
            } else if (!pausedByFocusLoss) {
                abandonAudioFocus()
            }
            val notification = buildNotification(track, active)
            updateForegroundState(notification, active = active)
        }
    }

    private fun publishMetadata(track: TrackUi, durationMs: Long, artwork: Bitmap?) {
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.id)
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artistName)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.albumTitle)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        if (artwork != null) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
            builder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork)
        }
        mediaSession.setMetadata(builder.build())
    }

    private fun publishPlaybackState(state: PlaybackUiState, posMs: Long, isFavorite: Boolean) {
        val sessionState = when {
            state.isLoading -> PlaybackState.STATE_BUFFERING
            state.isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val speed = if (state.isPlaying) state.audioSettings.playbackSpeed else 0f
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val favoriteAction = PlaybackState.CustomAction.Builder(
            ACTION_TOGGLE_FAVORITE,
            if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
            if (isFavorite) R.drawable.ic_notif_heart_filled else R.drawable.ic_notif_heart_outline,
        ).build()

        val repeatIcon = if (state.repeatMode == RepeatModeUi.TRACK) {
            R.drawable.ic_notif_repeat_one
        } else {
            R.drawable.ic_notif_repeat
        }
        val repeatAction = PlaybackState.CustomAction.Builder(
            ACTION_CYCLE_REPEAT,
            state.repeatMode.label,
            repeatIcon,
        ).build()

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(sessionState, posMs, speed)
                .addCustomAction(favoriteAction)
                .addCustomAction(repeatAction)
                .build(),
        )
    }

    private fun updateArtworkIfNeeded(track: TrackUi) {
        val url = track.thumbnailUrl?.takeIf { it.isNotBlank() }
        if (url == currentArtworkUrl && currentArtworkBitmap != null) return

        artworkJob?.cancel()
        currentArtworkUrl = url

        if (url == null) {
            currentArtworkBitmap = null
            return
        }

        val cached = artworkCache.get(url)
        if (cached != null) {
            currentArtworkBitmap = cached
            return
        }

        currentArtworkBitmap = null
        artworkJob = serviceScope.launch {
            val bitmap = fetchArtwork(url)
            if (currentArtworkUrl != url) return@launch
            if (bitmap != null) {
                artworkCache.put(url, bitmap)
                currentArtworkBitmap = bitmap
                val state = runtime.playbackController.state.value
                val currentTrack = state.current?.track ?: return@launch
                if (currentTrack.thumbnailUrl == url) {
                    val durationMs = currentTrack.durationSec.coerceAtLeast(0) * 1000L
                    publishMetadata(currentTrack, durationMs, bitmap)
                    val notification = buildNotification(currentTrack, state.isPlaying || state.isLoading)
                    notificationManager.notify(NOTIFICATION_ID, notification)
                }
            }
        }
    }

    private suspend fun fetchArtwork(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext null
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                instanceFollowRedirects = true
            }
            try {
                if (connection.responseCode !in 200..299) return@withContext null
                val bytes = connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_ARTWORK_BYTES) return@withContext null
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
                decodeSampledBitmap(bytes, ARTWORK_MAX_PX)
            } finally {
                connection.disconnect()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo cargar portada de notificación", error)
            null
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= maxPx) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun buildNotification(track: TrackUi, active: Boolean): Notification {
        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_prev),
            "Anterior",
            serviceIntent(ACTION_PREV, 1),
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (active) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            ),
            if (active) "Pausar" else "Reproducir",
            serviceIntent(ACTION_PLAY_PAUSE, 2),
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_next),
            "Siguiente",
            serviceIntent(ACTION_NEXT, 3),
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.drawable.ic_notif_music)
            .setContentTitle(track.title)
            .setContentText(track.artistName)
            .setSubText(track.albumTitle.takeIf { it.isNotBlank() && it != "Sencillo" })
            .setContentIntent(contentIntent())
            .setDeleteIntent(serviceIntent(ACTION_STOP, 4))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(active)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )

        currentArtworkBitmap?.let(builder::setLargeIcon)
        return builder.build()
    }

    private fun updateForegroundState(notification: Notification, active: Boolean) {
        if (active) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isInForeground = true
                startedAsForeground = false
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo pasar a primer plano", error)
                notificationManager.notify(NOTIFICATION_ID, notification)
            }
        } else {
            if (isInForeground) {
                stopForeground(STOP_FOREGROUND_DETACH)
                isInForeground = false
            }
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun stopPlaybackService() {
        artworkJob?.cancel()
        abandonAudioFocus()
        lastMetadataKey = null
        lastPlaybackKey = null
        lastPublishedPositionMs = -1L
        lastPublishedAtElapsedMs = 0L
        lastPublishedSpeed = 0f
        mediaSession.isActive = false
        if (startedAsForeground && !isInForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val placeholder = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_music)
                .setContentTitle("PaintMusic")
                .build()
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        placeholder,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, placeholder)
                }
                isInForeground = true
            }
        }
        startedAsForeground = false
        if (isInForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isInForeground = false
        } else {
            notificationManager.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reproducción",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Controles de reproducción de música"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PaintMusicPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(becomingNoisyReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(becomingNoisyReceiver, filter)
        }
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                // Desactiva el auto-ducking del sistema para recibir siempre AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                // y atenuar manualmente el stream nativo (cpal/AAudio), sin pausar la música.
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        pausedByFocusLoss = false
        runtime.playbackController.setDucked(false)
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
        hasAudioFocus = false
    }

    companion object {
        private const val TAG = "PaintMusicService"
        private const val CHANNEL_ID = "paint_music_playback"
        private const val NOTIFICATION_ID = 1001
        private const val ARTWORK_MAX_PX = 512
        private const val MAX_ARTWORK_BYTES = 4 * 1024 * 1024

        const val ACTION_START_FOREGROUND = "com.example.paintmusic.action.START_FOREGROUND"
        const val ACTION_PREV = "com.example.paintmusic.action.PREV"
        const val ACTION_PLAY_PAUSE = "com.example.paintmusic.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.paintmusic.action.NEXT"
        const val ACTION_STOP = "com.example.paintmusic.action.STOP"
        const val ACTION_TOGGLE_FAVORITE = "com.example.paintmusic.action.TOGGLE_FAVORITE"
        const val ACTION_CYCLE_REPEAT = "com.example.paintmusic.action.CYCLE_REPEAT"

        fun ensureRunning(context: Context) {
            val intent = Intent(context, PaintMusicPlaybackService::class.java).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    action = ACTION_START_FOREGROUND
                }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo iniciar el servicio de reproducción", error)
            }
        }
    }
}
