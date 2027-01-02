package com.example.paintmusic.core.bridge

import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.AppSettingsUiState
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.DownloadQualityUi
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.EqualizerUi
import com.example.paintmusic.core.model.EqualizerPresetUi
import com.example.paintmusic.core.model.HomeChipUi
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.LyricLineUi
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.SearchCatalogResultUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.SearchSuggestionsUi
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.UserSourceUi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

/**
 * Contrato de catálogo alineado con `paint_core::Client`.
 * En el futuro se implementa con UniFFI (`RustCatalogGateway`) sin tocar la UI.
 */
interface CatalogGateway {
    val trackDurations: Map<String, Int> get() = emptyMap()
    val homeRefreshTrigger: StateFlow<Int> get() = DefaultHomeRefreshTrigger
    val isAuthenticatedCatalog: Boolean get() = false
    val homeChips: List<HomeChipUi>
    val homeChipsFlow: StateFlow<List<HomeChipUi>>? get() = null
    val recentSearches: StateFlow<List<String>>
    val favoriteTrackIds: StateFlow<Set<String>>
    val savedPlaylists: StateFlow<List<PlaylistUi>>
    val savedAlbums: StateFlow<List<AlbumUi>> get() = DefaultSavedAlbums
    val savedArtists: StateFlow<List<ArtistUi>> get() = DefaultSavedArtists
    val librarySongs: StateFlow<List<TrackUi>> get() = DefaultLibrarySongs
    val speedDialPinnedIds: StateFlow<Set<String>> get() = DefaultSpeedDialPinnedIds
    val listeningHistory: StateFlow<List<TrackUi>>? get() = null
    val librarySyncing: StateFlow<Boolean> get() = DefaultLibrarySyncing
    val librarySyncError: StateFlow<String?> get() = DefaultLibrarySyncError
    val supportsLocalPlaylistEdits: Boolean get() = false

    fun refreshLibrary(force: Boolean = true) = Unit
    val searchCategories: List<SearchCategory>
        get() = SearchCategory.entries.filterNot {
            it == SearchCategory.VIDEOS || it == SearchCategory.PODCASTS || it == SearchCategory.EPISODES
        }

    fun allTracks(): List<TrackUi>
    fun allAlbums(): List<AlbumUi>
    fun allArtists(): List<ArtistUi>
    fun allPlaylists(): List<PlaylistUi>

    fun tracksForChip(chipId: String): List<TrackUi>
    fun recentRecommendationIds(chipId: String): List<String>
    fun saveRecommendationIds(chipId: String, ids: List<String>)
    suspend fun relatedHomeTracks(seed: String): List<TrackUi> = emptyList()
    /** Radio de una canción concreta, sin sustituirla por búsquedas de ánimo o de tendencias. */
    suspend fun mixRadio(seed: String): List<TrackUi> = emptyList()

    suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean = false): HomeFeedUi =
        HomeFeedUi(
            tracks = tracksForChip(chipId),
            playlists = allPlaylists(),
            albums = allAlbums(),
        )

    val supportsServerHomeComposition: Boolean get() = false

    suspend fun loadComposedHomeFeedAsync(
        chipId: String,
        forceRefresh: Boolean,
        mode: HomeFeedCompositionMode,
        seed: Long,
    ): HomeFeedUi = loadHomeFeedAsync(chipId, forceRefresh)

    suspend fun loadNextHomeFeedPage(continuation: String): HomeFeedUi? = null
    /**
     * Canciones escuchadas hace al menos [minAgeDays] días según fechas reales locales.
     * Nunca inventa fechas: si no existen registros temporales fiables devuelve lista vacía.
     */
    fun forgottenFavoriteTracks(excludeIds: Set<String> = emptySet(), minAgeDays: Int = 90): List<TrackUi> =
        emptyList()
    fun toggleSpeedDialPin(itemId: String): Boolean = false
    fun searchSuggestions(query: String): SearchSuggestionsUi
    fun searchCatalog(query: String, category: SearchCategory): List<SearchHitUi>
    suspend fun searchSuggestionsAsync(query: String): SearchSuggestionsUi = searchSuggestions(query)
    suspend fun searchCatalogAsync(query: String, category: SearchCategory): List<SearchHitUi> =
        searchCatalog(query, category)
    suspend fun searchCatalogPageAsync(query: String, category: SearchCategory): SearchCatalogResultUi =
        SearchCatalogResultUi(hits = searchCatalogAsync(query, category))
    suspend fun lyrics(track: TrackUi): List<LyricLineUi>? = null
    suspend fun lyricOffsetMillis(trackId: String): Long = 0L
    fun setLyricOffsetMillis(trackId: String, offsetMillis: Long) = Unit
    fun recordSearch(query: String)
    fun removeRecentSearch(query: String)

    fun getTrack(id: String): TrackUi?
    fun getArtist(id: String): ArtistUi?
    fun getAlbum(id: String): AlbumUi?
    fun getPlaylist(id: String): PlaylistUi?

    fun tracksForAlbum(albumId: String): List<TrackUi>
    fun tracksForPlaylist(playlistId: String): List<TrackUi>
    fun tracksForArtist(artistId: String): List<TrackUi>
    fun albumsForArtist(artistId: String): List<AlbumUi>

    suspend fun loadAlbumDetail(id: String): AlbumDetail? =
        getAlbum(id)?.let { AlbumDetail(it, tracksForAlbum(id)) }

    suspend fun loadArtistDetail(id: String): ArtistDetail? =
        getArtist(id)?.let { ArtistDetail(it, tracksForArtist(id), albumsForArtist(id)) }

    suspend fun loadPlaylistDetail(id: String): PlaylistDetail? =
        getPlaylist(id)?.let { PlaylistDetail(it, tracksForPlaylist(id)) }

    suspend fun loadNextPlaylistPage(detail: PlaylistDetail): PlaylistDetail = detail

    fun toggleFavorite(trackId: String): Boolean
    /** Returns the persisted playlist, including its final ID, before tracks are added. */
    suspend fun createPlaylist(title: String, description: String, localOnly: Boolean = false): PlaylistUi
    /** True when the catalog mixes saved third-party playlists with user-owned playlists. */
    val filtersRemoteOwnedPlaylists: Boolean get() = false
    /** Returns normalized IDs (without `VL` prefix) of remote playlists the user can edit, or `null` on error. */
    suspend fun editablePlaylistIds(trackId: String): Set<String>? = null
    fun canAppendToPlaylist(playlist: PlaylistUi, track: TrackUi): Boolean = true
    suspend fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean = false
}

