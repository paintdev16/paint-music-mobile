package com.example.paintmusic.feature.home

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun recommendationsLoadAndRotateIndependentlyOfTheSongRadio() = runBlocking {
        val started = CompletableDeferred<String>()
        val radio = CompletableDeferred<List<TrackUi>>()
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
            override suspend fun mixRadio(seed: String): List<TrackUi> {
                started.complete(seed)
                return radio.await()
            }
        }
        val state = HomeState("mood-all") {}
        val job = launch { state.load(catalog) { error(it) } }
        assertEquals(cover.id, withTimeout(2_000) { started.await() })
        assertTrue(state.mix?.loading == true)
        assertEquals(recommendations, (state.status as HomeUiStatus.Loaded).feed.tracks)
        state.rotateRecommendations(catalog)
        radio.complete(listOf(related))
        job.join()
        val ready = state.mix
        assertEquals(setOf(cover, related), ready?.tracks?.toSet())
        assertTrue(ready?.loading == false)
        state.rotateRecommendations(catalog)
        assertSame(ready, state.mix)
        assertEquals(recommendations.toSet(), (state.status as HomeUiStatus.Loaded).feed.tracks.toSet())
    }

    @Test
    fun emptyHistoryDoesNotSubstituteFavoritesLibraryOrRecommendations() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(emptyList<TrackUi>())
            override val librarySongs = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
            override suspend fun mixRadio(seed: String) = listOf(related)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        assertNull(state.mix)
        assertEquals(recommendations, (state.status as HomeUiStatus.Loaded).feed.tracks)
    }

    @Test
    fun firstListenCanUnlockARelatedCoverWithoutReloadingRecommendations() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(emptyList<TrackUi>())
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
            override suspend fun mixRadio(seed: String) = listOf(cover, related)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val feed = state.status
        catalog.listeningHistory.value = listOf(cover)
        state.load(catalog, current = cover) { error(it) }
        assertSame(feed, state.status)
        assertEquals(listOf(related, cover), state.mix?.tracks)
        catalog.listeningHistory.value = emptyList()
        state.load(catalog) { error(it) }
        assertNull(state.mix)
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
    fun refreshingCanLeadWithANewRelatedSongInsteadOfRepeatingTheOnlyListen() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = recommendations)
            override suspend fun mixRadio(seed: String) = if (seed == cover.id) listOf(related) else emptyList()
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val first = state.mix?.tracks?.first()
        state.refresh()
        state.load(catalog) { error(it) }
        assertEquals(setOf(cover, related), setOf(first, state.mix?.tracks?.first()))
        assertEquals(setOf(cover, related), state.mix?.tracks?.toSet())
    }

    @Test
    fun categoryUsesItsOwnCoverAndDoesNotCopyTheOtherItems() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(related))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = listOf(recommendations.first().copy(thumbnailUrl = null), cover) + recommendations)
            override suspend fun mixRadio(seed: String): List<TrackUi> {
                assertEquals(cover.id, seed)
                return listOf(related)
            }
        }
        val state = HomeState("mood-party") {}
        state.load(catalog) { error(it) }
        assertEquals(listOf(cover, related), state.mix?.tracks)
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
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(tracks = listOf(cover) + recommendations)
            override suspend fun searchCatalogAsync(query: String, category: SearchCategory) =
                listOf(SearchHitUi.TrackHit(related))
        }
        val state = HomeState("mood-all") {}
        state.load(unavailable) { error(it) }
        assertNull(state.mix)
        assertTrue(state.status is HomeUiStatus.Loaded)
    }

    @Test
    fun recentSongCanProduceAMixEvenIfTheHomeFeedIsUnavailable() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(listOf(cover))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi =
                error("Sin recomendaciones")
            override suspend fun mixRadio(seed: String) = listOf(related)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        assertTrue(state.status is HomeUiStatus.Error)
        assertEquals(setOf(cover, related), state.mix?.tracks?.toSet())
    }
}
