package com.example.paintmusic.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.example.paintmusic.MainActivity
import com.example.paintmusic.PaintMusicRuntime
import com.example.paintmusic.R
import com.example.paintmusic.bridge.PaintCoreDiag
import com.example.paintmusic.core.model.DownloadItemUi
import com.example.paintmusic.core.model.DownloadStatusUi
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.formatDownloadEta
import com.example.paintmusic.core.model.formatDownloadSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano independiente de tipo `dataSync` para sostener descargas
 * iniciadas por el usuario en segundo plano y con pantalla bloqueada sin abusar de
 * `mediaPlayback`. Muestra notificaciones modernas con progreso, ETA, nombres reales
 * de las canciones y acciones directas. Se detiene automáticamente al vaciar la cola.
 */
class PaintMusicDownloadService : Service() {
    private data class TrackLabel(val title: String, val artist: String)

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var runtime: PaintMusicRuntime
    private lateinit var notificationManager: NotificationManager
    private val sessionTracks = LinkedHashMap<String, TrackLabel>()
    private var collectorJob: Job? = null
    private var isInForeground = false
    private var lastNotifyAtMs = 0L
    private var lastSignature = ""
    private var sawActiveInSession = false

    override fun onCreate() {
        super.onCreate()
        runtime = PaintMusicRuntime.get(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                PaintCoreDiag.info("service", "Acción pausar todas desde notificación")
                runtime.appSettingsController.pauseAllDownloads()
            }
            ACTION_RESUME_ALL -> {
                PaintCoreDiag.info("service", "Acción reanudar todas desde notificación")
                notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
                runtime.appSettingsController.resumeAllDownloads()
            }
            ACTION_CANCEL_ALL -> {
                PaintCoreDiag.info("service", "Acción cancelar todas desde notificación")
                runtime.appSettingsController.cancelAllDownloads()
            }
            ACTION_STOP -> {
                finishService(removeNotification = true)
                return START_NOT_STICKY
            }
        }

