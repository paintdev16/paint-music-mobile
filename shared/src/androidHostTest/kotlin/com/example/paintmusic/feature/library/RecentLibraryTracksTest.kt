package com.example.paintmusic.feature.library

import com.example.paintmusic.core.bridge.FakeCatalogGateway
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentLibraryTracksTest {
    @Test
    fun recentShelfKeepsTheLatestVersionAndTwelveDistinctTracksInHistoryOrder() {
        val first = FakeCatalogGateway().allTracks().first()
        val tracks = List(15) { first.copy(id = "id-$it", title = "Canción $it") }
        val latest = tracks.first().copy(title = "Título actualizado")
        val history = listOf(latest, latest) + tracks
        assertEquals(listOf(latest) + tracks.drop(1).take(11), recentLibraryTracks(history))
        assertTrue(recentLibraryTracks(emptyList()).isEmpty())
    }
}
