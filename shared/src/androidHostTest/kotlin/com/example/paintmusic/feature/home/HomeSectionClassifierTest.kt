package com.example.paintmusic.feature.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import kotlin.test.assertNull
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
        val state = HomeState("mood-all", initialMode = HomeFeedCompositionMode.PERSONALIZED) {}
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

        val state = HomeState("mood-all", initialMode = HomeFeedCompositionMode.PERSONALIZED) {}
        state.load(catalog) { error(it) }
        assertEquals(listOf("community", "videos"), state.visibleSections().map { it.id })

        state.loadMore(catalog)
        val visible = state.visibleSections()
        assertEquals(listOf("community", "videos", "forgotten", "mixes"), visible.map { it.id })
        // track[0] ya estaba en videos; solo track[3] queda en mixes sin alterar la página 1.
        assertEquals(listOf(tracks[3].id), visible.last().trackItems.map { it.id })

        val originalState = HomeState("mood-all") {}
        originalState.load(catalog) { error(it) }
        originalState.loadMore(catalog)
        val originalVisible = originalState.visibleSections()
        assertEquals(listOf("community", "videos", "forgotten", "mixes"), originalVisible.map { it.id })
        // En modo ORIGINAL se preservan las pistas exactas de YouTube Music sin deduplicar.
        assertEquals(listOf(tracks[0].id, tracks[3].id), originalVisible.last().trackItems.map { it.id })
    }

    @Test
    fun defaultModeIsOriginalAndQuickAccessPreservesMixedGrid() {
        assertEquals(HomeFeedCompositionMode.ORIGINAL, HomeState("mood-all") {}.compositionMode)
        val mixedItems = listOf(
            HomeItemUi.TrackItem(sampleTracks(1).first()),
            HomeItemUi.VideoItem(sampleTracks(2).last()),
            HomeItemUi.AlbumItem(fake.allAlbums().first()),
            HomeItemUi.ArtistItem(fake.allArtists().first()),
            HomeItemUi.PlaylistItem(fake.allPlaylists().first()),
        )
        val section = classifyHomeSection(0, "Acceso rápido", mixedItems, HomeFeedSource.OFFICIAL_ACCOUNT)
        assertEquals(HomeSectionType.QUICK_ACCESS, section.type)
        assertEquals(HomeSectionLayout.HORIZONTAL_GRID, section.layout)
        val displayed = section.forDisplay()
        assertTrue(displayed != null)
        assertEquals(HomeSectionLayout.HORIZONTAL_GRID, displayed.layout)
        assertEquals(mixedItems, displayed.items)
    }

    @Test
    fun classifyHomeSectionDoesNotInventSubtitles() {
        val tracks = sampleTracks(6).map { HomeItemUi.TrackItem(it) }
        val mixes = listOf(HomeItemUi.PlaylistItem(fake.allPlaylists().first(), isMix = true))
        val albums = fake.allAlbums().take(2).map { HomeItemUi.AlbumItem(it) }
        assertNull(classifyHomeSection(0, "Selecciones rápidas", tracks, HomeFeedSource.OFFICIAL_ACCOUNT).subtitle)
        assertNull(classifyHomeSection(1, "Favoritos olvidados", tracks, HomeFeedSource.OFFICIAL_ACCOUNT).subtitle)
        assertNull(classifyHomeSection(2, "Mi Supermix", mixes, HomeFeedSource.OFFICIAL_ACCOUNT).subtitle)
        assertNull(classifyHomeSection(3, "Nuevos lanzamientos", albums, HomeFeedSource.OFFICIAL_ACCOUNT).subtitle)
        assertNull(classifyHomeSection(4, "Álbumes recomendados", albums, HomeFeedSource.OFFICIAL_ACCOUNT).subtitle)
    }

    @Test
    fun carouselUsesMajorityHeuristicForArtistsAndVideos() {
        val artist = HomeItemUi.ArtistItem(fake.allArtists().first())
        val album = HomeItemUi.AlbumItem(fake.allAlbums().first())
        val majorityArtists = listOf(artist, artist.copy(subtitle = "2"), album)
        assertTrue(isMajorityArtists(majorityArtists))
        val artistSection = HomeSectionUi(
            id = "artists-mixed",
            title = "Artistas",
            layout = HomeSectionLayout.ARTIST_CAROUSEL,
            items = majorityArtists,
        )
        assertEquals(HomeSectionLayout.ARTIST_CAROUSEL, artistSection.forDisplay()?.layout)

        val tiedArtists = listOf(artist, album)
        assertFalse(isMajorityArtists(tiedArtists))
        assertEquals(
            HomeSectionLayout.HORIZONTAL_CAROUSEL,
            artistSection.copy(items = tiedArtists).forDisplay()?.layout,
        )

        val video = HomeItemUi.VideoItem(sampleTracks(1).first())
        val track = HomeItemUi.TrackItem(sampleTracks(2).last())
        assertTrue(isMajorityVideos(listOf(video, video, track)))
        assertFalse(isMajorityVideos(listOf(video, track)))
    }

    @Test
    fun curatedChronologicalHistoryPreservedWhilePureTrackHistoryExcluded() {
        val pureHistory = classifyHomeSection(
            0,
            "Volver a escuchar",
            sampleTracks(3).map { HomeItemUi.TrackItem(it) },
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val curatedHistory = classifyHomeSection(
            1,
            "Volver a escuchar",
            listOf(
                HomeItemUi.AlbumItem(fake.allAlbums().first()),
                HomeItemUi.PlaylistItem(fake.allPlaylists().first()),
            ),
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        assertTrue(pureHistory.isPureChronologicalHistory())
        assertFalse(curatedHistory.isPureChronologicalHistory())

        for (mode in HomeFeedCompositionMode.entries) {
            val composed = composeHomeSections(
                baseSections = listOf(pureHistory, curatedHistory),
                mode = mode,
                forgottenLocal = emptyList(),
                currentTrackId = null,
                refreshCycle = 0,
            )
            assertEquals(listOf(curatedHistory.id), composed.map { it.id })
        }
    }

    @Test
    fun heroMixAndPaginationTokenBehaveAsExpected() {
        val hero = classifyHomeSection(
            0,
            "Mi Supermix",
            listOf(HomeItemUi.PlaylistItem(fake.allPlaylists().first(), isMix = true)),
            HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        assertEquals(HomeSectionLayout.HERO_MIX, hero.layout)
        assertEquals(HomeSectionLayout.HERO_MIX, hero.forDisplay()?.layout)

        val shortWithToken = HomeSectionUi(
            id = "short-nav",
            title = "Recomendadas",
            layout = HomeSectionLayout.VERTICAL_LIST,
            items = sampleTracks(2).map { HomeItemUi.TrackItem(it) },
            canSeeAll = false,
            paginationToken = "PL123456",
        )
        assertTrue(shortWithToken.forDisplay()?.canSeeAll == true)
        assertTrue("PL123456".isLoadablePlaylistToken())
        assertTrue("VLPL123".isLoadablePlaylistToken())
        assertFalse("FEmusic_home".isLoadablePlaylistToken())
    }

    @Test
    fun speedDialPaginates27ItemsWithoutTruncatingTo9() {
        val items = sampleTracks(27).map { HomeItemUi.TrackItem(it) }
        val desktopPages = paginateSpeedDialItems(items, columns = speedDialColumns(390.dp, 1.0f))
        assertEquals(3, desktopPages.size)
        assertEquals(listOf(9, 9, 9), desktopPages.map { it.size })
        assertEquals(items.map { it.itemKey }, desktopPages.flatten().map { it.itemKey })

        val compactPages = paginateSpeedDialItems(items, columns = speedDialColumns(320.dp, 1.0f))
        assertEquals(5, compactPages.size)
        assertEquals(listOf(6, 6, 6, 6, 3), compactPages.map { it.size })
        assertEquals(2, speedDialColumns(411.dp, 1.4f))
    }

    @Test
    fun speedDialChevronAndCurrentHighlightDoNotMutatePool() {
        val track = HomeItemUi.TrackItem(sampleTracks(1).first())
        val video = HomeItemUi.VideoItem(sampleTracks(2).last())
        val playlist = HomeItemUi.PlaylistItem(fake.allPlaylists().first(), isMix = true)
        val artist = HomeItemUi.ArtistItem(fake.allArtists().first())
        val album = HomeItemUi.AlbumItem(fake.allAlbums().first())
        val radio = HomeItemUi.RadioItem("rad-1", "Radio", palette = palette)
        val podcast = HomeItemUi.PodcastShowItem(PodcastShowUi("pod-1", "Pod", palette))
        val episode = HomeItemUi.PodcastEpisodeItem(PodcastEpisodeUi("ep-1", "Ep", palette))
        val unknown = HomeItemUi.UnknownItem("u1", "Otro", palette = palette)

        assertTrue(playlist.showsSpeedDialChevron())
        assertTrue(artist.showsSpeedDialChevron())
        assertTrue(radio.showsSpeedDialChevron())
        assertTrue(album.showsSpeedDialChevron())
        assertFalse(track.showsSpeedDialChevron())
        assertFalse(video.showsSpeedDialChevron())
        assertFalse(podcast.showsSpeedDialChevron())
        assertFalse(episode.showsSpeedDialChevron())
        assertFalse(unknown.showsSpeedDialChevron())

        val pool = listOf(track, playlist, video, artist)
        assertEquals(1, pool.count { it.isCurrentSpeedDialItem(track.track.id) })
        assertEquals(0, pool.count { it.isCurrentSpeedDialItem("not-in-pool") })
        assertEquals(pool.map { it.itemKey }, paginateSpeedDialItems(pool, 3).flatten().map { it.itemKey })
    }

    @Test
    fun quickAccessOmitsSectionHeaderWhileSimilarToKeepsIt() {
        val quickAccess = HomeSectionUi(
            id = "speed-dial",
            title = "Acceso rápido",
            type = HomeSectionType.QUICK_ACCESS,
            layout = HomeSectionLayout.HORIZONTAL_GRID,
            items = sampleTracks(9).map { HomeItemUi.TrackItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        val similarTo = HomeSectionUi(
            id = "similar-nicky",
            title = "Nicky Jam",
            subtitle = "SIMILAR A",
            thumbnailUrl = "https://example.com/avatar.jpg",
            type = HomeSectionType.SIMILAR_TO,
            layout = HomeSectionLayout.HORIZONTAL_CAROUSEL,
            items = fake.allAlbums().take(2).map { HomeItemUi.AlbumItem(it) },
            source = HomeFeedSource.OFFICIAL_ACCOUNT,
        )
        assertFalse(quickAccess.showsSectionHeader())
        assertTrue(similarTo.showsSectionHeader())
        assertEquals("SIMILAR A", similarTo.subtitle)
        assertEquals("https://example.com/avatar.jpg", similarTo.thumbnailUrl)
    }

    @Test
    fun speedDialPinIdAndOrderingKeepPinnedTilesFirst() {
        val t1 = HomeItemUi.TrackItem(sampleTracks(1).first())
        val t2 = HomeItemUi.TrackItem(sampleTracks(2).last())
        val pl = HomeItemUi.PlaylistItem(fake.allPlaylists().first(), isMix = true)
        val radio = HomeItemUi.RadioItem("rad-1", "Radio", playlistId = "RD123", palette = palette)
        val unknown = HomeItemUi.UnknownItem("u1", "Otro", palette = palette)

        assertEquals(t1.track.id, t1.speedDialPinId())
        assertEquals(pl.playlist.id, pl.speedDialPinId())
        assertEquals("RD123", radio.speedDialPinId())
        assertNull(unknown.speedDialPinId())

        val pool = listOf(t1, t2, pl, radio)
        val ordered = orderSpeedDialWithPins(pool, setOf(pl.playlist.id, t2.track.id))
        assertEquals(
            listOf(t2.itemKey, pl.itemKey, t1.itemKey, radio.itemKey),
            ordered.map { it.itemKey },
        )
        assertEquals(pool.map { it.itemKey }, orderSpeedDialWithPins(pool, emptySet()).map { it.itemKey })
    }

    @Test
    fun likedMusicPlaylistDetectionMatchesIdsAndLocalizedTitles() {
        val base = fake.allPlaylists().first()
        val lm = HomeItemUi.PlaylistItem(base.copy(id = "LM", title = "Favoritos"))
        val vllm = HomeItemUi.PlaylistItem(base.copy(id = "vllm", title = "Otra"))
        val ll = HomeItemUi.PlaylistItem(base.copy(id = "LL", title = "Otra"))
        val esMe = HomeItemUi.PlaylistItem(base.copy(id = "PL123", title = "Música que me gusta"))
        val esTe = HomeItemUi.PlaylistItem(base.copy(id = "PL456", title = "Música que te gusta"))
        val en = HomeItemUi.PlaylistItem(base.copy(id = "PL789", title = "Liked Music"))
        val normal = HomeItemUi.PlaylistItem(base.copy(id = "PL999", title = "Rock 90s"))
        val track = HomeItemUi.TrackItem(sampleTracks(1).first().copy(title = "Liked Music"))

        assertTrue(lm.isLikedMusicItem())
        assertTrue(vllm.isLikedMusicItem())
        assertTrue(ll.isLikedMusicItem())
        assertTrue(esMe.isLikedMusicItem())
        assertTrue(esTe.isLikedMusicItem())
        assertTrue(en.isLikedMusicItem())
        assertFalse(normal.isLikedMusicItem())
        assertFalse(track.isLikedMusicItem())
    }
}
