package com.example.paintmusic.feature.playlist

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistSaveStateTest {
    private val catalog = FakeCatalogGateway()
    private val tracks = catalog.allTracks().take(2)

    @Test
    fun createTrimsTheNameAndAddsOnlyTheSelectedTrack() = runBlocking {
        val save = PlaylistSaveState(listOf(tracks.last()))
        val count = catalog.savedPlaylists.value.size
        assertNull(save.create(catalog, "  ", ""))
        assertEquals(count, catalog.savedPlaylists.value.size)
        val created = assertNotNull(save.create(catalog, "   Paseo  ", "  Favoritas  "))
        val stored = catalog.savedPlaylists.value.first { it.id == created.id }
        assertEquals("Paseo", stored.title)
        assertEquals("Favoritas", stored.description)
        assertEquals(listOf(tracks.last().id), stored.trackIds)
    }

    @Test
    fun queueWithDeviceAudioCreatesOnlyALocalPlaylist() = runBlocking {
        var createdLocally = false
        val mixedCatalog = object : CatalogGateway by catalog {
            override suspend fun createPlaylist(title: String, description: String, localOnly: Boolean) =
                catalog.createPlaylist(title, description, localOnly).also { createdLocally = localOnly }
        }
        val selection = listOf(tracks.first(), tracks.last().copy(id = "local-123"))
        val state = PlaylistSaveState(selection, fromQueue = true)
        val created = assertNotNull(state.create(mixedCatalog, "Mi cola", ""))
        assertTrue(createdLocally)
        assertEquals(selection.map { it.id }, catalog.getPlaylist(created.id)?.trackIds)
    }

    @Test
    fun savingToAnExistingPlaylistDoesNotDuplicateTracks() = runBlocking {
        val playlist = catalog.createPlaylist("Viaje", "")
        val state = PlaylistSaveState(listOf(tracks.first()))
        assertNotNull(state.addTo(catalog, playlist))
        val saved = catalog.savedPlaylists.value.first { it.id == playlist.id }
        assertNull(PlaylistSaveState(listOf(tracks.first())).addTo(catalog, saved))
        assertEquals(listOf(tracks.first().id), catalog.savedPlaylists.value.first().trackIds)
    }

    @Test
    fun retryAfterPartialFailureReusesTheCreatedPlaylistAndSkipsSavedTracks() = runBlocking {
        val attempts = mutableListOf<String>()
        val failing = object : CatalogGateway by catalog {
            override suspend fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean {
                attempts += track.id
                if (attempts.size == 2) error("offline")
                return catalog.appendToPlaylist(playlistId, track)
            }
        }
        val state = PlaylistSaveState(tracks + tracks, fromQueue = true)
        assertNull(state.create(failing, "Cola", ""))
        assertNotNull(state.error)
        assertFalse(state.saving)
        assertNotNull(state.create(failing, "Cola", ""))
        assertEquals(listOf(tracks[0].id, tracks[1].id, tracks[1].id), attempts)
        val saved = catalog.savedPlaylists.value.single { it.title == "Cola" }
        assertEquals(tracks.map { it.id }, saved.trackIds)
    }

    @Test
    fun aSecondTapCannotCreateAnotherPlaylistDuringAnActiveSave() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val slow = object : CatalogGateway by catalog {
            override suspend fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean {
                started.complete(Unit)
                finish.await()
                return catalog.appendToPlaylist(playlistId, track)
            }
        }
        val state = PlaylistSaveState(listOf(tracks.first()))
        val first = async { state.create(slow, "Prueba", "") }
        started.await()
        assertTrue(state.saving)
        assertNull(state.create(slow, "Prueba", ""))
        finish.complete(Unit)
        assertNotNull(first.await())
        assertEquals(1, catalog.savedPlaylists.value.count { it.title == "Prueba" })
    }
}
