package com.example.paintmusic.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.example.paintmusic.PaintMusicRuntime
import com.example.paintmusic.bridge.PaintCoreDiag
import java.util.concurrent.TimeUnit

internal enum class DownloadRecoveryOutcome {
    NOTHING_TO_DO,
    STARTED,
    RETRY_DEFERRED,
}

/**
 * Trabajo diferido ligero (`WorkManager`) que reactiva únicamente las descargas elegibles
 * persistidas por `paint-core::DownloadManager` (`downloads.json` / `.part`), respetando
 * conectividad (Wi-Fi vs datos), almacenamiento no bajo y pausas manuales.
 */
class DownloadRecoveryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val runtime = PaintMusicRuntime.get(applicationContext)
        return when (runtime.appSettingsController.recoverPendingDownloads()) {
            DownloadRecoveryOutcome.NOTHING_TO_DO -> {
                PaintCoreDiag.info("worker", "Sin descargas elegibles para recuperar")
                Result.success()
            }
            DownloadRecoveryOutcome.STARTED -> {
                PaintCoreDiag.info("worker", "Recuperación de descargas iniciada")
                Result.success()
            }
            DownloadRecoveryOutcome.RETRY_DEFERRED -> {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    PaintCoreDiag.warn(
                        "worker",
                        "Recuperación diferida (intento ${runAttemptCount + 1}/$MAX_RETRY_ATTEMPTS)",
                        errorKind = "deferred",
                    )
                    Result.retry()
                } else {
                    PaintCoreDiag.warn(
                        "worker",
                        "Se agotaron reintentos en segundo plano; se reanudará al abrir la app",
                        errorKind = "retry_limit",
                    )
                    Result.success()
                }
            }
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "paintmusic_download_recovery"
        private const val MAX_RETRY_ATTEMPTS = 4

        fun schedule(context: Context, requiresUnmeteredWifi: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (requiresUnmeteredWifi) NetworkType.UNMETERED else NetworkType.CONNECTED,
                )
                .setRequiresStorageNotLow(true)
                .build()

            val request = OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS,
                )
                .build()

            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
            }.onFailure { error ->
                PaintCoreDiag.warn("worker", "No se pudo programar DownloadRecoveryWorker", error = error)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            }.onFailure { error ->
                PaintCoreDiag.warn("worker", "No se pudo cancelar DownloadRecoveryWorker", error = error)
            }
        }
    }
}
