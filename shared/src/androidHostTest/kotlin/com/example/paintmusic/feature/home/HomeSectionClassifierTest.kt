package com.example.paintmusic.feature.home

import androidx.compose.ui.graphics.Color
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.PodcastEpisodeUi
import com.example.paintmusic.core.model.PodcastShowUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class HomeSectionClassifierTest {
    private val fake = FakeCatalogGateway()
    private val palette = CoverPalette(Color.Black, Color.DarkGray, Color.Gray, Color.White)

    private fun sampleTracks(count: Int): List<TrackUi> {
        val base = fake.allTracks().first()
        return List(count) { i ->
            base.copy(id = "trk-$i", title = "Tema $i", artistName = "Artista $i", primaryArtistName = "Artista $i")
        }
    }

    @Test
    fun classifiesHeterogeneousAndUnknownSectionsSafely() {
        val artists = fake.allArtists().take(3).map { HomeItemUi.ArtistItem(it) }
        val artistSection = classifyHomeSection(0, "Descubrimiento", artists, HomeFeedSource.OFFICIAL_ACCOUNT)
        assertEquals(HomeSectionType.RECOMMENDED_ARTISTS, artistSection.type)
        assertEquals(HomeSectionLayout.ARTIST_CAROUSEL, artistSection.layout)

        val podcasts = listOf(HomeItemUi.PodcastShowItem(PodcastShowUi("pod-1", "Mi Podcast", palette)))
        val podSection = classifyHomeSection(1, null, podcasts, HomeFeedSource.OFFICIAL_PUBLIC)
        assertEquals(HomeSectionType.PODCASTS, podSection.type)
        assertEquals("Podcasts", podSection.title)

        val episodes = listOf(HomeItemUi.PodcastEpisodeItem(PodcastEpisodeUi("ep-1", "Episodio 1", palette)))
        val epSection = classifyHomeSection(2, null, episodes, HomeFeedSource.OFFICIAL_PUBLIC)
        assertEquals(HomeSectionType.EPISODES, epSection.type)
        assertEquals(HomeSectionLayout.VERTICAL_LIST, epSection.layout)

        val unknown = listOf(HomeItemUi.UnknownItem("u1", "Contenido nuevo", "Subtítulo", palette))
        val unknownSection = classifyHomeSection(3, "Experimental", unknown, HomeFeedSource.OFFICIAL_PUBLIC)
        assertEquals(HomeSectionType.GENERIC, unknownSection.type)
        assertEquals(HomeSectionLayout.GENERIC_LIST, unknownSection.layout)
    }

    @Test
    fun quickPicksUsesHorizontalGridForLargerTrackLists() {
        val items = sampleTracks(12).map { HomeItemUi.TrackItem(it) }
        val section = classifyHomeSection(0, "Quick picks", items, HomeFeedSource.OFFICIAL_ACCOUNT)
        assertEquals(HomeSectionType.QUICK_PICKS, section.type)
        assertEquals(HomeSectionLayout.HORIZONTAL_GRID, section.layout)
        assertEquals(4, section.rowsPerColumn)
        assertTrue(section.canPlayAll)
        assertTrue(section.canSeeAll)
    }

    @Test
    fun excludesChronologicalHistoryInBothModes() {
        val historySection = classifyHomeSection(
            0,
            "Volver a escuchar",
            sampleTracks(4).map { HomeItemUi.TrackItem(it) },
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val albumsSection = classifyHomeSection(
            1,
            "Álbumes recomendados",
            fake.allAlbums().take(2).map { HomeItemUi.AlbumItem(it) },
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val englishHistory = classifyHomeSection(
            2,
            "Listen again",
            sampleTracks(3).map { HomeItemUi.TrackItem(it) },
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )

        val original = composeHomeSections(
            baseSections = listOf(historySection, albumsSection, englishHistory),
            mode = HomeFeedCompositionMode.ORIGINAL,
            forgottenLocal = emptyList(),
            currentTrackId = null,
            refreshCycle = 0,
        )
        assertEquals(listOf(albumsSection.id), original.map { it.id })

        val personalized = composeHomeSections(
            baseSections = listOf(historySection, albumsSection, englishHistory),
            mode = HomeFeedCompositionMode.PERSONALIZED,
            forgottenLocal = emptyList(),
            currentTrackId = null,
            refreshCycle = 0,
        )
        assertEquals(listOf(albumsSection.id), personalized.map { it.id })
    }

    @Test
    fun forgottenFavoritesExcludesCurrentAndDefersToOfficialSection() {
        val tracks = sampleTracks(4)
        val albums = HomeSectionUi(
            id = "s-alb",
            title = "Álbumes",
            type = HomeSectionType.RECOMMENDED_ALBUMS,
            layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
            items = fake.allAlbums().take(2).map { HomeItemUi.AlbumItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val withLocal = composeHomeSections(
            baseSections = listOf(albums),
            mode = HomeFeedCompositionMode.PERSONALIZED,
            forgottenLocal = tracks,
            currentTrackId = tracks.first().id,
            refreshCycle = 0,
        )
        val forgotten = withLocal.firstOrNull { it.type == HomeSectionType.FORGOTTEN_FAVORITES }
        assertTrue(forgotten != null)
        assertEquals(HomeFeedSource.GENERATED_LOCAL, forgotten.source)
        assertFalse(forgotten.trackItems.any { it.id == tracks.first().id })

        val officialForgotten = HomeSectionUi(
            id = "off-forgotten",
            title = "Forgotten favorites",
            type = HomeSectionType.FORGOTTEN_FAVORITES,
            layout = HomeSectionLayout.VERTICAL_LIST,
            items = tracks.take(2).map { HomeItemUi.TrackItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val withoutDuplicate = composeHomeSections(
            baseSections = listOf(albums, officialForgotten),
            mode = HomeFeedCompositionMode.PERSONALIZED,
            forgottenLocal = tracks,
            currentTrackId = null,
            refreshCycle = 0,
        )
        assertEquals(1, withoutDuplicate.count { it.type == HomeSectionType.FORGOTTEN_FAVORITES })
        assertEquals(HomeFeedSource.OFFICIAL_ACCOUNT, withoutDuplicate.first { it.type == HomeSectionType.FORGOTTEN_FAVORITES }.source)
    }

    @Test
    fun personalizedModeRotatesSecondarySectionsAndDeduplicatesTracks() {
        val tracks = sampleTracks(6)
        val quick = HomeSectionUi(
            id = "quick",
            title = "Selecciones rápidas",
            type = HomeSectionType.QUICK_PICKS,
            layout = HomeSectionLayout.HORIZONTAL_GRID,
            items = tracks.take(3).map { HomeItemUi.TrackItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val s1 = HomeSectionUi(
            id = "s1",
            title = "Álbumes",
            type = HomeSectionType.RECOMMENDED_ALBUMS,
            layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
            items = fake.allAlbums().take(1).map { HomeItemUi.AlbumItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val s2 = HomeSectionUi(
            id = "s2",
            title = "Playlists",
            type = HomeSectionType.RECOMMENDED_PLAYLISTS,
            layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
            items = fake.allPlaylists().take(1).map { HomeItemUi.PlaylistItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val s3 = HomeSectionUi(
            id = "s3",
            title = "Artistas",
            type = HomeSectionType.RECOMMENDED_ARTISTS,
            layout = HomeSectionLayout.ARTIST_CAROUSEL,
            items = fake.allArtists().take(1).map { HomeItemUi.ArtistItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val dupTracks = HomeSectionUi(
            id = "dup",
            title = "Más recomendadas",
            type = HomeSectionType.RECOMMENDED_TRACKS,
            layout = HomeSectionLayout.VERTICAL_LIST,
            items = listOf(HomeItemUi.TrackItem(tracks[0]), HomeItemUi.TrackItem(tracks[4])),
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )

        val original = composeHomeSections(listOf(quick, s1, s2, s3), HomeFeedCompositionMode.ORIGINAL, emptyList(), null, 1)
        assertEquals(listOf("quick", "s1", "s2", "s3"), original.map { it.id })

        val rotated = composeHomeSections(listOf(quick, s1, s2, s3), HomeFeedCompositionMode.PERSONALIZED, emptyList(), null, 1)
        assertEquals(listOf("quick", "s2", "s3", "s1"), rotated.map { it.id })

        val deduped = deduplicateTrackSections(listOf(quick, dupTracks))
        assertEquals(listOf("trk-4"), deduped.last().trackItems.map { it.id })
    }

    @Test
    fun officialFeedPreservesSectionOrderAndCancelsStaleLoad() = runBlocking {
        val tracks = sampleTracks(4)
        val firstGate = CompletableDeferred<Unit>()
        val firstStarted = CompletableDeferred<Unit>()
        var calls = 0
        val catalog = object : CatalogGateway by fake {
            override val listeningHistory = MutableStateFlow<List<TrackUi>>(emptyList())
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi {
                calls++
                val currentCall = calls
                if (currentCall == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                }
                val title = if (currentCall == 1) "Vieja" else "Nueva"
                return HomeFeedUi(
                    tracks = tracks,
                    sections = listOf(
                        HomeSectionUi(
                            id = "sec-$currentCall",
                            title = title,
                            type = HomeSectionType.RECOMMENDED_TRACKS,
                            layout = HomeSectionLayout.VERTICAL_LIST,
                            items = tracks.map { HomeItemUi.TrackItem(it) },
                            source = HomeFeedSource.OFFICIAL_ACCOUNT,
                        ),
                    ),
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                )
            }
        }

        val state = HomeState("mood-all") {}
        val first = async(start = CoroutineStart.UNDISPATCHED) { state.load(catalog) {} }
        firstStarted.await()
        first.cancel()
        firstGate.complete(Unit)

        state.load(catalog) {}
        val loaded = state.status as HomeUiStatus.Loaded
        assertEquals(listOf("Nueva"), loaded.feed.sections.map { it.title })
        assertEquals(tracks.map { it.id }, loaded.feed.tracks.map { it.id })
        assertFalse(state.refreshing)
    }

    @Test
    fun singleOfficialMixRemainsVisibleInBothModes() = runBlocking {
        val section = classifyHomeSection(
            0,
            "Mixes para ti",
            listOf(HomeItemUi.PlaylistItem(fake.allPlaylists().first(), isMix = true)),
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val catalog = object : CatalogGateway by fake {
            override val listeningHistory = MutableStateFlow(sampleTracks(3))
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(sections = listOf(section), source = HomeFeedSource.OFFICIAL_ACCOUNT)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        for (mode in HomeFeedCompositionMode.entries) {
            state.setMode(mode)
            assertEquals(listOf(section), state.visibleSections())
        }
    }

    @Test
    fun serverLayoutChangesCannotHideItemsOrLeaveEmptyHeadings() = runBlocking {
        val items = sampleTracks(5).map { HomeItemUi.TrackItem(it) }
        val media = listOf(
            HomeItemUi.ArtistItem(fake.allArtists().first()),
            HomeItemUi.AlbumItem(fake.allAlbums().first()),
        )
        val sections = listOf(
            HomeSectionUi("empty", "Vacía"),
            HomeSectionUi("songs", "Canciones", layout = HomeSectionLayout.VERTICAL_LIST, items = items),
            HomeSectionUi("mixed", "Explora", layout = HomeSectionLayout.ARTIST_CAROUSEL, items = media),
            HomeSectionUi("feature", "Estrenos", layout = HomeSectionLayout.FEATURED_CARD, items = media),
            HomeSectionUi("grid", "Acceso rápido", layout = HomeSectionLayout.HORIZONTAL_GRID, items = media),
        )
        val catalog = object : CatalogGateway by fake {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) =
                HomeFeedUi(sections = sections, source = HomeFeedSource.OFFICIAL_PUBLIC)
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        for (mode in HomeFeedCompositionMode.entries) {
            state.setMode(mode)
            val visible = state.visibleSections()
            assertEquals(listOf("songs", "mixed", "feature", "grid"), visible.map { it.id })
            assertTrue(visible.first().canSeeAll)
            assertEquals(items, visible.first().items)
            for (section in visible.drop(1)) {
                assertEquals(HomeSectionLayout.HORIZONTAL_CAROUSEL, section.layout)
                assertEquals(media, section.items)
            }
        }
    }

    @Test
    fun returningToCategoryRetriesCancelledPageWithoutRepeatingTheToken() = runBlocking {
        val songs = sampleTracks(2)
        fun page(index: Int) = HomeFeedUi(
            sections = listOf(classifyHomeSection(
                index, "Página $index", listOf(HomeItemUi.TrackItem(songs[index])), HomeFeedSource.OFFICIAL_PUBLIC,
            )),
            source = HomeFeedSource.OFFICIAL_PUBLIC,
            continuation = "page",
            hasMore = true,
        )
        var calls = 0
        val catalog = object : CatalogGateway by fake {
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) = page(0)
            override suspend fun loadNextHomeFeedPage(continuation: String): HomeFeedUi {
                if (++calls == 1) kotlinx.coroutines.awaitCancellation()
                return page(1)
            }
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        val firstAttempt = async(start = CoroutineStart.UNDISPATCHED) { state.loadMore(catalog) }
        firstAttempt.cancel()
        firstAttempt.join()
        state.loadMore(catalog)
        assertEquals(listOf("Página 0", "Página 1"), state.visibleSections().map { it.title })
        assertFalse(state.hasMorePages)
        assertFalse(state.loadingMore)
        assertEquals(2, calls)
    }

    @Test
    fun emptyHistoryKeepsHomeLoadedWithPublicSections() = runBlocking {
        val tracks = sampleTracks(3)
        val catalog = object : CatalogGateway by fake {
            override val listeningHistory = MutableStateFlow<List<TrackUi>>(emptyList())
            override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean) = HomeFeedUi(
                tracks = tracks,
                sections = listOf(
                    HomeSectionUi(
                        id = "pub",
                        title = "Populares",
                        type = HomeSectionType.POPULAR_SONGS,
                        layout = HomeSectionLayout.VERTICAL_LIST,
                        items = tracks.map { HomeItemUi.TrackItem(it) },
                        source = HomeFeedSource.OFFICIAL_PUBLIC,
                    ),
                ),
                source = HomeFeedSource.OFFICIAL_PUBLIC,
            )
        }
        val state = HomeState("mood-all") {}
        state.load(catalog) {}
        assertEquals(listOf("Populares"), state.visibleSections().map { it.title })
    }

    @Test
    fun refreshScrollsToTopAndSkipsLocalDoubleRotationForServerComposedFeeds() = runBlocking {
        val sections = listOf(
            HomeSectionUi(
                id = "quick",
                title = "Selecciones rápidas",
                type = HomeSectionType.QUICK_PICKS,
                layout = HomeSectionLayout.VERTICAL_LIST,
                items = sampleTracks(2).map { HomeItemUi.TrackItem(it) },
                source = HomeFeedSource.OFFICIAL_ACCOUNT,
            ),
            HomeSectionUi(
                id = "s1",
                title = "Álbumes",
                type = HomeSectionType.RECOMMENDED_ALBUMS,
                layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
                items = fake.allAlbums().take(1).map { HomeItemUi.AlbumItem(it) },
                source = HomeFeedSource.OFFICIAL_ACCOUNT,
            ),
            HomeSectionUi(
                id = "s2",
                title = "Playlists",
                type = HomeSectionType.RECOMMENDED_PLAYLISTS,
                layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
                items = fake.allPlaylists().take(1).map { HomeItemUi.PlaylistItem(it) },
                source = HomeFeedSource.OFFICIAL_ACCOUNT,
            ),
            HomeSectionUi(
                id = "s3",
                title = "Artistas",
                type = HomeSectionType.RECOMMENDED_ARTISTS,
                layout = HomeSectionLayout.ARTIST_CAROUSEL,
                items = fake.allArtists().take(1).map { HomeItemUi.ArtistItem(it) },
                source = HomeFeedSource.OFFICIAL_ACCOUNT,
            ),
        )
        val seeds = mutableListOf<Long>()
        val catalog = object : CatalogGateway by fake {
            override val supportsServerHomeComposition: Boolean get() = true
            override val listeningHistory = MutableStateFlow<List<TrackUi>>(emptyList())
            override suspend fun loadComposedHomeFeedAsync(
                chipId: String,
                forceRefresh: Boolean,
                mode: HomeFeedCompositionMode,
                seed: Long,
            ): HomeFeedUi {
                seeds.add(seed)
                return HomeFeedUi(sections = sections, source = HomeFeedSource.OFFICIAL_ACCOUNT)
            }
        }
        val state = HomeState("mood-all") {}
        val initialListState = state.listState
        state.load(catalog) { error(it) }
        assertEquals(0, state.feedGeneration)
        assertEquals(listOf("quick", "s1", "s2", "s3"), state.visibleSections().map { it.id })

        state.refresh()
        state.refreshForgottenLocal(catalog)
        state.load(catalog) { error(it) }
        assertEquals(1, state.feedGeneration)
        assertNotSame(initialListState, state.listState)
        assertEquals(0, state.listState.firstVisibleItemIndex)
        assertEquals(0, state.listState.firstVisibleItemScrollOffset)
        assertEquals(listOf(0L, 1L), seeds)
        // Al haber sido compuesto por el servidor, Kotlin no vuelve a rotar s1 al final.
        assertEquals(listOf("quick", "s1", "s2", "s3"), state.visibleSections().map { it.id })
    }

    @Test
    fun loadMoreAppendsPrioritySectionsWithoutJumpingAbovePageOne() = runBlocking {
        val tracks = sampleTracks(4)
        val page1 = HomeFeedUi(
            sections = listOf(
                HomeSectionUi(
                    id = "community",
                    title = "De la comunidad",
                    type = HomeSectionType.COMMUNITY_PICKS,
                    layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
                    items = fake.allPlaylists().take(2).map { HomeItemUi.PlaylistItem(it) },
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                ),
                HomeSectionUi(
                    id = "videos",
                    title = "Videos musicales para ti",
                    type = HomeSectionType.RECOMMENDED_VIDEOS,
                    layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
                    items = tracks.take(2).map { HomeItemUi.VideoItem(it) },
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                ),
            ),
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
            continuation = "page-2",
            hasMore = true,
        )
        val page2 = HomeFeedUi(
            sections = listOf(
                HomeSectionUi(
                    id = "forgotten",
                    title = "Favoritos olvidados",
                    type = HomeSectionType.FORGOTTEN_FAVORITES,
                    layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
                    items = tracks.drop(2).map { HomeItemUi.TrackItem(it) },
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                ),
                HomeSectionUi(
                    id = "mixes",
                    title = "Mixes de canciones",
                    type = HomeSectionType.QUICK_PICKS,
                    layout = HomeSectionLayout.VERTICAL_LIST,
                    items = listOf(HomeItemUi.TrackItem(tracks[0]), HomeItemUi.TrackItem(tracks[3])),
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                ),
                HomeSectionUi(
                    id = "history",
                    title = "Volver a escuchar",
                    type = HomeSectionType.CHRONOLOGICAL_HISTORY,
                    layout = HomeSectionLayout.VERTICAL_LIST,
                    items = tracks.map { HomeItemUi.TrackItem(it) },
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                ),
            ),
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val catalog = object : CatalogGateway by fake {
            override val supportsServerHomeComposition: Boolean get() = true
            override val listeningHistory = MutableStateFlow<List<TrackUi>>(emptyList())
            override suspend fun loadComposedHomeFeedAsync(
                chipId: String,
                forceRefresh: Boolean,
                mode: HomeFeedCompositionMode,
                seed: Long,
            ) = page1
            override suspend fun loadNextHomeFeedPage(continuation: String) = page2
        }

        val state = HomeState("mood-all") {}
        state.load(catalog) { error(it) }
        assertEquals(listOf("community", "videos"), state.visibleSections().map { it.id })

        state.loadMore(catalog)
        val visible = state.visibleSections()
        assertEquals(listOf("community", "videos", "forgotten", "mixes"), visible.map { it.id })
        // track[0] ya estaba en videos; solo track[3] queda en mixes sin alterar la página 1.
        assertEquals(listOf(tracks[3].id), visible.last().trackItems.map { it.id })
    }
}
