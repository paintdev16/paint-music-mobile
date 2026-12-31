package com.example.paintmusic.feature.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException

internal sealed interface HomeUiStatus {
    data object Loading : HomeUiStatus
    data object Empty : HomeUiStatus
    data class Loaded(val feed: HomeFeedUi) : HomeUiStatus
    data class Error(val message: String) : HomeUiStatus
}

internal class HomeState(
    val chipId: String,
    initialMode: HomeFeedCompositionMode = HomeFeedCompositionMode.PERSONALIZED,
    val listState: LazyListState = LazyListState(),
    val selectChip: (String) -> Unit,
) {
    var status by mutableStateOf<HomeUiStatus>(HomeUiStatus.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var refreshError by mutableStateOf<String?>(null)
        private set
    var request by mutableIntStateOf(0)
        private set
    var refreshCycle by mutableIntStateOf(0)
        private set
    var compositionMode by mutableStateOf(initialMode)
        private set
    var forgottenLocal by mutableStateOf<List<TrackUi>>(emptyList())
        private set
    var hasLoadedOnce by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    private var nextPageToken by mutableStateOf<String?>(null)
    private var modeReloadPending = false
    private val seenContinuations = mutableSetOf<String>()

    val hasMorePages: Boolean get() = !nextPageToken.isNullOrBlank()

    fun setMode(mode: HomeFeedCompositionMode) {
        if (compositionMode == mode) return
        compositionMode = mode
        val loaded = status as? HomeUiStatus.Loaded
        if (loaded != null && loaded.feed.source == HomeFeedSource.OFFICIAL_ACCOUNT) {
            modeReloadPending = true
            refreshing = true
            refreshError = null
            request++
        }
    }

    suspend fun loadMore(catalog: CatalogGateway) {
        val token = nextPageToken?.takeIf(String::isNotBlank) ?: return
        val currentLoaded = status as? HomeUiStatus.Loaded ?: return
        if (loadingMore || refreshing || !seenContinuations.add(token)) return
        val generation = request
        loadingMore = true
        try {
            val next = catalog.loadNextHomeFeedPage(token)
            if (generation != request || next == null) return
            val existingIds = currentLoaded.feed.sections.mapTo(mutableSetOf()) { it.id }
            val newSections = next.sections.filterNot { it.id in existingIds }
            val updatedFeed = currentLoaded.feed.copy(
                tracks = (currentLoaded.feed.tracks + next.tracks).distinctBy { it.id },
                playlists = (currentLoaded.feed.playlists + next.playlists).distinctBy { it.id },
                albums = (currentLoaded.feed.albums + next.albums).distinctBy { it.id },
                sections = currentLoaded.feed.sections + newSections,
                continuation = next.continuation,
                hasMore = next.hasMore && !next.continuation.isNullOrBlank(),
            )
            nextPageToken = next.continuation?.takeUnless { it in seenContinuations }
            status = HomeUiStatus.Loaded(updatedFeed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Conservamos el contenido actual si falla una página adicional.
            nextPageToken = null
        } finally {
            loadingMore = false
        }
    }

    fun clearRefreshError() {
        refreshError = null
    }

    fun refresh() {
        if (refreshing || status == HomeUiStatus.Loading) return
        refreshing = true
        refreshError = null
        request++
    }

    fun visibleSections(currentTrackId: String? = null): List<HomeSectionUi> {
        val loaded = status as? HomeUiStatus.Loaded ?: return emptyList()
        val composed = composeHomeSections(
            baseSections = loaded.feed.sections,
            mode = compositionMode,
            forgottenLocal = forgottenLocal,
            currentTrackId = currentTrackId,
            refreshCycle = refreshCycle,
        )
        return if (compositionMode == HomeFeedCompositionMode.PERSONALIZED) {
            deduplicateTrackSections(composed)
        } else {
            composed
        }
    }

    suspend fun rotateRecommendations(catalog: CatalogGateway) {
        val loaded = status as? HomeUiStatus.Loaded ?: return
        if (refreshing || compositionMode != HomeFeedCompositionMode.PERSONALIZED) return
        // Respeta el ranking oficial de paint-core cuando la sección vino de FEmusic_home.
        val isOfficial = loaded.feed.source == HomeFeedSource.OFFICIAL_ACCOUNT ||
            loaded.feed.source == HomeFeedSource.OFFICIAL_PUBLIC
        if (isOfficial || loaded.feed.tracks.size < 2) return
        val rotatedTracks = catalog.homeRecommendations(chipId, loaded.feed.tracks, refresh = false)
        val updatedSections = loaded.feed.sections.map { section ->
            if (section.type == HomeSectionType.RECOMMENDED_TRACKS) {
                section.copy(items = rotatedTracks.map { HomeItemUi.TrackItem(it) })
            } else {
                section
            }
        }
        status = HomeUiStatus.Loaded(loaded.feed.copy(tracks = rotatedTracks, sections = updatedSections))
    }

    suspend fun load(
        catalog: CatalogGateway,
        current: TrackUi? = null,
        onError: (String) -> Unit,
    ) {
        val isRefresh = refreshing
        val isModeReload = modeReloadPending
        modeReloadPending = false
        val loadFeed = status !is HomeUiStatus.Loaded || isRefresh
        val personal = chipId == (catalog.homeChips.firstOrNull()?.id ?: "mood-all")
        val generation = request
        forgottenLocal = if (personal) {
            val history = catalog.listeningHistory?.value.orEmpty()
            catalog.forgottenFavoriteTracks(
                excludeIds = setOfNotNull(current?.id) + history.take(12).map { it.id },
                minAgeDays = 90,
            )
        } else {
            emptyList()
        }

        if (!loadFeed) return

        try {
            val nextSeed = if (isRefresh && !isModeReload && hasLoadedOnce && compositionMode == HomeFeedCompositionMode.PERSONALIZED) {
                (refreshCycle + 1).toLong()
            } else {
                refreshCycle.toLong()
            }
            val feed = if (catalog.supportsServerHomeComposition) {
                catalog.loadComposedHomeFeedAsync(
                    chipId = chipId,
                    forceRefresh = isRefresh && !isModeReload,
                    mode = compositionMode,
                    seed = nextSeed,
                )
            } else {
                catalog.loadHomeFeedAsync(
                    chipId = chipId,
                    forceRefresh = isRefresh && !isModeReload,
                )
            }
            // Evita aplicar respuestas obsoletas si el usuario lanzó otra petición o cambió de pestaña.
            if (generation != request) return
            if (feed.isEmpty) {
                if (status is HomeUiStatus.Loaded) {
                    val msg = "No hay novedades. Conservamos tus recomendaciones."
                    refreshError = msg
                    onError(msg)
                } else {
                    status = HomeUiStatus.Empty
                }
                return
            }

            val isOfficialFeed = feed.source == HomeFeedSource.OFFICIAL_ACCOUNT ||
                feed.source == HomeFeedSource.OFFICIAL_PUBLIC
            val resolvedTracks = if (isOfficialFeed) {
                feed.tracks.distinctBy { it.id }
            } else {
                catalog.homeRecommendations(chipId, feed.tracks, isRefresh)
            }
            val resolvedSections = feed.sections.ifEmpty {
                synthesizeSections(
                    tracks = resolvedTracks,
                    playlists = feed.playlists.distinctBy { it.id },
                    albums = feed.albums.distinctBy { it.id },
                    source = feed.source,
                )
            }

            if (isRefresh && !isModeReload && hasLoadedOnce && compositionMode == HomeFeedCompositionMode.PERSONALIZED) {
                refreshCycle++
            }
            seenContinuations.clear()
            nextPageToken = feed.continuation
            hasLoadedOnce = true
            refreshError = null
            status = HomeUiStatus.Loaded(
                feed.copy(
                    tracks = resolvedTracks,
                    playlists = feed.playlists.distinctBy { it.id },
                    albums = feed.albums.distinctBy { it.id },
                    sections = resolvedSections,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (generation != request) return
            val message = "No se pudo actualizar Inicio. Desliza hacia abajo para reintentar."
            if (status is HomeUiStatus.Loaded) {
                refreshError = message
                onError(message)
            } else {
                status = HomeUiStatus.Error(error.message ?: "No se pudo cargar Inicio.")
            }
        } finally {
            if (generation == request) {
                refreshing = false
            }
        }
    }
}

private fun synthesizeSections(
    tracks: List<TrackUi>,
    playlists: List<com.example.paintmusic.core.model.PlaylistUi>,
    albums: List<com.example.paintmusic.core.model.AlbumUi>,
    source: HomeFeedSource,
): List<HomeSectionUi> = buildList {
    if (tracks.isNotEmpty()) {
        add(
            classifyHomeSection(
                index = 0,
                rawTitle = "Recomendadas",
                items = tracks.map { HomeItemUi.TrackItem(it) },
                source = source,
            ),
        )
    }
    if (playlists.isNotEmpty()) {
        add(
            classifyHomeSection(
                index = 1,
                rawTitle = "Playlists",
                items = playlists.map { HomeItemUi.PlaylistItem(it) },
                source = source,
            ),
        )
    }
    if (albums.isNotEmpty()) {
        add(
            classifyHomeSection(
                index = 2,
                rawTitle = "Álbumes",
                items = albums.map { HomeItemUi.AlbumItem(it) },
                source = source,
            ),
        )
    }
}

// Caché por cuenta/sesión y categoría que sobrevive al cambio de pestañas sin reiniciar el feed
// ni perder la posición vertical de cada categoría.
@Composable
internal fun rememberHomeState(
    catalog: CatalogGateway,
    current: TrackUi?,
    onError: (String) -> Unit,
): HomeState {
    val chips = catalog.homeChipsFlow?.collectAsState()?.value ?: catalog.homeChips
    val defaultChip = chips.firstOrNull()?.id ?: "mood-all"
    var chip by rememberSaveable { mutableStateOf(defaultChip) }
    var compositionModeName by rememberSaveable { mutableStateOf(HomeFeedCompositionMode.PERSONALIZED.name) }
    val compositionMode = HomeFeedCompositionMode.entries
        .firstOrNull { it.name == compositionModeName }
        ?: HomeFeedCompositionMode.PERSONALIZED
    val selected = chip.takeIf { id -> chips.any { it.id == id } } ?: defaultChip
    val session by catalog.homeRefreshTrigger.collectAsState()
    val cache = remember(catalog, session) { mutableStateMapOf<String, HomeState>() }

    val state = cache.getOrPut(selected) {
        HomeState(
            chipId = selected,
            selectChip = { chip = it },
            initialMode = compositionMode,
            listState = LazyListState(),
        )
    }
    // Permite sincronizar la modalidad si el usuario la alterna.
    LaunchedEffect(state, state.compositionMode) {
        if (compositionModeName != state.compositionMode.name) {
            compositionModeName = state.compositionMode.name
        }
    }

    val hasHistory = selected == defaultChip &&
        !catalog.listeningHistory?.collectAsState()?.value.isNullOrEmpty()
    LaunchedEffect(state, state.request, hasHistory) {
        state.load(catalog, current, onError)
    }
    return state
}