        val current = runtime.appSettingsController.downloads.value
        if (!isInForeground && current.isActive) {
            recordSessionTracks(current)
            promoteToForeground(buildActiveNotification(current))
        }
        observeDownloads()
        if (!current.isActive && !sawActiveInSession) {
            finishService(removeNotification = true)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ (API 35) exige detener servicios dataSync al agotar la cuota temporal.
        PaintCoreDiag.warn("service", "Tiempo límite dataSync alcanzado; pausando descargas activas")
        runtime.appSettingsController.pauseAllDownloadsBySystem()
        val pausedLabels = sessionTracks.values.toList()
        postSummaryNotification(
            title = if (pausedLabels.size == 1) "Descarga en pausa" else "Descargas en pausa",
            lines = pausedLabels.map(::formatTrackLine),
            fallbackText = "Android pausó la descarga en segundo plano. Se reanudará cuando sea posible.",
            subText = "En pausa por el sistema",
            actionLabel = "Reanudar",
            actionIntent = serviceActionIntent(ACTION_RESUME_ALL, 3),
        )
        sessionTracks.clear()
        finishService(removeNotification = true)
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeDownloads() {
        if (collectorJob?.isActive == true) return
        collectorJob = serviceScope.launch {
            runtime.appSettingsController.downloads.collect { state ->
                if (state.isActive) {
                    sawActiveInSession = true
                    recordSessionTracks(state)
                    val notification = buildActiveNotification(state)
                    if (!isInForeground) {
                        promoteToForeground(notification)
                    } else {
                        val now = SystemClock.elapsedRealtime()
                        val primaryId = currentPrimary(state)?.mediaId.orEmpty()
                        val signature = "${state.activeCount}:${state.pausedCount}:${state.failedCount}:${state.waitingForWifi}:$primaryId"
                        if (signature != lastSignature || now - lastNotifyAtMs >= PROGRESS_THROTTLE_MS) {
                            lastSignature = signature
                            lastNotifyAtMs = now
                            notifySafe(NOTIFICATION_ID, notification)
                        }
                    }
                } else if (sawActiveInSession) {
                    publishSessionSummary(state)
                    sessionTracks.clear()
                    sawActiveInSession = false
                    finishService(removeNotification = true)
                }
            }
        }
    }

    private fun recordSessionTracks(state: DownloadsUiState) {
        state.items.values
            .filter { it.status.isActive }
            .forEach { item ->
                sessionTracks[item.mediaId] = TrackLabel(
                    title = item.title.ifBlank { item.mediaId },
                    artist = item.artistName.trim(),
                )
            }
    }

    private fun publishSessionSummary(state: DownloadsUiState) {
        val completed = mutableListOf<TrackLabel>()
        val failed = mutableListOf<Pair<TrackLabel, String?>>()
        val paused = mutableListOf<TrackLabel>()

        for ((id, label) in sessionTracks) {
            val item = state.items[id] ?: continue
            when (item.status) {
                DownloadStatusUi.COMPLETED -> completed += label
                DownloadStatusUi.FAILED -> failed += label to item.errorMessage
                DownloadStatusUi.PAUSED -> paused += label
                else -> Unit
            }
        }

        when {
            state.waitingForWifi -> {
                val labels = paused.ifEmpty { sessionTracks.values.toList() }
                postSummaryNotification(
                    title = if (labels.size == 1) "Esperando Wi-Fi" else "${labels.size} descargas esperando Wi-Fi",
                    lines = labels.map(::formatTrackLine),
                    fallbackText = "Conéctate a Wi-Fi para reanudar automáticamente.",
                    subText = "Solo Wi-Fi activo",
                )
            }
            failed.isNotEmpty() -> {
                val (firstLabel, firstError) = failed.first()
                val title = if (failed.size == 1) "No se pudo descargar" else "${failed.size} descargas con error"
                val lines = failed.map { (label, error) ->
                    if (!error.isNullOrBlank()) "${label.title} — $error" else formatTrackLine(label)
                }
                postSummaryNotification(
                    title = title,
                    lines = lines,
                    fallbackText = firstError?.takeIf(String::isNotBlank)
                        ?: "${firstLabel.title} no pudo completarse.",
                    subText = "Toca para revisar",
                    actionLabel = "Reintentar",
                    actionIntent = serviceActionIntent(ACTION_RESUME_ALL, 3),
                )
            }
            paused.isNotEmpty() -> {
                postSummaryNotification(
                    title = if (paused.size == 1) "Descarga en pausa" else "${paused.size} descargas en pausa",
                    lines = paused.map(::formatTrackLine),
                    fallbackText = "Toca para reanudar cuando quieras.",
                    subText = "En pausa",
                    actionLabel = "Reanudar",
                    actionIntent = serviceActionIntent(ACTION_RESUME_ALL, 3),
                )
            }
            completed.isNotEmpty() -> {
                postSummaryNotification(
                    title = if (completed.size == 1) {
                        "Descarga completada"
                    } else {
                        "${completed.size} descargas completadas"
                    },
                    lines = completed.map(::formatTrackLine),
                    fallbackText = "Disponible en Biblioteca · Descargas",
                    subText = "Biblioteca · Descargas",
                )
            }
            // Si el usuario canceló todas las descargas, no mostramos un aviso engañoso.
            else -> notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
        }
    }

    private fun currentPrimary(state: DownloadsUiState): DownloadItemUi? =
        state.queueItems.firstOrNull { it.status == DownloadStatusUi.DOWNLOADING }
            ?: state.queueItems.firstOrNull { it.status.isActive }

    private fun promoteToForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
            lastNotifyAtMs = SystemClock.elapsedRealtime()
            notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
        } catch (error: Exception) {
            PaintCoreDiag.warn("service", "No se pudo elevar el servicio dataSync", errorKind = "foreground", error = error)
            isInForeground = false
        }
    }

    private fun finishService(removeNotification: Boolean) {
        collectorJob?.cancel()
        collectorJob = null
        if (isInForeground) {
            val flag = if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH
            stopForeground(flag)
            isInForeground = false
        }
        if (removeNotification) {
            notificationManager.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun buildActiveNotification(state: DownloadsUiState): Notification {
        val primary = currentPrimary(state)
        val activeCount = state.activeCount
        val progress = primary?.progressFraction ?: state.aggregateProgress
        val progressPct = progress?.let { (it * 100).toInt().coerceIn(0, 100) }
        val statusText = when (primary?.status) {
            DownloadStatusUi.VERIFYING -> "Verificando archivo…"
            DownloadStatusUi.RESOLVING -> "Preparando audio…"
            DownloadStatusUi.RETRYING -> "Reintentando descarga…"
            DownloadStatusUi.QUEUED -> "En cola…"
            else -> buildString {
                if (progressPct != null) append("$progressPct%")
                val speed = primary?.speedBytesPerSec?.let(::formatDownloadSpeed).orEmpty()
                if (speed.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append(speed)
                }
                val eta = primary?.etaSeconds?.let(::formatDownloadEta).orEmpty()
                if (eta.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append(eta)
                }
                if (isEmpty()) append("Descargando…")
            }
        }
        val title = primary?.title?.ifBlank { primary.mediaId } ?: "Descargando música"
        val subText = when {
            activeCount > 1 -> "$activeCount en cola"
            !primary?.artistName.isNullOrBlank() -> primary.artistName
            else -> "Descargando"
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setSubText(subText)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setProgress(100, progressPct ?: 0, progressPct == null)
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Pausar",
                    serviceActionIntent(ACTION_PAUSE_ALL, 1),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Cancelar",
                    serviceActionIntent(ACTION_CANCEL_ALL, 2),
                ).build(),
            )
        return builder.build()
    }

    private fun postSummaryNotification(
        title: String,
        lines: List<String>,
        fallbackText: String,
        subText: String,
        actionLabel: String? = null,
        actionIntent: PendingIntent? = null,
    ) {
        val compactText = when (lines.size) {
            0 -> fallbackText
            1 -> lines.first()
            else -> "${lines.first()} y ${lines.size - 1} más"
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(compactText)
            .setSubText(subText)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())

        when {
            lines.size == 1 -> builder.setStyle(Notification.BigTextStyle().bigText(lines.first()))
            lines.size > 1 -> {
                val inbox = Notification.InboxStyle().setBigContentTitle(title)
                lines.take(MAX_INBOX_LINES).forEach(inbox::addLine)
                val remaining = lines.size - MAX_INBOX_LINES
                if (remaining > 0) {
                    inbox.setSummaryText("+$remaining más")
                } else {
                    inbox.setSummaryText(subText)
                }
                builder.setStyle(inbox)
            }
        }

        if (actionLabel != null && actionIntent != null) {
            builder.addAction(Notification.Action.Builder(null, actionLabel, actionIntent).build())
        }
        notifySafe(SUMMARY_NOTIFICATION_ID, builder.build())
    }

    private fun formatTrackLine(label: TrackLabel): String =
        if (label.artist.isNotBlank()) "${label.title} · ${label.artist}" else label.title

    private fun notifySafe(id: Int, notification: Notification) {
        try {
            notificationManager.notify(id, notification)
        } catch (error: SecurityException) {
            PaintCoreDiag.warn("service", "Sin permiso POST_NOTIFICATIONS; descarga continúa en segundo plano", errorKind = "permission")
        }
    }

    private fun openAppIntent(): PendingIntent {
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

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PaintMusicDownloadService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Descargas de música",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progreso y estado de descargas para escucha sin conexión"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "paintmusic_downloads"
        private const val NOTIFICATION_ID = 4201
        private const val SUMMARY_NOTIFICATION_ID = 4202
        private const val PROGRESS_THROTTLE_MS = 500L
        private const val MAX_INBOX_LINES = 4

        private const val ACTION_START = "com.example.paintmusic.download.START"
        private const val ACTION_PAUSE_ALL = "com.example.paintmusic.download.PAUSE_ALL"
        private const val ACTION_RESUME_ALL = "com.example.paintmusic.download.RESUME_ALL"
        private const val ACTION_CANCEL_ALL = "com.example.paintmusic.download.CANCEL_ALL"
        private const val ACTION_STOP = "com.example.paintmusic.download.STOP"

        fun ensureStarted(context: Context): Boolean {
            val intent = Intent(context, PaintMusicDownloadService::class.java).apply {
                action = ACTION_START
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (error: Exception) {
                PaintCoreDiag.warn(
                    "service",
                    "No se pudo iniciar el servicio de descargas",
                    errorKind = "bg_start_blocked",
                    error = error,
                )
                false
            }
        }
    }
}
