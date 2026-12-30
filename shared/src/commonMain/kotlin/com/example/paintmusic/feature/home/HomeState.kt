package com.example.paintmusic.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal sealed interface HomeUiStatus {
    data object Loading : HomeUiStatus
    data object Empty : HomeUiStatus
    data class Loaded(val feed: HomeFeedUi) : HomeUiStatus
    data class Error(val message: String) : HomeUiStatus
}

internal class HomeState(val chipId: String, val selectChip: (String) -> Unit) {
    var status by mutableStateOf<HomeUiStatus>(HomeUiStatus.Loading)
        private set
    var mix by mutableStateOf<SongMix?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var request by mutableIntStateOf(0)
        private set

    fun refresh() {
        if (refreshing || status == HomeUiStatus.Loading) return
        refreshing = true
        request++
    }

    suspend fun rotateRecommendations(catalog: CatalogGateway) {
        val loaded = status as? HomeUiStatus.Loaded ?: return
        if (refreshing || loaded.feed.tracks.size < 2) return
        val tracks = catalog.homeRecommendations(chipId, loaded.feed.tracks, refresh = false)
        status = HomeUiStatus.Loaded(loaded.feed.copy(tracks = tracks))
    }

    suspend fun load(
        catalog: CatalogGateway,
        current: TrackUi? = null,
        onError: (String) -> Unit,
    ) = coroutineScope {
        val loadFeed = status !is HomeUiStatus.Loaded || refreshing
        val personal = chipId == (catalog.homeChips.firstOrNull()?.id ?: "mood-all")
        val history = if (personal) catalog.listeningHistory?.value.orEmpty() else emptyList()
        val generation = request
        val previous = mix?.takeUnless { it.loading }
        val previousCover = previous?.tracks?.firstOrNull()
        fun prepareMix(seed: TrackUi) {
            if (previous == null) mix = SongMix(listOf(seed), loading = true)
            launch {
                val tracks = catalog.loadSongMix(seed)
                if (generation == request) {
                    mix = when {
                        tracks.isEmpty() -> previous
                        personal -> SongMix(tracks.personalMixOrder(history, current, previousCover))
                        else -> SongMix(tracks)
                    }
                }
            }
        }

        if (personal) {
            if (history.none { it.canSeedMix() }) mix = null
            else if (loadFeed || previous == null) history.personalMixSeed(current, previousCover)?.let(::prepareMix)
        }
        if (!loadFeed) return@coroutineScope
        try {
            val feed = catalog.loadHomeFeedAsync(chipId, forceRefresh = refreshing)
            if (feed.isEmpty) {
                if (status is HomeUiStatus.Loaded) {
                    onError("No hay novedades. Conservamos tus recomendaciones.")
                } else {
                    status = HomeUiStatus.Empty
                }
                return@coroutineScope
            }
            if (!personal) {
                val seed = feed.tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() } ?: feed.tracks.firstOrNull()
                if (seed != null) prepareMix(seed)
            }
            status = HomeUiStatus.Loaded(
                feed.copy(
                    tracks = catalog.homeRecommendations(chipId, feed.tracks, refreshing),
                    playlists = feed.playlists.distinctBy { it.id },
                    albums = feed.albums.distinctBy { it.id },
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (status is HomeUiStatus.Loaded) {
                onError("No se pudo actualizar Inicio. Desliza hacia abajo para reintentar.")
            } else {
                status = HomeUiStatus.Error(error.message ?: "No se pudo cargar Inicio.")
            }
        } finally {
            refreshing = false
        }
    }
}

// Vive en la navegación para que cambiar de pestaña no cancele ni reinicie la carga.
@Composable
internal fun rememberHomeState(catalog: CatalogGateway, current: TrackUi?, onError: (String) -> Unit): HomeState {
    val defaultChip = catalog.homeChips.firstOrNull()?.id ?: "mood-all"
    var chip by rememberSaveable { mutableStateOf(defaultChip) }
    val selected = chip.takeIf { id -> catalog.homeChips.any { it.id == id } } ?: defaultChip
    val session by catalog.homeRefreshTrigger.collectAsState()
    val state = remember(catalog, selected, session) { HomeState(selected) { chip = it } }

    // Al llegar la primera escucha se puede crear el mix sin rotarlo con cada canción.
    val hasHistory = selected == defaultChip &&
        catalog.listeningHistory?.collectAsState()?.value.orEmpty().any { it.canSeedMix() }
    LaunchedEffect(state, state.request, hasHistory) {
        state.load(catalog, current, onError)
    }
    return state
}