data class AlbumDetail(val album: AlbumUi, val tracks: List<TrackUi>)

data class ArtistDetail(val artist: ArtistUi, val topTracks: List<TrackUi>, val albums: List<AlbumUi>)

interface PlaylistDetailCursor

data class PlaylistDetail(
    val playlist: PlaylistUi,
    val tracks: List<TrackUi>,
    val cursor: PlaylistDetailCursor? = null,
)

/**
 * Contrato de reproducción alineado con `paint_core::playback_service::PlaybackService`.
 * En el futuro proyectará `PlaybackService::subscribe()` vía UniFFI.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackUiState>
    val errors: Flow<String> get() = emptyFlow()
    fun observePositionMillis(): Flow<Long> =
        state.map { it.positionSec * 1000L }.distinctUntilChanged()

    /** Five 40 ms RMS levels, one byte each, newest in the low byte. */
    fun observeWaveform(entryId: Long): Flow<Long> = emptyFlow()

    fun playTrack(track: TrackUi, queueAfter: List<TrackUi> = emptyList())
    fun playTracks(tracks: List<TrackUi>, startIndex: Int = 0, shuffle: Boolean = false)
    fun playNext(track: TrackUi)
    fun enqueue(track: TrackUi)
    fun enqueueAll(tracks: List<TrackUi>)

    fun togglePlayPause()
    fun stop() = Unit
    fun skipNext()
    fun skipPrevious()
    fun seekTo(seconds: Int)
    fun seekToMillis(positionMillis: Long) =
        seekTo((positionMillis / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

    fun cycleRepeatMode()
    fun setRepeatMode(mode: RepeatModeUi)
    fun toggleShuffle()
    fun setAutoplay(enabled: Boolean)
    fun setRadioMix(mixId: String?) = Unit

    fun removeFromQueue(entryId: Long)
    fun moveQueueItem(entryId: Long, moveUp: Boolean)
    fun playQueueEntry(entryId: Long)

    fun updateEqualizer(equalizer: EqualizerUi)
    fun setEqualizerPreset(preset: EqualizerPresetUi) = Unit
    fun refreshVolume() = Unit
    fun showVolumePanel() = Unit
    fun setCrossfadeMillis(durationMillis: Long) = Unit
    fun setPlaybackSpeed(speed: Float)
    fun setPreservePitch(enabled: Boolean)
    fun setPitchSemitones(semitones: Int) = Unit
    fun setSponsorBlockEnabled(enabled: Boolean) = Unit
    fun setNormalization(enabled: Boolean)
    fun setSleepTimer(minutes: Int?)

    fun tickOneSecond()
}

private val DefaultHomeRefreshTrigger: StateFlow<Int> = MutableStateFlow(0)
private val DefaultSavedAlbums: StateFlow<List<AlbumUi>> = MutableStateFlow(emptyList())
private val DefaultSavedArtists: StateFlow<List<ArtistUi>> = MutableStateFlow(emptyList())
private val DefaultLibrarySongs: StateFlow<List<TrackUi>> = MutableStateFlow(emptyList())
private val DefaultSpeedDialPinnedIds: StateFlow<Set<String>> = MutableStateFlow(emptySet())
private val DefaultLibrarySyncing: StateFlow<Boolean> = MutableStateFlow(false)
private val DefaultLibrarySyncError: StateFlow<String?> = MutableStateFlow(null)
private val DefaultDownloadsState: StateFlow<DownloadsUiState> = MutableStateFlow(DownloadsUiState())

/**
 * Contrato de autenticación de cuenta de YouTube Music alineado con `paint_core::auth`.
 * Nunca expone cookies ni credenciales a la capa de UI.
 */
interface AuthController {
    val state: StateFlow<AuthUiState>
    fun requestSignIn()
    fun signOut()
    fun clearError()
    fun selectChannel(pageId: String?) = Unit
}

/**
 * Contrato de preferencias de la aplicación (tema, modo sin conexión y caché).
 */
interface AppSettingsController {
    val state: StateFlow<AppSettingsUiState>
    val downloads: StateFlow<DownloadsUiState> get() = DefaultDownloadsState
    val downloadMessages: Flow<String> get() = emptyFlow()
    fun download(track: TrackUi) = Unit
    fun downloadTracks(tracks: List<TrackUi>) = tracks.forEach(::download)
    fun pauseDownload(mediaId: String) = Unit
    fun resumeDownload(mediaId: String) = Unit
    fun cancelDownload(mediaId: String) = Unit
    fun retryDownload(mediaId: String) = Unit
    fun pauseAllDownloads() = Unit
    fun resumeAllDownloads() = Unit
    fun cancelAllDownloads() = Unit
    fun removeDownload(track: TrackUi) = Unit
    fun setDownloadQuality(quality: DownloadQualityUi) = Unit
    fun setDownloadWifiOnly(wifiOnly: Boolean) = Unit
    fun setThemeMode(mode: ThemeModeUi)
    fun setOfflineMode(enabled: Boolean)
    fun clearOfflineCache()
    fun refreshStorage() = Unit
    fun setUserSourcesEnabled(enabled: Boolean) = Unit
    fun addUserSource(url: String) = Unit
    fun setUserSourceEnabled(id: String, enabled: Boolean) = Unit
    fun removeUserSource(id: String) = Unit
    fun clearUserSourceError() = Unit
    fun setSponsorBlockEnabled(enabled: Boolean) = Unit
    fun checkForUpdates(manual: Boolean = true) = Unit
    fun downloadAndInstallUpdate() = Unit
    fun openUpdateReleasePage() = Unit
    fun openInstallPermissionSettings() = Unit
    fun dismissUpdateBanner() = Unit
}

class InMemoryAppSettingsController(
    initial: AppSettingsUiState = AppSettingsUiState(),
) : AppSettingsController {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<AppSettingsUiState> = _state

    override fun setThemeMode(mode: ThemeModeUi) {
        _state.value = _state.value.copy(themeMode = mode)
    }

    override fun setOfflineMode(enabled: Boolean) {
        _state.value = _state.value.copy(
            offline = _state.value.offline.copy(offlineModeEnabled = enabled),
        )
    }

    override fun clearOfflineCache() {
        val current = _state.value
        val offline = current.offline
        if (!offline.canClearImageCache) return
        _state.value = current.copy(offline = offline.copy(cachedBytes = offline.audioBytes, imageCacheBytes = 0L))
    }

    override fun setUserSourcesEnabled(enabled: Boolean) {
        val current = _state.value
        _state.value = current.copy(userSources = current.userSources.copy(enabled = enabled))
    }

    override fun setUserSourceEnabled(id: String, enabled: Boolean) {
        val current = _state.value
        _state.value = current.copy(
            userSources = current.userSources.copy(
                sources = current.userSources.sources.map {
                    if (it.id == id) it.copy(enabled = enabled) else it
                },
            ),
        )
    }

    override fun removeUserSource(id: String) {
        val current = _state.value
        _state.value = current.copy(
            userSources = current.userSources.copy(
                sources = current.userSources.sources.filterNot { it.id == id },
            ),
        )
    }

    override fun addUserSource(url: String) {
        val current = _state.value
        val clean = url.trim().trimEnd('/').removeSuffix("/manifest.json")
        if (clean.isBlank()) return
        val host = clean.substringAfter("://", clean).substringBefore("/")
        val id = host.lowercase().replace(Regex("[^a-z0-9-]"), "-").trim('-').ifBlank { "source" }
        val updated = current.userSources.sources.filterNot { it.id == id } +
            UserSourceUi(id = id, name = host, host = host, enabled = true)
        _state.value = current.copy(
            userSources = current.userSources.copy(sources = updated, errorMessage = null),
        )
    }

    override fun clearUserSourceError() {
        val current = _state.value
        _state.value = current.copy(userSources = current.userSources.copy(errorMessage = null))
    }

    override fun setSponsorBlockEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(sponsorBlockEnabled = enabled)
    }
}
