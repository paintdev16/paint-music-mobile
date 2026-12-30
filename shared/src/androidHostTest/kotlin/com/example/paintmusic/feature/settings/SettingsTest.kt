package com.example.paintmusic.feature.settings

import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.bridge.InMemoryAppSettingsController
import com.example.paintmusic.core.model.AppSettingsUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    private val track = FakeCatalogGateway().allTracks().first()

    @Test
    fun clearingImagesPreservesAudioAndDownloadedTracks() {
        val offline = OfflineStorageUiState(
            cachedBytes = 1024L,
            imageCacheBytes = 256L,
            offlineTracks = listOf(track),
            offlineModeEnabled = true,
        )
        val controller = InMemoryAppSettingsController(AppSettingsUiState(offline = offline))
        assertTrue(offline.canClearImageCache)
        assertEquals(768L, offline.audioBytes)
        controller.clearOfflineCache()
        val result = controller.state.value.offline
        assertEquals(offline.copy(cachedBytes = 768L, imageCacheBytes = 0L), result)
        assertFalse(result.canClearImageCache)
    }

    @Test
    fun clearIsDisabledWhileBusyOrIfThereIsOnlyAudio() {
        val audio = OfflineStorageUiState(cachedBytes = 128L)
        assertFalse(audio.canClearImageCache)
        val busy = audio.copy(imageCacheBytes = 48L, isBusy = true)
        assertFalse(busy.canClearImageCache)
        val controller = InMemoryAppSettingsController(AppSettingsUiState(offline = busy))
        controller.clearOfflineCache()
        assertEquals(busy, controller.state.value.offline)
    }

    @Test
    fun summaryHandlesEmptyAndSingularCounts() {
        assertEquals("Aún no hay actividad", activitySummary(0, 0, 0))
        assertEquals("1 canción · 1 favorito · 1 playlist", activitySummary(1, 1, 1))
        assertEquals("2 canciones · 4 favoritos · 3 playlists", activitySummary(2, 4, 3))
    }

    @Test
    fun durationHandlesMissingTracksAndWholeHours() {
        assertEquals("Sin datos", historyDuration(listOf(track.copy(durationSec = -1))))
        assertEquals("Menos de 1 min", historyDuration(listOf(track.copy(durationSec = 12))))
        assertEquals("1 h", historyDuration(listOf(track.copy(durationSec = 3600))))
        assertEquals("1 h 5 min", historyDuration(listOf(track.copy(durationSec = 3500), track.copy(durationSec = 400))))
    }

    @Test
    fun artistsUseTheMainCreditAndSkipMissingNames() {
        val tracks = listOf(
            track.copy(primaryArtistName = "Elena"),
            track.copy(primaryArtistName = " ", artistName = "Andrés"),
            track.copy(primaryArtistName = "Andrés", artistName = "Andrés, Elena"),
            track.copy(primaryArtistName = null, artistName = "YouTube Music"),
        )
        assertEquals(listOf("Andrés", "Elena"), frequentArtists(tracks))
    }
}
