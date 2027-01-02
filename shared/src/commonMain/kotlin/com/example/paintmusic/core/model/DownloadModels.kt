package com.example.paintmusic.core.model

import androidx.compose.runtime.Immutable

/** Estado del ciclo de vida de una descarga gestionada por `paint-core::DownloadManager`. */
enum class DownloadStatusUi(val label: String) {
    QUEUED("En cola"),
    RESOLVING("Preparando"),
    DOWNLOADING("Descargando"),
    PAUSED("En pausa"),
    RETRYING("Reintentando"),
    VERIFYING("Verificando"),
    COMPLETED("Descargada"),
    FAILED("Error"),
    CANCELLED("Cancelada");

    val isActive: Boolean
        get() = this == QUEUED || this == RESOLVING || this == DOWNLOADING ||
            this == RETRYING || this == VERIFYING

    val isPendingOrFailed: Boolean
        get() = isActive || this == PAUSED || this == FAILED
}

/** Calidad preferida al resolver descargas de audio en `paint-core`. */
enum class DownloadQualityUi(val label: String, val wireValue: String) {
    LOW("Baja", "low"),
    MEDIUM("Media", "medium"),
    HIGH("Alta", "high"),
    BEST("Máxima", "best"),
}

@Immutable
data class DownloadItemUi(
    val mediaId: String,
    val title: String,
    val artistName: String = "",
    val status: DownloadStatusUi = DownloadStatusUi.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    val attempts: Int = 0,
    val automatic: Boolean = false,
    val contentType: String? = null,
    val errorKind: String? = null,
    val errorMessage: String? = null,
    val track: TrackUi? = null,
) {
    val progressFraction: Float?
        get() {
            val total = totalBytes ?: return null
            if (total <= 0L) return null
            return (downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

@Immutable
data class DownloadsUiState(
    val items: Map<String, DownloadItemUi> = emptyMap(),
    val quality: DownloadQualityUi = DownloadQualityUi.HIGH,
    val wifiOnly: Boolean = false,
    val availableBytes: Long? = null,
    val waitingForWifi: Boolean = false,
    val isSupported: Boolean = false,
) {
    val queueItems: List<DownloadItemUi>
        get() = items.values
            .filter { it.status.isPendingOrFailed }
            .sortedWith(
                compareBy<DownloadItemUi> { statusPriority(it.status) }
                    .thenBy { it.title.lowercase() },
            )

    val activeCount: Int
        get() = items.values.count { it.status.isActive }

    val pausedCount: Int
        get() = items.values.count { it.status == DownloadStatusUi.PAUSED }

    val failedCount: Int
        get() = items.values.count { it.status == DownloadStatusUi.FAILED }

    val isActive: Boolean
        get() = activeCount > 0

    val aggregateProgress: Float?
        get() {
            val tracked = items.values.filter { it.status.isActive || it.status == DownloadStatusUi.PAUSED }
            if (tracked.isEmpty()) return null
            val fractions = tracked.mapNotNull { it.progressFraction }
            if (fractions.isEmpty()) return null
            return (fractions.sum() / tracked.size).coerceIn(0f, 1f)
        }

    fun itemFor(mediaId: String): DownloadItemUi? = items[mediaId]

    fun collectionProgress(mediaIds: List<String>): CollectionDownloadSummary {
        if (mediaIds.isEmpty()) return CollectionDownloadSummary()
        var completed = 0
        var active = 0
        var paused = 0
        var failed = 0
        var progressSum = 0f
        var progressCount = 0
        for (id in mediaIds) {
            val item = items[id]
            when (item?.status) {
                DownloadStatusUi.COMPLETED -> {
                    completed++
                    progressSum += 1f
                    progressCount++
                }
                DownloadStatusUi.QUEUED,
                DownloadStatusUi.RESOLVING,
                DownloadStatusUi.DOWNLOADING,
                DownloadStatusUi.RETRYING,
                DownloadStatusUi.VERIFYING,
                -> {
                    active++
                    val f = item.progressFraction
                    if (f != null) {
                        progressSum += f
                        progressCount++
                    }
                }
                DownloadStatusUi.PAUSED -> {
                    paused++
                    val f = item.progressFraction
                    if (f != null) {
                        progressSum += f
                        progressCount++
                    }
                }
                DownloadStatusUi.FAILED -> failed++
                DownloadStatusUi.CANCELLED, null -> {}
            }
        }
        return CollectionDownloadSummary(
            total = mediaIds.size,
            completed = completed,
            active = active,
            paused = paused,
            failed = failed,
            progressFraction = if (progressCount > 0) (progressSum / mediaIds.size).coerceIn(0f, 1f) else null,
        )
    }
}

@Immutable
data class CollectionDownloadSummary(
    val total: Int = 0,
    val completed: Int = 0,
    val active: Int = 0,
    val paused: Int = 0,
    val failed: Int = 0,
    val progressFraction: Float? = null,
) {
    val allCompleted: Boolean get() = total > 0 && completed >= total
    val isInProgress: Boolean get() = active > 0
}

private fun statusPriority(status: DownloadStatusUi): Int = when (status) {
    DownloadStatusUi.DOWNLOADING -> 0
    DownloadStatusUi.VERIFYING -> 1
    DownloadStatusUi.RESOLVING -> 2
    DownloadStatusUi.RETRYING -> 3
    DownloadStatusUi.QUEUED -> 4
    DownloadStatusUi.PAUSED -> 5
    DownloadStatusUi.FAILED -> 6
    DownloadStatusUi.COMPLETED -> 7
    DownloadStatusUi.CANCELLED -> 8
}

fun formatDownloadSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    return "${formatByteSize(bytesPerSec)}/s"
}

fun formatDownloadEta(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return ""
    val mins = seconds / 60L
    val secs = seconds % 60L
    return if (mins > 0L) "${mins}m ${secs.toString().padStart(2, '0')}s" else "${secs}s"
}

/**
 * Convierte errores técnicos de `paint-core::DownloadManager` en mensajes claros para el usuario,
 * evitando pedir inicio de sesión ante rechazos `HTTP 403` temporales del servidor de medios.
 */
fun formatDownloadErrorMessage(raw: String, errorKind: String? = null): String {
    val clean = raw.trim()
    val kind = errorKind?.trim()?.lowercase()
    return when {
        clean.contains("espacio", true) || clean.contains("insufficient", true) || kind == "insufficient_storage" ->
            "Espacio insuficiente en el dispositivo."
        kind == "http_status" && clean.contains("403") ->
            "YouTube rechazó temporalmente esta descarga (HTTP 403). Vuelve a intentarlo en unos segundos."
        clean.contains("HTTP 403", true) ->
            "YouTube rechazó temporalmente esta descarga (HTTP 403). Vuelve a intentarlo en unos segundos."
        clean.contains("autorización", true) || clean.contains("auth", true) || kind == "auth_required" ->
            "Inicia sesión o renueva tu cuenta para descargar esta pista."
        clean.contains("tiempo de espera", true) || clean.contains("timeout", true) || kind == "timeout" ->
            "Tiempo de espera agotado. Reintenta cuando tengas mejor conexión."
        clean.contains("formato", true) || kind == "unsupported_format" ->
            "Formato de audio no compatible."
        clean.isBlank() -> "No se pudo completar la descarga."
        else -> clean
    }
}
