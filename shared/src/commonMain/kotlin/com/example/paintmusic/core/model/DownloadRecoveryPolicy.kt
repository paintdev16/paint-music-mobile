package com.example.paintmusic.core.model

/** Motivo persistido de pausa para diferenciar pausas manuales de pausas recuperables. */
enum class DownloadPauseReason {
    MANUAL,
    NETWORK,
    SYSTEM,
}

/** Resultado de planificar la recuperación diferida en segundo plano. */
data class RecoverySchedulePlan(
    val shouldSchedule: Boolean,
    val requiresUnmeteredWifi: Boolean,
    val eligibleMediaIds: List<String>,
)

/**
 * Política pura de elegibilidad para reanudar descargas tras muerte del proceso,
 * reinicio o pérdida de red. Respeta pausas manuales, cancelaciones y modo sin conexión.
 */
object DownloadRecoveryPolicy {
    fun eligibleForRecovery(
        items: Collection<DownloadItemUi>,
        manualPausedIds: Set<String>,
        offlineModeEnabled: Boolean,
    ): List<DownloadItemUi> {
        if (offlineModeEnabled) return emptyList()
        return items.filter { item ->
            if (item.mediaId in manualPausedIds) return@filter false
            when (item.status) {
                DownloadStatusUi.QUEUED,
                DownloadStatusUi.RESOLVING,
                DownloadStatusUi.DOWNLOADING,
                DownloadStatusUi.RETRYING,
                DownloadStatusUi.PAUSED,
                -> true
                DownloadStatusUi.VERIFYING,
                DownloadStatusUi.COMPLETED,
                DownloadStatusUi.FAILED,
                DownloadStatusUi.CANCELLED,
                -> false
            }
        }
    }

    fun buildSchedulePlan(
        items: Collection<DownloadItemUi>,
        manualPausedIds: Set<String>,
        offlineModeEnabled: Boolean,
        wifiOnly: Boolean,
    ): RecoverySchedulePlan {
        val eligible = eligibleForRecovery(items, manualPausedIds, offlineModeEnabled)
        return RecoverySchedulePlan(
            shouldSchedule = eligible.isNotEmpty(),
            requiresUnmeteredWifi = wifiOnly,
            eligibleMediaIds = eligible.map { it.mediaId },
        )
    }
}
