package com.example.paintmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadModelsTest {
    @Test
    fun queueAndCountsOrderActivePausedAndFailedItems() {
        val state = DownloadsUiState(
            items = mapOf(
                "done" to DownloadItemUi("done", "Lista", status = DownloadStatusUi.COMPLETED),
                "fail" to DownloadItemUi("fail", "Fallida", status = DownloadStatusUi.FAILED, errorMessage = "Sin red"),
                "pause" to DownloadItemUi("pause", "Pausada", status = DownloadStatusUi.PAUSED, downloadedBytes = 50, totalBytes = 100),
                "down" to DownloadItemUi("down", "Activa", status = DownloadStatusUi.DOWNLOADING, downloadedBytes = 40, totalBytes = 80),
                "cancel" to DownloadItemUi("cancel", "Cancelada", status = DownloadStatusUi.CANCELLED),
            ),
            isSupported = true,
        )

        assertEquals(1, state.activeCount)
        assertEquals(1, state.pausedCount)
        assertEquals(1, state.failedCount)
        assertTrue(state.isActive)
        assertEquals(listOf("down", "pause", "fail"), state.queueItems.map { it.mediaId })
        assertEquals(0.5f, state.aggregateProgress)
    }

    @Test
    fun collectionProgressSummarizesAlbumOrPlaylist() {
        val state = DownloadsUiState(
            items = mapOf(
                "t1" to DownloadItemUi("t1", "Uno", status = DownloadStatusUi.COMPLETED),
                "t2" to DownloadItemUi("t2", "Dos", status = DownloadStatusUi.DOWNLOADING, downloadedBytes = 50, totalBytes = 100),
                "t3" to DownloadItemUi("t3", "Tres", status = DownloadStatusUi.PAUSED, downloadedBytes = 25, totalBytes = 100),
                "t4" to DownloadItemUi("t4", "Cuatro", status = DownloadStatusUi.FAILED),
            ),
        )

        val summary = state.collectionProgress(listOf("t1", "t2", "t3", "t4"))
        assertEquals(4, summary.total)
        assertEquals(1, summary.completed)
        assertEquals(1, summary.active)
        assertEquals(1, summary.paused)
        assertEquals(1, summary.failed)
        assertFalse(summary.allCompleted)
        assertTrue(summary.isInProgress)
        assertEquals((1f + 0.5f + 0.25f) / 4f, summary.progressFraction)

        val complete = DownloadsUiState(
            items = mapOf(
                "t1" to DownloadItemUi("t1", "Uno", status = DownloadStatusUi.COMPLETED),
            ),
        ).collectionProgress(listOf("t1"))
        assertTrue(complete.allCompleted)
        assertFalse(complete.isInProgress)
    }

    @Test
    fun helpersHandleZeroAndMissingValuesSafely() {
        assertEquals("", formatDownloadSpeed(0L))
        assertEquals("", formatDownloadEta(null))
        assertEquals("", formatDownloadEta(0L))
        assertEquals("45s", formatDownloadEta(45L))
        assertEquals("2m 05s", formatDownloadEta(125L))
        assertNull(DownloadItemUi("x", "Sin total", downloadedBytes = 100L, totalBytes = null).progressFraction)
        assertNull(DownloadItemUi("x", "Total cero", downloadedBytes = 100L, totalBytes = 0L).progressFraction)
    }

    @Test
    fun formatDownloadErrorMessageSeparatesHttp403FromLoginRequired() {
        val media403 = formatDownloadErrorMessage(
            raw = "el servidor respondió con estado HTTP 403",
            errorKind = "http_status",
        )
        assertTrue(media403.contains("HTTP 403"))
        assertFalse(media403.contains("Inicia sesión"))

        val legacy403 = formatDownloadErrorMessage(
            raw = "se requiere autorización para descargar esta fuente: HTTP 403",
            errorKind = "auth_required",
        )
        assertTrue(legacy403.contains("HTTP 403"))
        assertFalse(legacy403.contains("Inicia sesión"))

        val realAuth = formatDownloadErrorMessage(
            raw = "se requiere autorización para descargar esta fuente: inicia sesión",
            errorKind = "auth_required",
        )
        assertEquals("Inicia sesión o renueva tu cuenta para descargar esta pista.", realAuth)
    }
}
