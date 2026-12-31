package com.example.paintmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadRecoveryPolicyTest {
    private val sampleItems = listOf(
        DownloadItemUi("queued", "En cola", status = DownloadStatusUi.QUEUED),
        DownloadItemUi("retrying", "Reintento", status = DownloadStatusUi.RETRYING),
        DownloadItemUi("downloading", "Activa", status = DownloadStatusUi.DOWNLOADING),
        DownloadItemUi("paused_auto", "Pausa red/sistema", status = DownloadStatusUi.PAUSED),
        DownloadItemUi("paused_manual", "Pausa manual", status = DownloadStatusUi.PAUSED),
        DownloadItemUi("failed", "Fallida", status = DownloadStatusUi.FAILED),
        DownloadItemUi("cancelled", "Cancelada", status = DownloadStatusUi.CANCELLED),
        DownloadItemUi("completed", "Lista", status = DownloadStatusUi.COMPLETED),
    )

    @Test
    fun recoversOnlyNonManualPendingDownloads() {
        val eligible = DownloadRecoveryPolicy.eligibleForRecovery(
            items = sampleItems,
            manualPausedIds = setOf("paused_manual"),
            offlineModeEnabled = false,
        )

        assertEquals(
            listOf("queued", "retrying", "downloading", "paused_auto"),
            eligible.map { it.mediaId },
        )
    }

    @Test
    fun offlineModeDisablesRecoveryScheduling() {
        val plan = DownloadRecoveryPolicy.buildSchedulePlan(
            items = sampleItems,
            manualPausedIds = setOf("paused_manual"),
            offlineModeEnabled = true,
            wifiOnly = false,
        )

        assertFalse(plan.shouldSchedule)
        assertTrue(plan.eligibleMediaIds.isEmpty())
    }

    @Test
    fun manualPausesOnlyDoNotScheduleWorker() {
        val plan = DownloadRecoveryPolicy.buildSchedulePlan(
            items = listOf(
                DownloadItemUi("paused_manual", "Manual", status = DownloadStatusUi.PAUSED),
                DownloadItemUi("cancelled", "Cancelada", status = DownloadStatusUi.CANCELLED),
                DownloadItemUi("failed", "Fallida", status = DownloadStatusUi.FAILED),
                DownloadItemUi("completed", "Lista", status = DownloadStatusUi.COMPLETED),
            ),
            manualPausedIds = setOf("paused_manual"),
            offlineModeEnabled = false,
            wifiOnly = true,
        )

        assertFalse(plan.shouldSchedule)
        assertTrue(plan.eligibleMediaIds.isEmpty())
    }

    @Test
    fun schedulePlanPropagatesWifiOnlyConstraint() {
        val wifiPlan = DownloadRecoveryPolicy.buildSchedulePlan(
            items = listOf(DownloadItemUi("paused_auto", "Pausa red", status = DownloadStatusUi.PAUSED)),
            manualPausedIds = emptySet(),
            offlineModeEnabled = false,
            wifiOnly = true,
        )
        assertTrue(wifiPlan.shouldSchedule)
        assertTrue(wifiPlan.requiresUnmeteredWifi)

        val anyNetPlan = DownloadRecoveryPolicy.buildSchedulePlan(
            items = listOf(DownloadItemUi("queued", "En cola", status = DownloadStatusUi.QUEUED)),
            manualPausedIds = emptySet(),
            offlineModeEnabled = false,
            wifiOnly = false,
        )
        assertTrue(anyNetPlan.shouldSchedule)
        assertFalse(anyNetPlan.requiresUnmeteredWifi)
    }
}
