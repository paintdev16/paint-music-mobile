package com.example.paintmusic.feature.home

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SongMixTest {
    private val cover = FakeCatalogGateway().allTracks().first().copy(
        id = "cover", title = "Canción del mix", artistName = "Grupo A",
        primaryArtistName = "Grupo A", thumbnailUrl = "cover.jpg",
    )
    private val related = cover.copy(id = "related", title = "Otra canción", primaryArtistName = "Grupo B")
    private val recommendations = List(10) {
        cover.copy(id = "rec-$it", title = "Recomendación $it", primaryArtistName = "Artista $it")
    }

    @Test
    fun theCoverStartsTheMixAndUploadsDoNotRepeat() {
        val same = cover.copy(id = "second", title = "Segundo tema")
        val duplicate = cover.copy(id = "upload", title = "Canción del mix (Audio oficial)")
        val songs = listOf(cover, duplicate, same, related, related) +
            List(22) { related.copy(id = "song-$it", title = "Tema $it") }
        val mix = buildSongMix(cover, songs)
        assertEquals(20, mix.size)
        assertEquals(listOf(cover, related, same), mix.take(3))
        assertEquals(mix.size, mix.distinctBy { it.id }.size)
        assertFalse(duplicate in mix)
    }

    @Test
    fun homeLoadsAndRefreshesWithoutStartingAMixRadio() = runBlocking {
        val radioRequests = mutableListOf<String>()
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
            override suspend fun mixRadio(seed: String): List<TrackUi> {
                radioRequests += seed
                return listOf(related)
            }
        }
        for (chip in listOf("mood-all", "mood-party")) {
            val state = HomeState(chip) {}
            state.load(catalog) { error(it) }
            state.rotateRecommendations(catalog)
            state.refresh()
            state.load(catalog) { error(it) }
            assertEquals(recommendations.toSet(), state.visibleSections().single().trackItems.toSet())
        }
        assertTrue(radioRequests.isEmpty())
    }

    @Test
    fun listeningHistoryChangesKeepTheCurrentFeed() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(emptyList<TrackUi>())
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val feed = state.status
        catalog.listeningHistory.value = listOf(cover)
        state.load(catalog, current = cover) { error(it) }
        assertSame(feed, state.status)
        catalog.listeningHistory.value = emptyList()
        state.load(catalog) { error(it) }
        assertSame(feed, state.status)
    }

    @Test
    fun currentSongAndItsOtherUploadsYieldToAnotherListen() {
        val upload = cover.copy(id = "other", title = "Canción del mix (Audio oficial)")
        val history = listOf(cover, upload, related)
        assertEquals(related, history.personalMixSeed(current = cover, previous = null))
        assertEquals(related, listOf(upload, related).personalMixOrder(history, cover, null).first())
    }

    @Test
    fun prefersAListenWithArtworkWhenOtherListensHaveNoCover() {
        val noArtwork = related.copy(thumbnailUrl = null)
        val history = listOf(noArtwork, cover)
        assertEquals(cover, history.personalMixOrder(history, null, null).first())
        assertEquals(noArtwork, listOf(noArtwork).personalMixSeed(current = null, previous = null))
    }

    @Test
    fun aNewMixCanLeadWithARelatedSongInsteadOfRepeatingThePreviousCover() {
        val tracks = listOf(cover, related)
        val next = tracks.personalMixOrder(history = listOf(cover), current = null, previous = cover)
        assertEquals(listOf(related, cover), next)
    }

    @Test
    fun radioFailureAcceptsOnlyTheExactArtistAndNeverGenericRecommendations() = runBlocking {
        val same = cover.copy(id = "same", title = "Otro tema", primaryArtistName = "grupo a")
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override val favoriteTrackIds = MutableStateFlow(emptySet<String>())
            override suspend fun mixRadio(seed: String): List<TrackUi> = error("Sin radio")
            override suspend fun searchCatalogAsync(query: String, category: SearchCategory): List<SearchHitUi> {
                assertEquals("Grupo A", query)
                assertEquals(SearchCategory.SONGS, category)
                return listOf(related, cover, same).map { SearchHitUi.TrackHit(it) }
            }
        }
        assertEquals(listOf(cover, same), catalog.loadSongMix(cover))
        val unavailable = object : CatalogGateway by catalog {
            override suspend fun searchCatalogAsync(query: String, category: SearchCategory) =
                listOf(SearchHitUi.TrackHit(related))
        }
        assertTrue(unavailable.loadSongMix(cover).isEmpty())
    }

    @Test
    fun aFailedFeedDoesNotStartAFallbackRadio() = runBlocking {
        var requested = false
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi =
                error("Sin recomendaciones")
            override suspend fun mixRadio(seed: String): List<TrackUi> {
                requested = true
                return listOf(related)
            }
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        assertTrue(state.status is HomeUiStatus.Error)
        assertFalse(requested)
    }
}
