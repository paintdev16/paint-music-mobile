package com.example.paintmusic.feature.home

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HomeStateTest {
    @Test
    fun returningKeepsContentAndPullRefreshesOnlyOnce() = runBlocking {
        val requests = mutableListOf<Boolean>()
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi {
                requests.add(forceRefresh)
                return HomeFeedUi(tracks = allTracks().take(1))
            }
        }
        val state = HomeState(catalog.homeChips.first().id) {}
        state.load(catalog) { error(it) }
        val original = state.status
        assertTrue(original is HomeUiStatus.Loaded)
        state.load(catalog) { error(it) }
        state.refresh()
        state.refresh()
        assertSame(original, state.status)
        assertEquals(1, state.request)
        state.load(catalog) { error(it) }
        assertFalse(state.refreshing)
        assertEquals(listOf(false, true), requests)
    }

    @Test
    fun failedRefreshKeepsPreviousFeed() = runBlocking {
        val catalog = FakeCatalogGateway()
        val state = HomeState(catalog.homeChips.first().id) {}
        state.load(catalog) { error(it) }
        val original = state.status
        val unavailable = object : CatalogGateway by catalog {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) = HomeFeedUi()
        }
        state.refresh()
        var reported = false
        state.load(unavailable) { reported = true }
        assertTrue(reported)
        assertSame(original, state.status)
        assertFalse(state.refreshing)
    }

    @Test
    fun firstEmptyFeedCanBeRetried() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                if (forceRefresh) HomeFeedUi(tracks = allTracks().take(1)) else HomeFeedUi()
        }
        val state = HomeState(catalog.homeChips.first().id) {}
        state.load(catalog) { error(it) }
        assertEquals(HomeUiStatus.Empty, state.status)
        state.refresh()
        state.load(catalog) { error(it) }
        assertTrue(state.status is HomeUiStatus.Loaded)
        assertFalse(state.refreshing)
    }

    @Test
    fun recommendationsKeepRankingWithoutRepeatingIdsOrDroppingLaterSongs() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi {
                val first = allTracks().first()
                val songs = List(25) { first.copy(id = "song-$it", title = "Canción $it") }
                return HomeFeedUi(tracks = songs + songs.reversed())
            }
        }
        val state = HomeState(catalog.homeChips.first().id) {}
        state.load(catalog) { error(it) }
        val loaded = state.status as HomeUiStatus.Loaded
        assertEquals(List(25) { "song-$it" }, loaded.feed.tracks.map { it.id })
        assertTrue(state.mix?.tracks != loaded.feed.tracks.take(20))
    }

    @Test
    fun unchangedFeedRotatesThroughAllSongsAndKeepsTheFullList() = runBlocking {
        val tracks = songs(12)
        val catalog = fixedCatalog(tracks)
        val state = HomeState("mood-all") {}
        val shown = mutableSetOf<String>()
        repeat(3) {
            if (it > 0) state.refresh()
            state.load(catalog) { error(it) }
            val ordered = (state.status as HomeUiStatus.Loaded).feed.tracks
            assertEquals(tracks.toSet(), ordered.toSet())
            assertTrue(ordered.take(4).all { track -> shown.add(track.id) })
        }
        assertEquals(12, shown.size)
        state.refresh()
        state.load(catalog) { error(it) }
        assertEquals(tracks.take(4).toSet(), state.preview().toSet())
    }

    @Test
    fun aNewVisitAvoidsLastPreviewAndKeepsFiltersIndependent() = runBlocking {
        val catalog = fixedCatalog(songs(10))
        suspend fun visit(chip: String): List<TrackUi> {
            val state = HomeState(chip) {}
            state.load(catalog) { error(it) }
            return state.preview()
        }
        val original = visit("mood-all")
        assertEquals(original, visit("mood-party"))
        assertTrue(visit("mood-all").none { it in original })
    }

    @Test
    fun tabReturnRotatesLocallyWithoutReloadingTheCatalog() = runBlocking {
        val tracks = songs(10)
        var loads = 0
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi {
                loads++
                return HomeFeedUi(tracks = tracks)
            }
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val original = state.preview()
        state.rotateRecommendations(catalog)
        assertTrue(state.preview().none { it in original })
        assertEquals(1, loads)
    }

    @Test
    fun longCatalogReachesTheLastSongsBeforeRepeatingFromTheTop() = runBlocking {
        val tracks = songs(48)
        val catalog = fixedCatalog(tracks)
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val shown = state.preview().toMutableSet()
        repeat(11) {
            state.refresh()
            state.load(catalog) { error(it) }
            shown.addAll(state.preview())
        }
        assertEquals(tracks.toSet(), shown)
    }

    @Test
    fun repeatedUploadsCollapseAndRecentTracksYieldToOtherSongs() = runBlocking {
        val first = songs(1).single()
        val otherUpload = first.copy(id = "other", title = "  CANCIÓN   0 (Audio Oficial) ")
        val live = first.copy(id = "live", title = "Canción 0 (En vivo)")
        val cover = first.copy(id = "cover", artistName = "Otra banda", primaryArtistName = "Otra banda")
        val tracks = listOf(first, otherUpload, live, cover) + songs(4).drop(1)
        val catalog = fixedCatalog(tracks, history = listOf(otherUpload))
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val ordered = (state.status as HomeUiStatus.Loaded).feed.tracks
        assertEquals(tracks.size - 1, ordered.size)
        assertTrue(live in ordered && cover in ordered)
        assertFalse(otherUpload in ordered)
        assertFalse(first in state.preview())
        assertTrue(first in ordered)
    }

    @Test
    fun shortFeedGetsRelatedMusicOnlyOnRefreshOfAllSongs() = runBlocking {
        val tracks = songs(8)
        val seeds = mutableListOf<String>()
        val catalog = object : CatalogGateway by fixedCatalog(tracks.take(4)) {
            override suspend fun relatedHomeTracks(seed: String): List<TrackUi> {
                seeds += seed
                return tracks
            }
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        assertTrue(seeds.isEmpty())
        state.refresh()
        state.load(catalog) { error(it) }
        assertEquals(tracks.drop(4), state.preview())
        assertEquals(8, (state.status as HomeUiStatus.Loaded).feed.tracks.size)

        val mood = HomeState("mood-party") {}
        mood.load(catalog) { error(it) }
        mood.refresh()
        mood.load(catalog) { error(it) }
        assertEquals(listOf("id-0"), seeds)
    }

    @Test
    fun unavailableRadioStillShowsTheCatalog() = runBlocking {
        val tracks = songs(5)
        val catalog = object : CatalogGateway by fixedCatalog(tracks) {
            override suspend fun relatedHomeTracks(seed: String): List<TrackUi> = error("Radio sin conexión")
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        state.refresh()
        state.load(catalog) { error(it) }
        assertEquals(tracks.last(), state.preview().first())
        assertEquals(tracks.toSet(), (state.status as HomeUiStatus.Loaded).feed.tracks.toSet())
    }

    @Test
    fun recentShelfKeepsTheLatestVersionAndTwelveDistinctTracksInHistoryOrder() {
        val tracks = songs(15)
        val latest = tracks.first().copy(title = "Título actualizado")
        val history = listOf(latest, latest) + tracks
        assertEquals(listOf(latest) + tracks.drop(1).take(11), recentHomeTracks(history))
        assertTrue(recentHomeTracks(emptyList()).isEmpty())
    }

    private fun songs(count: Int): List<TrackUi> {
        val first = FakeCatalogGateway().allTracks().first()
        return List(count) { first.copy(id = "id-$it", title = "Canción $it") }
    }

    private fun fixedCatalog(tracks: List<TrackUi>, history: List<TrackUi> = emptyList()) =
        object : CatalogGateway by FakeCatalogGateway() {
            override val listeningHistory = MutableStateFlow(history)
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) = HomeFeedUi(tracks = tracks)
        }

    private fun HomeState.preview() = (status as HomeUiStatus.Loaded).feed.tracks.take(4)

    @Test
    fun albumOnlyFeedDoesNotOfferAnEmptyMix() = runBlocking {
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(albums = allAlbums().take(1))
        }
        val state = HomeState(catalog.homeChips.first().id) {}
        state.load(catalog) { error(it) }
        val loaded = state.status as HomeUiStatus.Loaded
        assertTrue(state.mix == null)
        assertEquals(1, loaded.feed.albums.size)
    }
}
