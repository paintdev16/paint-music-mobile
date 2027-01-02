package com.example.paintmusic.bridge

import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import com.example.paintmusic.core.bridge.AlbumDetail
import com.example.paintmusic.core.bridge.ArtistDetail
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.bridge.PlaylistDetail
import com.example.paintmusic.core.bridge.PlaylistDetailCursor
import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.HomeChipUi
import com.example.paintmusic.core.model.HomeFeedCompositionMode
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionType
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.LyricLineUi
import com.example.paintmusic.feature.home.classifyHomeSection
import com.example.paintmusic.feature.home.isMixTitle
import com.example.paintmusic.core.model.LyricWordUi
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.PodcastEpisodeUi
import com.example.paintmusic.core.model.PodcastShowUi
import com.example.paintmusic.core.model.SearchCatalogResultUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchFeaturedUi
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.SearchRowUi
import com.example.paintmusic.core.model.SearchSectionUi
import com.example.paintmusic.core.model.SearchSuggestionsUi
import com.example.paintmusic.core.model.TrackUi
import com.paintcore.CatalogItem
import com.paintcore.CatalogItemType
import com.paintcore.CatalogRow
import com.paintcore.LibraryKind
import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import com.paintcore.PlaylistContinuation
import com.paintcore.RichHomeFeed
import com.paintcore.RichHomeSection
import com.paintcore.SuggestedTrackKind
import com.paintcore.Thumbnail
import com.paintcore.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import com.paintcore.SearchCategory as SdkSearchCategory

/**
 * Conecta el catálogo Android con [PaintCoreSdk] (búsqueda, sugerencias, inicio, álbumes,
 * artistas y playlists) y conserva en [PaintCoreNative] las funciones aún no expuestas por
 * el SDK (letras y radio), además del fallback para API 24-25.
 */
internal class AndroidPaintCoreCatalogGateway(
    private val sdk: PaintCoreSdk?,
    private val streams: AndroidStreamResolver,
    private val fallback: FakeCatalogGateway = FakeCatalogGateway(),
    private val library: AndroidPaintMusicLibrary? = null,
    private val scope: CoroutineScope? = null,
) : CatalogGateway by fallback {

    var onAuthError: ((String) -> Unit)? = null

    @Volatile
    private var activeSession: Any? = null
    @Volatile
    private var pinsSyncedToCore = false
    private val authenticated get() = activeSession != null
    private val playlistWrites = Mutex()

    private val _homeRefreshTrigger = MutableStateFlow(0)
    override val homeRefreshTrigger: StateFlow<Int> = _homeRefreshTrigger.asStateFlow()

    private val _homeChipsFlow = MutableStateFlow<List<HomeChipUi>>(fallback.homeChips)
    override val homeChips: List<HomeChipUi> get() = _homeChipsFlow.value
    override val homeChipsFlow: StateFlow<List<HomeChipUi>> = _homeChipsFlow.asStateFlow()

    private data class PendingFavoriteMutation(val value: Boolean, val token: Long)

    private val remoteFavoriteIds = MutableStateFlow<Set<String>>(emptySet())
    private val remoteFavoritesLoaded = MutableStateFlow(false)
    private val pendingFavoriteMutations = ConcurrentHashMap<String, PendingFavoriteMutation>()
    private var favoriteMutationCounter = 0L
    private var favoritesRefreshJob: Job? = null
    private val remoteSavedPlaylists = MutableStateFlow<List<PlaylistUi>>(emptyList())
    private val confirmedSessionPlaylistIds = ConcurrentHashMap.newKeySet<String>()
    private val remoteOwnedPlaylistIds = MutableStateFlow<Set<String>>(emptySet())
    private var remoteOwnedLoaded = false
    private val remoteSavedAlbums = MutableStateFlow<List<AlbumUi>>(emptyList())
    private val remoteLibrarySongs = MutableStateFlow<List<TrackUi>>(emptyList())
    private val remoteLibraryArtists = MutableStateFlow<List<ArtistUi>>(emptyList())
    private val _librarySyncing = MutableStateFlow(false)
    private val _librarySyncError = MutableStateFlow<String?>(null)
    private var librarySyncJob: Job? = null
    private var librarySyncToken = 0L
    private data class PendingRemoteTrack(val track: TrackUi, val addedAtMs: Long)

    private val remoteHistory = MutableStateFlow<List<TrackUi>>(emptyList())
    private val pendingRemoteTracks = LinkedHashMap<String, PendingRemoteTrack>()
    private var historyRefreshJob: Job? = null

    private data class LyricsLookup(
        val videoId: String,
        val title: String,
        val artist: String,
        val album: String?,
        val durationSec: Int,
    )

    private data class RemotePlaylistCursor(
        val requestedId: String,
        val continuation: PlaylistContinuation,
        val consumed: Set<PlaylistContinuation> = emptySet(),
    ) : PlaylistDetailCursor

    private val dynamicTracks = ConcurrentHashMap<String, TrackUi>()
    private val durations = mutableStateMapOf<String, Int>()
    override val trackDurations: Map<String, Int> get() = durations
    private val dynamicArtists = ConcurrentHashMap<String, ArtistUi>()
    private val dynamicAlbums = ConcurrentHashMap<String, AlbumUi>()
    private val dynamicPlaylists = ConcurrentHashMap<String, PlaylistUi>()
    private data class CachedHomeEntry(val feed: HomeFeedUi, val cachedAtMs: Long)
    private val homeFeedCache = ConcurrentHashMap<String, CachedHomeEntry>()
    private val lyricsCache = LruCache<LyricsLookup, List<LyricLineUi>>(24)

    override val isAuthenticatedCatalog: Boolean get() = authenticated

    override val speedDialPinnedIds: StateFlow<Set<String>> =
        library?.speedDialPinnedIds ?: fallback.speedDialPinnedIds

    override fun toggleSpeedDialPin(itemId: String): Boolean {
        val lib = library ?: return false
        val pinned = lib.toggleSpeedDialPin(itemId)
        homeFeedCache.clear()
        syncSpeedDialPinsToCore()
        return pinned
    }

    private fun syncSpeedDialPinsToCore() {
        val instance = sdk ?: return
        val lib = library ?: return
        val pins = lib.speedDialPinnedIdList()
        scope?.launch(Dispatchers.IO) {
            try {
                instance.setSpeedDialPins(pins)
            } catch (_: UnsatisfiedLinkError) {
                // Ignorado si una librería nativa anterior aún no expone nativeSetSpeedDialPins.
            } catch (_: Exception) {
                // Conserva los pines persistidos localmente para el próximo intento.
            }
        }
    }

    override fun forgottenFavoriteTracks(excludeIds: Set<String>, minAgeDays: Int): List<TrackUi> =
        library?.forgottenFavoriteCandidates(minAgeDays = minAgeDays, excludeIds = excludeIds).orEmpty()

    override val favoriteTrackIds: StateFlow<Set<String>> = if (scope != null) {
        combine(
            library?.favoriteTrackIds ?: fallback.favoriteTrackIds,
            remoteFavoriteIds,
            remoteFavoritesLoaded,
        ) { local, remote, loaded ->
            when {
                !authenticated -> local
                // Una vez cargados todos los favoritos remotos, YouTube Music es la fuente de verdad
                // para los IDs de YouTube, preservando favoritos de archivos locales.
                loaded -> remote + local.filterNot(::isYoutubeVideoId)
                else -> remote + local
            }
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = (library?.favoriteTrackIds ?: fallback.favoriteTrackIds).value,
        )
    } else {
        library?.favoriteTrackIds ?: fallback.favoriteTrackIds
    }

    override val recentSearches get() = library?.recentSearches ?: fallback.recentSearches

    override val savedPlaylists: StateFlow<List<PlaylistUi>> = if (scope != null) {
        combine(library?.savedPlaylists ?: fallback.savedPlaylists, remoteSavedPlaylists) { local, remote ->
            if (authenticated) (remote + local).distinctBy { it.id } else local
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = (library?.savedPlaylists ?: fallback.savedPlaylists).value,
        )
    } else {
        library?.savedPlaylists ?: fallback.savedPlaylists
    }

    override val savedAlbums: StateFlow<List<AlbumUi>> = remoteSavedAlbums.asStateFlow()
    override val savedArtists: StateFlow<List<ArtistUi>> = if (scope != null) {
        combine(
            remoteLibraryArtists,
            library?.favoriteTrackIds ?: fallback.favoriteTrackIds,
            library?.listeningHistory ?: MutableStateFlow(emptyList()),
        ) { remote, _, _ ->
            mergeArtists(remote)
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = mergeArtists(remoteLibraryArtists.value),
        )
    } else {
        MutableStateFlow(mergeArtists(remoteLibraryArtists.value))
    }
    override val librarySongs: StateFlow<List<TrackUi>> = remoteLibrarySongs.asStateFlow()
    override val librarySyncing: StateFlow<Boolean> = _librarySyncing.asStateFlow()
    override val librarySyncError: StateFlow<String?> = _librarySyncError.asStateFlow()

    override val listeningHistory: StateFlow<List<TrackUi>>? = if (scope != null && library != null) {
        combine(library.listeningHistory, remoteHistory) { local, remote ->
            if (authenticated && remote.isNotEmpty()) {
                (remote + local).distinctBy { it.id }
            } else {
                local
            }
        }.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = library.listeningHistory.value,
        )
    } else {
        library?.listeningHistory
    }

    override val supportsLocalPlaylistEdits get() = library != null

    override fun refreshLibrary(force: Boolean) {
        val coroutineScope = scope ?: return
        if (!authenticated || sdk == null) {
            _librarySyncError.value = null
            return
        }
        if (!force && _librarySyncing.value) return
        librarySyncJob?.cancel()
        librarySyncJob = coroutineScope.launch {
            syncAccountLibrary()
        }
    }

    suspend fun onAuthStateChanged(isAuthenticated: Boolean) {
        activeSession = if (isAuthenticated) Any() else null
        librarySyncJob?.cancel()
        librarySyncJob = null
        historyRefreshJob?.cancel()
        favoritesRefreshJob?.cancel()
        confirmedSessionPlaylistIds.clear()
        remoteSavedPlaylists.value = emptyList()
        remoteOwnedPlaylistIds.value = emptySet()
        remoteOwnedLoaded = false
        _librarySyncError.value = null
        _librarySyncing.value = false
        _homeChipsFlow.value = fallback.homeChips
        homeFeedCache.clear()
        pinsSyncedToCore = false
        _homeRefreshTrigger.update { it + 1 }
        if (isAuthenticated) {
            syncSpeedDialPinsToCore()
            syncAccountLibrary()
        } else {
            pendingFavoriteMutations.clear()
            synchronized(pendingRemoteTracks) { pendingRemoteTracks.clear() }
            remoteFavoritesLoaded.value = false
            remoteFavoriteIds.value = emptySet()
            remoteSavedAlbums.value = emptyList()
            remoteLibrarySongs.value = emptyList()
            remoteLibraryArtists.value = emptyList()
            remoteHistory.value = emptyList()
        }
    }

    fun recordRemotePlayback(track: TrackUi) {
        val validYt = isYoutubeVideoId(track.id)
        Log.i(TAG, "recordRemotePlayback id=${track.id} auth=$authenticated validYt=$validYt")
        if (!authenticated || !validYt) return
        val now = android.os.SystemClock.elapsedRealtime()
        synchronized(pendingRemoteTracks) {
            pendingRemoteTracks.remove(track.id)
            pendingRemoteTracks[track.id] = PendingRemoteTrack(track, now)
            prunePendingLocked(now, PENDING_HISTORY_TTL_MS)
        }
        remoteHistory.update { current ->
            listOf(track) + current.filterNot { it.id == track.id }
        }
        refreshRemoteHistory(delayMs = 10_000L)
    }

    fun refreshRemoteHistory(delayMs: Long = 0L, authoritative: Boolean = false) {
        val instance = sdk ?: return
        val coroutineScope = scope ?: return
        val session = activeSession ?: return
        historyRefreshJob?.cancel()
        historyRefreshJob = coroutineScope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (session !== activeSession) return@launch
            loadAllRemoteHistory(instance, session, authoritative = authoritative, maxPages = 1)
        }
    }

    private suspend fun loadAllRemoteHistory(
        instance: PaintCoreSdk,
        session: Any,
        authoritative: Boolean,
        maxPages: Int,
    ): Result<Unit> {
        val collected = mutableListOf<TrackUi>()
        val seenTokens = mutableSetOf<String>()
        var continuation: String? = null
        var pageCount = 0
        try {
            while (pageCount < maxPages) {
                if (session !== activeSession) return Result.success(Unit)
                val page = instance.playbackHistory(continuation)
                if (session !== activeSession) return Result.success(Unit)
                pageCount++
                collected.addAll(page.tracks.map { mapSdkTrack(it) })
                val next = page.continuation?.takeIf { it.isNotBlank() }
                if (next == null || !seenTokens.add(next)) break
                continuation = next
            }
            val server = collected.distinctBy { it.id }
            publishRemoteHistory(server, authoritative, pageCount)
            return Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (session !== activeSession) return Result.success(Unit)
            Log.w(TAG, "No se pudo actualizar el historial remoto: ${error.message}")
            if (pageCount == 0) {
                handleSdkFailure(error)
                return Result.failure(error)
            }
            val server = collected.distinctBy { it.id }
            if (server.isNotEmpty()) {
                publishRemoteHistory(server, authoritative, pageCount)
            }
            return Result.success(Unit)
        }
    }

    private fun publishRemoteHistory(server: List<TrackUi>, authoritative: Boolean, pageCount: Int) {
        val serverIds = server.mapTo(mutableSetOf()) { it.id }
        val now = android.os.SystemClock.elapsedRealtime()
        val ttlMs = if (authoritative) PENDING_AUTH_GRACE_MS else PENDING_HISTORY_TTL_MS
        val stillPending = synchronized(pendingRemoteTracks) {
            serverIds.forEach { pendingRemoteTracks.remove(it) }
            prunePendingLocked(now, ttlMs)
            pendingRemoteTracks.values.map { it.track }.reversed()
        }
        Log.i(
            TAG,
            "refreshRemoteHistory auth=$authoritative pages=$pageCount server=${server.size} pending=${stillPending.size} serverTop=${server.firstOrNull()?.id}",
        )
        remoteHistory.value = if (stillPending.isEmpty()) {
            server
        } else {
            (stillPending + server).distinctBy { it.id }
        }
    }

    private suspend fun loadAllLibraryCollection(
        instance: PaintCoreSdk,
        session: Any,
        token: Long,
        kind: LibraryKind,
        onPage: (List<com.paintcore.LibraryCollectionItemModel>) -> Unit,
    ): Result<Unit> {
        val accumulated = mutableListOf<com.paintcore.LibraryCollectionItemModel>()
        val seenCursors = mutableSetOf<Long>()
        var cursorId: Long? = null
        var pageCount = 0
        try {
            while (pageCount < MAX_LIBRARY_PAGES) {
                if (session !== activeSession || token != librarySyncToken) return Result.success(Unit)
                val page = instance.libraryCollection(kind, cursorId)
                if (session !== activeSession || token != librarySyncToken) return Result.success(Unit)
                pageCount++
                if (page.items.isNotEmpty()) {
                    accumulated.addAll(page.items)
                    onPage(accumulated.toList())
                } else if (pageCount == 1) {
                    onPage(emptyList())
                }
                val next = page.cursorId?.takeIf { it >= 0L }
                if (next == null || !seenCursors.add(next)) break
                cursorId = next
            }
            return Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (session !== activeSession) return Result.success(Unit)
            Log.w(TAG, "No se pudo sincronizar biblioteca (${kind.name}): ${error.message}")
            if (pageCount == 0) {
                handleSdkFailure(error)
                return Result.failure(error)
            }
            return Result.success(Unit)
        }
    }

    private fun prunePendingLocked(nowMs: Long, ttlMs: Long) {
        val iterator = pendingRemoteTracks.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value.addedAtMs > ttlMs) iterator.remove()
        }
        while (pendingRemoteTracks.size > MAX_PENDING_REMOTE_TRACKS) {
            val oldest = pendingRemoteTracks.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
    }

    private suspend fun syncAccountLibrary() {
        val instance = sdk ?: return
        val session = activeSession ?: return
        val token = ++librarySyncToken
        _librarySyncing.value = true
        _librarySyncError.value = null
        val failedSections = mutableListOf<String>()
        try {
            coroutineScope {
                val favsJob = async { loadAllRemoteFavorites(instance, session) }
                val playlistsJob = async {
                    runCatching { instance.savedPlaylists() }
                        .onSuccess { summaries ->
                            if (session !== activeSession || token != librarySyncToken) return@onSuccess
                            val mapped = summaries.map { summary ->
                                val existing = dynamicPlaylists[summary.browseId]
                                val cleanId = summary.browseId.removePrefix("VL")
                                confirmedSessionPlaylistIds.remove(cleanId)
                                PlaylistUi(
                                    id = summary.browseId,
                                    title = summary.title,
                                    author = existing?.author ?: "YouTube Music",
                                    description = existing?.description ?: "Playlist de tu cuenta",
                                    palette = paletteFor(summary.browseId),
                                    trackIds = existing?.trackIds.orEmpty(),
                                    thumbnailUrl = existing?.thumbnailUrl,
                                    isUserSaved = true,
                                ).also { dynamicPlaylists[it.id] = it }
                            }
                            remoteSavedPlaylists.update { previous ->
                                val pendingCreated = previous.filter {
                                    it.id.removePrefix("VL") in confirmedSessionPlaylistIds
                                }
                                (pendingCreated + mapped).distinctBy { it.id.removePrefix("VL") }
                            }
                        }
                        .onFailure { error ->
                            if (error is CancellationException) throw error
                            if (session === activeSession && token == librarySyncToken) {
                                Log.w(TAG, "No se pudieron sincronizar playlists: ${error.message}")
                                handleSdkFailure(error)
                            }
                        }
                }
                val albumsJob = async {
                    loadAllLibraryCollection(instance, session, token, LibraryKind.Albums) { items ->
                        val mapped = items.map { item ->
                            val existing = dynamicAlbums[item.id]
                            val album = AlbumUi(
                                id = item.id,
                                title = item.title,
                                artistName = item.artists.joinToString(", ").ifEmpty {
                                    existing?.artistName ?: "YouTube Music"
                                },
                                artistId = existing?.artistId.orEmpty(),
                                year = existing?.year.orEmpty(),
                                subtitle = existing?.subtitle?.takeIf { it.isNotBlank() } ?: "Álbum guardado",
                                palette = paletteFor(item.id),
                                trackIds = existing?.trackIds.orEmpty(),
                                thumbnailUrl = bestThumbnailUrl(item.thumbnails) ?: existing?.thumbnailUrl,
                            )
                            dynamicAlbums[album.id] = album
                            album
                        }.distinctBy { it.id }
                        remoteSavedAlbums.value = mapped
                    }
                }
                val songsJob = async {
                    loadAllLibraryCollection(instance, session, token, LibraryKind.Songs) { items ->
                        val favIds = favoriteTrackIds.value
                        val mapped = items.mapNotNull { item ->
                            val sdkTrack = item.track
                            if (sdkTrack != null) {
                                mapSdkTrack(
                                    track = sdkTrack,
                                    fallbackDurationSec = (item.durationSeconds ?: 0L).toInt(),
                                )
                            } else if (item.id.isNotBlank()) {
                                cacheTrack(
                                    TrackUi(
                                        id = item.id,
                                        title = item.title,
                                        artistName = item.artists.joinToString(", ").ifEmpty { "YouTube Music" },
                                        artistId = "yt_art_${item.id}",
                                        albumTitle = "Biblioteca",
                                        albumId = "yt_alb_${item.id}",
                                        durationSec = (item.durationSeconds ?: 0L).toInt(),
                                        playCountText = "En tu biblioteca",
                                        palette = paletteFor(item.id),
                                        thumbnailUrl = bestThumbnailUrl(item.thumbnails),
                                        isFavorite = item.id in favIds,
                                        primaryArtistName = item.artists.firstOrNull(),
                                    ),
                                )
                            } else {
                                null
                            }
                        }.distinctBy { it.id }
                        remoteLibrarySongs.value = mapped
                    }
                }
                val historyJob = async {
                    loadAllRemoteHistory(
                        instance = instance,
                        session = session,
                        authoritative = true,
                        maxPages = MAX_HISTORY_PAGES,
                    )
                }
                val artistsJob = async {
                    loadAllLibraryCollection(instance, session, token, LibraryKind.Artists) { items ->
                        val mapped = items.map { item ->
                            val existing = dynamicArtists[item.id]
                            val artist = ArtistUi(
                                id = item.id,
                                name = item.title,
                                monthlyListeners = existing?.monthlyListeners?.takeIf { it.isNotBlank() }
                                    ?: "En tu biblioteca",
                                bio = existing?.bio?.takeIf { it.isNotBlank() }
                                    ?: "Artista de tu biblioteca de YouTube Music",
                                palette = paletteFor(item.id),
                                topTrackIds = existing?.topTrackIds.orEmpty(),
                                albumIds = existing?.albumIds.orEmpty(),
                                thumbnailUrl = bestThumbnailUrl(item.thumbnails) ?: existing?.thumbnailUrl,
                            )
                            dynamicArtists[artist.id] = artist
                            artist
                        }.distinctBy { it.id }
                        remoteLibraryArtists.value = mapped
                    }
                }

                if (!favsJob.await()) failedSections.add("Me gusta")
                if (playlistsJob.await().isFailure) failedSections.add("playlists")
                if (albumsJob.await().isFailure) failedSections.add("álbumes")
                if (songsJob.await().isFailure) failedSections.add("canciones")
                if (artistsJob.await().isFailure) failedSections.add("artistas")
                if (historyJob.await().isFailure) failedSections.add("historial")
            }

            if (session === activeSession && token == librarySyncToken && failedSections.isNotEmpty()) {
                _librarySyncError.value = if (failedSections.size >= 4) {
                    "No se pudo sincronizar tu biblioteca. Revisa tu conexión e inténtalo de nuevo."
                } else {
                    "No se pudo actualizar: ${failedSections.joinToString(", ")}."
                }
            }
        } finally {
            if (token == librarySyncToken) {
                _librarySyncing.value = false
            }
        }
    }

    private fun mergeArtists(remote: List<ArtistUi>): List<ArtistUi> {
        val accountArtists = if (authenticated) remote else emptyList()
        val savedArtists = if (library == null) {
            fallback.allArtists()
        } else {
            (library.favoriteTracks() + library.listeningHistory.value).mapNotNull { track ->
                track.artistId.takeIf { it.isNotBlank() && !it.startsWith("yt_art_") }?.let { id ->
                    dynamicArtists[id] ?: ArtistUi(id, track.artistName, "", "", track.palette, emptyList(), emptyList())
                }
            }
        }
        return (accountArtists + savedArtists).distinctBy { it.id }
    }

    private fun handleSdkFailure(error: Throwable, session: Any? = activeSession) {
        if (session == null || session !== activeSession) return
        if (error is PaintCoreException) {
            onAuthError?.invoke(error.code)
        }
    }

    override fun allTracks(): List<TrackUi> =
        (dynamicTracks.values + (library?.favoriteTracks() ?: fallback.allTracks())).distinctBy { it.id }

    override fun allPlaylists(): List<PlaylistUi> = savedPlaylists.value

    override fun allArtists(): List<ArtistUi> = savedArtists.value

    override fun recordSearch(query: String) {
        if (library != null) library.recordSearch(query) else fallback.recordSearch(query)
    }

    override fun removeRecentSearch(query: String) {
        if (library != null) library.removeRecentSearch(query) else fallback.removeRecentSearch(query)
    }

    fun refreshRemoteFavorites() {
        val instance = sdk ?: return
        val coroutineScope = scope ?: return
        val session = activeSession ?: return
        favoritesRefreshJob?.cancel()
        favoritesRefreshJob = coroutineScope.launch {
            loadAllRemoteFavorites(instance, session)
        }
    }

    private suspend fun loadAllRemoteFavorites(instance: PaintCoreSdk, session: Any): Boolean {
        val collected = linkedSetOf<String>()
        val seenTokens = mutableSetOf<String>()
        var continuation: String? = null
        var pageCount = 0
        var reachedEnd = false
        try {
            while (pageCount < MAX_FAVORITE_PAGES) {
                if (session !== activeSession) return true
                val page = instance.favoriteTracks(continuation)
                if (session !== activeSession) return true
                pageCount++
                val mapped = page.tracks.map { mapSdkTrack(it) }
                mapped.forEach { collected.add(it.id) }
                remoteFavoriteIds.value = applyPendingFavoriteMutations(collected)
                val next = page.continuation?.takeIf { it.isNotBlank() }
                if (next == null) {
                    reachedEnd = true
                    break
                }
                if (!seenTokens.add(next)) break
                continuation = next
            }
            if (session === activeSession && reachedEnd) {
                // Solo marcamos la fuente remota como completa cuando YouTube Music devolvió todas las páginas.
                remoteFavoritesLoaded.value = true
                remoteFavoriteIds.value = applyPendingFavoriteMutations(collected)
            }
            return true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (session === activeSession) {
                Log.w(TAG, "No se pudieron sincronizar todos los favoritos remotos: ${error.message}")
                if (pageCount == 0) {
                    handleSdkFailure(error)
                    return false
                }
            }
            return true
        }
    }

    private fun applyPendingFavoriteMutations(base: Set<String>): Set<String> {
        if (pendingFavoriteMutations.isEmpty()) return base.toSet()
        val merged = base.toMutableSet()
        pendingFavoriteMutations.forEach { (id, mutation) ->
            if (mutation.value) merged.add(id) else merged.remove(id)
        }
        return merged
    }

    override fun toggleFavorite(trackId: String): Boolean {
        val added = if (authenticated && isYoutubeVideoId(trackId)) {
            val session = activeSession
            val wasRemoteFav = trackId in remoteFavoriteIds.value
            val wasLocalFav = library?.favoriteTrackIds?.value?.contains(trackId) == true
            val currentlyFav = trackId in favoriteTrackIds.value
            val nextFav = !currentlyFav
            val token = ++favoriteMutationCounter
            pendingFavoriteMutations[trackId] = PendingFavoriteMutation(nextFav, token)

            remoteFavoriteIds.update { current ->
                if (nextFav) current + trackId else current - trackId
            }
            if (library != null) {
                if (!nextFav) {
                    library.removeFavoriteById(trackId)
                } else if (!wasLocalFav) {
                    getTrack(trackId)?.let(library::toggleFavorite)
                }
            }
            val instance = sdk
            if (instance != null && scope != null) {
                scope.launch {
                    try {
                        instance.setFavorite(trackId, nextFav)
                        if (pendingFavoriteMutations[trackId]?.token == token) {
                            pendingFavoriteMutations.remove(trackId)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (session === activeSession && pendingFavoriteMutations[trackId]?.token == token) {
                            pendingFavoriteMutations.remove(trackId)
                            remoteFavoriteIds.update { current ->
                                if (wasRemoteFav) current + trackId else current - trackId
                            }
                            if (library != null) {
                                if (!wasLocalFav) {
                                    library.removeFavoriteById(trackId)
                                } else if (trackId !in library.favoriteTrackIds.value) {
                                    getTrack(trackId)?.let(library::toggleFavorite)
                                }
                            }
                        }
                        handleSdkFailure(error)
                    }
                }
            }
            nextFav
        } else if (library == null) {
            fallback.toggleFavorite(trackId)
        } else {
            val track = getTrack(trackId)
            if (track == null) {
                library.removeFavoriteById(trackId)
                return false
            }
            library.toggleFavorite(track)
        }
        return added
    }

    override suspend fun createPlaylist(
        title: String,
        description: String,
        localOnly: Boolean,
    ): PlaylistUi {
        val cleanedTitle = title.trim()
        require(cleanedTitle.isNotEmpty())
        val session = activeSession
        if (localOnly || session == null) {
            return checkNotNull(library).createPlaylist(cleanedTitle, description)
        }
        return playlistWrites.withLock {
            val created = playlistRequest(session) { it.createPlaylist(cleanedTitle) }
            val playlist = PlaylistUi(
                id = created.browseId,
                title = created.title,
                description = description.trim().ifEmpty { "Playlist de tu cuenta" },
                author = "YouTube Music",
                palette = paletteFor(created.browseId),
                trackIds = emptyList(),
                isUserSaved = true,
            )
            val cleanId = playlist.id.removePrefix("VL")
            dynamicPlaylists[playlist.id] = playlist
            confirmedSessionPlaylistIds.add(cleanId)
            remoteOwnedPlaylistIds.update { it + cleanId }
            remoteSavedPlaylists.update { items ->
                listOf(playlist) + items.filterNot { it.id == playlist.id }
            }
            playlist
        }
    }

    override val filtersRemoteOwnedPlaylists: Boolean get() = true

    override suspend fun editablePlaylistIds(trackId: String): Set<String>? {
        val session = activeSession ?: return emptySet()
        val instance = sdk ?: return emptySet()
        if (!isYoutubeVideoId(trackId)) return remoteOwnedPlaylistIds.value
        return try {
            val owned = playlistRequest(session) { it.editablePlaylists(trackId) }
            val normalizedIds = owned.mapTo(mutableSetOf()) { it.browseId.removePrefix("VL") }
            // Conserva playlists recién creadas durante la sesión aunque YouTube tarde en reflejarlas.
            val mergedIds = remoteOwnedPlaylistIds.value + normalizedIds
            remoteOwnedPlaylistIds.value = mergedIds
            remoteOwnedLoaded = true
            val missing = owned.filter { summary ->
                remoteSavedPlaylists.value.none { it.id.removePrefix("VL") == summary.browseId.removePrefix("VL") }
            }.map { summary ->
                dynamicPlaylists[summary.browseId] ?: PlaylistUi(
                    id = summary.browseId,
                    title = summary.title,
                    author = "YouTube Music",
                    description = "Playlist de tu cuenta",
                    palette = paletteFor(summary.browseId),
                    trackIds = emptyList(),
                    isUserSaved = true,
                ).also { dynamicPlaylists[it.id] = it }
            }
            if (missing.isNotEmpty()) {
                remoteSavedPlaylists.update { existing ->
                    (existing + missing).distinctBy { it.id.removePrefix("VL") }
                }
            }
            mergedIds
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("PaintCoreCatalog", "No se pudieron obtener las playlists propias: ${error.message}")
            if (remoteOwnedLoaded) remoteOwnedPlaylistIds.value else null
        }
    }

    override fun canAppendToPlaylist(playlist: PlaylistUi, track: TrackUi): Boolean =
        if (playlist.id.startsWith("pl_local_")) {
            library != null
        } else {
            authenticated && sdk != null &&
                !track.id.startsWith("local-") && isYoutubeVideoId(track.id) &&
                playlist.id.removePrefix("VL") in remoteOwnedPlaylistIds.value
        }

    override suspend fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean {
        if (playlistId.startsWith("pl_local_")) {
            return checkNotNull(library).appendToPlaylist(playlistId, withKnownDuration(track))
        }
        val session = checkNotNull(activeSession)
        return playlistWrites.withLock {
            val playlist = remoteSavedPlaylists.value.firstOrNull { it.id == playlistId }
                ?: error("La playlist ya no está en tu biblioteca")
            require(canAppendToPlaylist(playlist, track))
            val detail = dynamicPlaylists[playlistId] ?: playlist
            if (track.id in playlist.trackIds || track.id in detail.trackIds) return@withLock false

            // The catalog uses VL-prefixed browse IDs. Edits take the underlying playlist ID.
            playlistRequest(session) { it.addTrackToPlaylist(playlistId.removePrefix("VL"), track.id) }
            val updated = detail.copy(trackIds = detail.trackIds + track.id)
            cachePlaylistDetail(playlistId, updated)
            true
        }
    }

    private suspend fun <T> playlistRequest(session: Any, request: suspend (PaintCoreSdk) -> T): T {
        check(session === activeSession)
        val result = try {
            request(checkNotNull(sdk))
        } catch (error: PaintCoreException) {
            if (session === activeSession) handleSdkFailure(error)
            throw error
        }
        check(session === activeSession)
        return result
    }

    override fun getTrack(id: String): TrackUi? =
        dynamicTracks[id] ?: library?.getTrack(id) ?: fallback.getTrack(id)
    override fun getArtist(id: String): ArtistUi? = dynamicArtists[id] ?: fallback.getArtist(id)
    override fun getAlbum(id: String): AlbumUi? = dynamicAlbums[id] ?: fallback.getAlbum(id)
    override fun getPlaylist(id: String): PlaylistUi? =
        library?.getPlaylist(id) ?: dynamicPlaylists[id] ?: fallback.getPlaylist(id)

    override val searchCategories: List<SearchCategory>
        get() = when {
            sdk != null -> listOf(
                SearchCategory.ALL,
                SearchCategory.SONGS,
                SearchCategory.VIDEOS,
                SearchCategory.ARTISTS,
                SearchCategory.ALBUMS,
                SearchCategory.PLAYLISTS,
                SearchCategory.PODCASTS,
                SearchCategory.EPISODES,
            )
            PaintCoreNative.isLoaded -> super<CatalogGateway>.searchCategories + SearchCategory.VIDEOS
            else -> super<CatalogGateway>.searchCategories
        }

    override fun tracksForAlbum(albumId: String): List<TrackUi> =
        getAlbum(albumId)?.trackIds.orEmpty().mapNotNull(::getTrack)

    override fun tracksForPlaylist(playlistId: String): List<TrackUi> =
        getPlaylist(playlistId)?.trackIds.orEmpty().mapNotNull(::getTrack)

    override fun tracksForArtist(artistId: String): List<TrackUi> =
        getArtist(artistId)?.topTrackIds.orEmpty().mapNotNull(::getTrack)

    override fun albumsForArtist(artistId: String): List<AlbumUi> =
        getArtist(artistId)?.albumIds.orEmpty().mapNotNull(::getAlbum)

    private fun withKnownDuration(track: TrackUi): TrackUi {
        val seconds = durations[track.id] ?: library?.durationFor(track.id) ?: return track
        return if (seconds == track.durationSec) track else track.copy(durationSec = seconds)
    }

    @Synchronized
    fun cacheTrack(track: TrackUi): TrackUi {
        val existingMood = dynamicTracks[track.id]?.moodTag?.takeIf { it.startsWith("mood-") }
        val merged = withKnownDuration(track).let {
            if (!it.moodTag.startsWith("mood-") && existingMood != null) {
                it.copy(moodTag = existingMood)
            } else {
                it
            }
        }
        dynamicTracks[track.id] = merged
        if (merged.durationSec > 0 && durations[track.id] == null) {
            durations[track.id] = merged.durationSec
            library?.updateDuration(track.id, merged.durationSec)
        }
        return merged
    }

    @Synchronized
    fun updateTrackDuration(trackId: String, durationSec: Int) {
        if (durationSec <= 0 || durations[trackId] == durationSec) return
        durations[trackId] = durationSec
        dynamicTracks.computeIfPresent(trackId) { _, existing ->
            if (existing.durationSec == durationSec) existing else existing.copy(durationSec = durationSec)
        }
        library?.updateDuration(trackId, durationSec)
    }

    override fun recentRecommendationIds(chipId: String): List<String> =
        library?.recentRecommendationIds(chipId) ?: fallback.recentRecommendationIds(chipId)

    override fun saveRecommendationIds(chipId: String, ids: List<String>) {
        library?.saveRecommendationIds(chipId, ids) ?: fallback.saveRecommendationIds(chipId, ids)
    }

    override suspend fun relatedHomeTracks(seed: String): List<TrackUi> {
        if (!isYoutubeVideoId(seed)) return emptyList()
        return radio(seed, 0L).tracks.filterNot { it.id == seed }
    }

    override suspend fun mixRadio(seed: String): List<TrackUi> {
        if (!isYoutubeVideoId(seed)) return emptyList()
        // El mood en caché puede proceder de una visita anterior a otra categoría.
        return withContext(Dispatchers.IO) { songRadio(seed, 0L, songsOnly = true).tracks }
    }

    override val supportsServerHomeComposition: Boolean get() = true

    override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi =
        loadComposedHomeFeedAsync(chipId, forceRefresh, HomeFeedCompositionMode.PERSONALIZED, 0L)

    override suspend fun loadComposedHomeFeedAsync(
        chipId: String,
        forceRefresh: Boolean,
        mode: HomeFeedCompositionMode,
        seed: Long,
    ): HomeFeedUi {
        if (sdk == null && !PaintCoreNative.isLoaded) {
            return fallback.loadHomeFeedAsync(chipId, forceRefresh)
        }
        val selectedChip = homeChips.firstOrNull { it.id == chipId }
        val isAllChip = chipId == "mood-all"
        val isOfficialChip = selectedChip?.isOfficial == true && !selectedChip.params.isNullOrBlank()
        val session = homeRefreshTrigger.value

        if (sdk != null && (isAllChip || isOfficialChip)) {
            if (authenticated) {
                val authSession = activeSession
                if (isAllChip && !pinsSyncedToCore && library != null) {
                    try {
                        sdk.setSpeedDialPins(library.speedDialPinnedIdList())
                    } catch (_: UnsatisfiedLinkError) {
                    } catch (_: Exception) {
                    }
                    pinsSyncedToCore = true
                }
                val params = if (isAllChip) null else selectedChip?.params
                val rich = try {
                    sdk.authenticatedHomeFeedFiltered(
                        params = params,
                        mode = mode.wireValue,
                        forceRefresh = forceRefresh,
                        seed = seed,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: PaintCoreException) {
                    Log.w("PaintCoreDiag", "home_feed auth error code=${error.code} all=$isAllChip")
                    handleSdkFailure(error, authSession)
                    if (!isAllChip) throw error
                    return loadPublicRichHomeFeed(cacheKey = "false:$chipId", session = session, forceRefresh = forceRefresh)
                }
                val feed = mapRichHomeFeed(
                    rich = rich,
                    source = HomeFeedSource.OFFICIAL_ACCOUNT,
                    updateChips = isAllChip && session == homeRefreshTrigger.value,
                )
                if (feed.isEmpty) throw IllegalStateException("PaintCore no devolvió contenido de Inicio.")
                // Refresh Biblioteca/hearts after Home finishes so duplicate FEmusic_history/favorites
                // calls do not compete with paint-core's Speed Dial fetch on mobile networks.
                if (isAllChip && forceRefresh && authSession === activeSession) {
                    refreshRemoteHistory(delayMs = 500L, authoritative = true)
                    refreshRemoteFavorites()
                }
                return feed
            } else if (isAllChip) {
                return loadPublicRichHomeFeed(cacheKey = "false:$chipId", session = session, forceRefresh = forceRefresh)
            }
        }

        val cacheKey = "${authenticated}:$chipId"
        if (!forceRefresh) {
            cachedHomeFeedOrNull(cacheKey)?.let { return it }
        }

        val query = selectedChip?.catalogQuery ?: "top music hits"

        return coroutineScope {
            val songsDeferred = async {
                runCatching { searchCatalogAsync(query, SearchCategory.SONGS) }
            }
            val albumsDeferred = async {
                runCatching { searchCatalogAsync(query, SearchCategory.ALBUMS) }
            }
            val playlistsDeferred = async {
                runCatching { searchCatalogAsync(query, SearchCategory.PLAYLISTS) }
            }

            val songsRes = songsDeferred.await()
            val albumsRes = albumsDeferred.await()
            val playlistsRes = playlistsDeferred.await()

            val tracks = songsRes.getOrNull()
                ?.filterIsInstance<SearchHitUi.TrackHit>()
                ?.map { hit ->
                    if (chipId != "mood-all") {
                        cacheTrack(hit.track.copy(moodTag = chipId))
                    } else {
                        hit.track
                    }
                }
                ?.distinctBy { it.id }
                .orEmpty()

            val playlists = playlistsRes.getOrNull()
                ?.filterIsInstance<SearchHitUi.PlaylistHit>()
                ?.map { it.playlist }
                ?.distinctBy { it.id }
                .orEmpty()

            val albums = albumsRes.getOrNull()
                ?.filterIsInstance<SearchHitUi.AlbumHit>()
                ?.map { it.album }
                ?.distinctBy { it.id }
                .orEmpty()

            val moodSections = buildList {
                if (tracks.isNotEmpty()) {
                    add(
                        classifyHomeSection(
                            index = 0,
                            rawTitle = "Recomendadas",
                            items = tracks.map { HomeItemUi.TrackItem(it) },
                            source = HomeFeedSource.SEARCH_FALLBACK,
                        ),
                    )
                }
                if (playlists.isNotEmpty()) {
                    add(
                        classifyHomeSection(
                            index = 1,
                            rawTitle = "Playlists recomendadas",
                            items = playlists.map { HomeItemUi.PlaylistItem(it) },
                            source = HomeFeedSource.SEARCH_FALLBACK,
                        ),
                    )
                }
                if (albums.isNotEmpty()) {
                    add(
                        classifyHomeSection(
                            index = 2,
                            rawTitle = "Álbumes recomendados",
                            items = albums.map { HomeItemUi.AlbumItem(it) },
                            source = HomeFeedSource.SEARCH_FALLBACK,
                        ),
                    )
                }
            }
            val feed = HomeFeedUi(
                tracks = tracks,
                playlists = playlists,
                albums = albums,
                sections = moodSections,
                source = HomeFeedSource.SEARCH_FALLBACK,
            )

            if (feed.isEmpty) {
                val firstError = songsRes.exceptionOrNull()
                    ?: albumsRes.exceptionOrNull()
                    ?: playlistsRes.exceptionOrNull()
                throw IllegalStateException(
                    firstError?.message ?: "No se pudo cargar el contenido de Inicio.",
                )
            }

            if (session == homeRefreshTrigger.value) {
                homeFeedCache[cacheKey] = CachedHomeEntry(feed, android.os.SystemClock.elapsedRealtime())
            }
            feed
        }
    }

    override suspend fun searchSuggestionsAsync(query: String): SearchSuggestionsUi {
        if (sdk != null) {
            val result = sdk.searchSuggestions(query)
            val hits = result.items.mapNotNull { mapSdkCatalogItem(it, includeVideos = true) }
            return SearchSuggestionsUi(terms = result.terms, hits = hits)
                .also { prefetchFirstTrack(it.hits) }
        }

        if (!PaintCoreNative.isLoaded) return fallback.searchSuggestions(query)

        return withContext(Dispatchers.IO) {
            val raw = PaintCoreNative.searchSuggestionsJson(query)
            val root = JSONObject(raw)
            if (!root.optBoolean("ok", false)) {
                val err = root.optString("error", "Error en paint-core")
                throw IllegalStateException(err)
            }
            val termsArray = root.optJSONArray("terms") ?: JSONArray()
            val terms = buildList {
                for (i in 0 until termsArray.length()) {
                    add(termsArray.optString(i))
                }
            }
            val hits = parseLegacyHits(root.optJSONArray("hits"), includeVideos = true)
            SearchSuggestionsUi(terms = terms, hits = hits)
        }.also { prefetchFirstTrack(it.hits) }
    }

    override suspend fun searchCatalogAsync(
        query: String,
        category: SearchCategory,
    ): List<SearchHitUi> = searchCatalogPageAsync(query, category).hits

    override suspend fun searchCatalogPageAsync(
        query: String,
        category: SearchCategory,
    ): SearchCatalogResultUi {
        if (category !in searchCategories) return SearchCatalogResultUi()
        val includeVideos = category == SearchCategory.ALL ||
            category == SearchCategory.SONGS ||
            category == SearchCategory.VIDEOS
        if (sdk != null) {
            val result = sdk.searchCatalog(query, category.toSdkCategory())
            val flatHits = result.items.mapNotNull { mapSdkCatalogItem(it, includeVideos) }
            val featured = result.featured?.let { feat ->
                mapSdkCatalogRow(feat.result, includeVideos)?.let { primary ->
                    val related = feat.related.mapNotNull { mapSdkCatalogRow(it, includeVideos) }
                    SearchFeaturedUi(
                        result = primary,
                        relatedTitle = feat.relatedTitle,
                        related = related,
                    )
                }
            }
            val sections = result.sections.mapNotNull { section ->
                val rows = section.items.mapNotNull { mapSdkCatalogRow(it, includeVideos) }
                if (rows.isEmpty()) null else SearchSectionUi(title = section.title, rows = rows)
            }
            prefetchFirstTrack(flatHits)
            return SearchCatalogResultUi(
                hits = flatHits,
                featured = featured,
                sections = sections,
            )
        }

        if (!PaintCoreNative.isLoaded) {
            return SearchCatalogResultUi(hits = fallback.searchCatalog(query, category))
        }

        val hits = withContext(Dispatchers.IO) {
            val raw = PaintCoreNative.searchCatalogJson(query, category.name)
            val root = JSONObject(raw)
            if (!root.optBoolean("ok", false)) {
                val err = root.optString("error", "Error en paint-core")
                throw IllegalStateException(err)
            }
            parseLegacyHits(root.optJSONArray("hits"), includeVideos)
        }.also(::prefetchFirstTrack)
        return SearchCatalogResultUi(hits = hits)
    }

    private fun mapSdkCatalogRow(row: CatalogRow, includeVideos: Boolean): SearchRowUi? =
        mapSdkCatalogItem(row.item, includeVideos)?.let { SearchRowUi(it, row.subtitle) }

    override suspend fun loadAlbumDetail(id: String): AlbumDetail? {
        fallback.getAlbum(id)?.let { return AlbumDetail(it, tracksForAlbum(id)) }
        if (id.isBlank() || id.startsWith("yt_alb_")) return null
        val instance = sdk ?: return null
        val album = instance.album(id)
        val knownAlbum = dynamicAlbums[id]
        val artistId = knownAlbum?.artistId?.takeIf(String::isNotBlank)
        val tracks = album.tracks.map { track ->
            mapSdkTrack(track, albumTitle = album.title, albumId = album.browseId, artistId = artistId)
        }
        val ui = AlbumUi(
            id = album.browseId,
            title = album.title,
            artistName = album.artists.joinToString(", ").ifEmpty { "YouTube Music" },
            artistId = artistId.orEmpty(),
            year = knownAlbum?.year.orEmpty(),
            subtitle = "Álbum · ${tracks.size} canciones",
            palette = paletteFor(album.browseId),
            trackIds = tracks.map { it.id },
            thumbnailUrl = bestThumbnailUrl(album.thumbnails) ?: knownAlbum?.thumbnailUrl,
        )
        dynamicAlbums[id] = ui
        dynamicAlbums[ui.id] = ui
        return AlbumDetail(ui, tracks)
    }

    override suspend fun loadArtistDetail(id: String): ArtistDetail? {
        fallback.getArtist(id)?.let { return ArtistDetail(it, tracksForArtist(id), fallback.albumsForArtist(id)) }
        if (id.isBlank() || id.startsWith("yt_art_")) return null
        val instance = sdk ?: return null
        val artist = instance.artist(id)
        val tracks = artist.topTracks.map { track ->
            val primaryArtist = track.artists.firstOrNull()
            val artistId = artist.browseId.takeIf { primaryArtist == null || primaryArtist.equals(artist.title, ignoreCase = true) }
            mapSdkTrack(track, artistId = artistId)
        }
        val albums = artist.albums.distinctBy { it.browseId }.map { album ->
            val summary = AlbumUi(
                id = album.browseId,
                title = album.title,
                artistName = album.artists.joinToString(", ").ifEmpty { artist.title },
                artistId = artist.browseId,
                year = "",
                subtitle = "Álbum",
                palette = paletteFor(album.browseId),
                trackIds = emptyList(),
                thumbnailUrl = bestThumbnailUrl(album.thumbnails),
            )
            dynamicAlbums.merge(summary.id, summary) { known, _ ->
                known.copy(
                    artistId = known.artistId.ifBlank { summary.artistId },
                    thumbnailUrl = known.thumbnailUrl ?: summary.thumbnailUrl,
                )
            } ?: summary
        }
        val ui = ArtistUi(
            id = artist.browseId,
            name = artist.title,
            monthlyListeners = "Artista de YouTube Music",
            bio = artist.description ?: "Perfil de YouTube Music",
            palette = paletteFor(artist.browseId),
            topTrackIds = tracks.map { it.id },
            albumIds = albums.map { it.id },
            thumbnailUrl = bestThumbnailUrl(artist.thumbnails) ?: dynamicArtists[id]?.thumbnailUrl,
        )
        dynamicArtists[id] = ui
        dynamicArtists[ui.id] = ui
        return ArtistDetail(ui, tracks, albums)
    }

    private fun cachePlaylistDetail(requestedId: String, detail: PlaylistUi) {
        dynamicPlaylists[requestedId] = detail
        dynamicPlaylists[detail.id] = detail
        // The save sheet reads summaries. Keep their browse IDs and expose the songs we already loaded.
        remoteSavedPlaylists.update { items ->
            items.map { saved ->
                if (saved.id.removePrefix("VL") == requestedId.removePrefix("VL")) {
                    saved.copy(
                        trackIds = detail.trackIds,
                        thumbnailUrl = detail.thumbnailUrl ?: saved.thumbnailUrl,
                    )
                } else saved
            }
        }
    }

    override suspend fun loadPlaylistDetail(id: String): PlaylistDetail? {
        val knownPlaylist = getPlaylist(id)
        if (knownPlaylist != null && (knownPlaylist.id.startsWith("pl_local_") || fallback.getPlaylist(id) != null)) {
            return PlaylistDetail(knownPlaylist, tracksForPlaylist(id))
        }
        if (id.isBlank()) return null
        val instance = sdk ?: return null
        val playlist = instance.playlist(id)
        val tracks = playlist.tracks.map { mapSdkTrack(it) }
        val ui = PlaylistUi(
            id = playlist.playlistId,
            title = playlist.title,
            author = playlist.author?.takeIf { it.isNotBlank() } ?: "Comunidad",
            description = playlist.description?.takeIf { it.isNotBlank() } ?: "Playlist pública",
            palette = paletteFor(playlist.playlistId),
            trackIds = tracks.map { it.id },
            thumbnailUrl = bestThumbnailUrl(playlist.thumbnails) ?: knownPlaylist?.thumbnailUrl,
        )
        cachePlaylistDetail(id, ui)
        val cursor = playlist.continuation?.let { RemotePlaylistCursor(id, it) }
        return PlaylistDetail(ui, tracks, cursor)
    }

    override suspend fun loadNextPlaylistPage(detail: PlaylistDetail): PlaylistDetail {
        val cursor = detail.cursor as? RemotePlaylistCursor ?: return detail
        val page = checkNotNull(sdk).nextPlaylistPage(cursor.continuation)
        val newTracks = page.tracks.map { mapSdkTrack(it) }
        val tracks = detail.tracks + newTracks
        val playlist = detail.playlist.copy(trackIds = tracks.map { it.id })
        cachePlaylistDetail(cursor.requestedId, playlist)
        val consumed = cursor.consumed + cursor.continuation
        val next = page.continuation?.takeUnless { it in consumed }?.let {
            cursor.copy(continuation = it, consumed = consumed)
        }
        return PlaylistDetail(playlist, tracks, next)
    }

    override suspend fun lyrics(track: TrackUi): List<LyricLineUi>? {
        if (!isYoutubeVideoId(track.id) || track.title == track.id) return null
        val artist = (track.primaryArtistName ?: track.artistName)
            .takeIf { it.isNotBlank() && it != "YouTube Music" } ?: return null
        val album = track.albumTitle.takeUnless {
            it.isBlank() || it == "Sencillo" || it == "Biblioteca"
        }
        val lookup = LyricsLookup(
            videoId = track.id,
            title = track.title,
            artist = artist,
            album = album,
            durationSec = track.durationSec.coerceAtLeast(0),
        )
        lyricsCache.get(lookup)?.let { return it }

        val instance = sdk
        if (instance != null) {
            val fetched = runCatching {
                val bakedOffset = runCatching { instance.getLyricOffset(lookup.videoId) }.getOrDefault(0L)
                val result = instance.lyricsWithFallback(
                    videoId = lookup.videoId,
                    title = lookup.title,
                    artist = lookup.artist,
                    album = lookup.album,
                    durationSeconds = lookup.durationSec.takeIf { it > 0 }?.toLong(),
                ) ?: return@runCatching null
                val hasTimedWords = result.wordSyncedLines.any { line ->
                    line.words.any { it.startMs != null }
                }
                val mapped = when {
                    hasTimedWords -> result.wordSyncedLines.map { line ->
                        val words = line.words.map { word ->
                            LyricWordUi(
                                text = word.text,
                                startMillis = word.startMs?.let { (it - bakedOffset).coerceAtLeast(0L) },
                                endMillis = word.endMs?.let { (it - bakedOffset).coerceAtLeast(0L) },
                            )
                        }
                        val lineStart = line.startMs
                            ?: line.words.mapNotNull { it.startMs }.minOrNull()
                        LyricLineUi(
                            text = line.text,
                            startMillis = lineStart?.let { (it - bakedOffset).coerceAtLeast(0L) },
                            words = words,
                        )
                    }
                    result.lines.isNotEmpty() -> result.lines.map { line ->
                        // Normalizamos a offset 0 ms para aplicar en vivo cualquier ajuste del usuario sin recargar.
                        val baseStart = (line.startMs - bakedOffset).coerceAtLeast(0L)
                        LyricLineUi(line.text, baseStart)
                    }
                    !result.plainText.isNullOrBlank() -> result.plainText.lines().map { LyricLineUi(it) }
                    else -> emptyList()
                }
                mapped.takeIf { it.isNotEmpty() }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }
            if (fetched != null) {
                lyricsCache.put(lookup, fetched)
                return fetched
            }
        }

        if (!PaintCoreNative.isLoaded) return null
        return withContext(Dispatchers.IO) {
            val raw = PaintCoreNative.lyricsJson(lookup.title, lookup.artist, lookup.durationSec)
            val response = JSONObject(raw)
            check(response.optBoolean("ok")) { response.optString("error", "No se pudieron cargar las letras") }
            val lyrics = response.optJSONObject("lyrics") ?: return@withContext null
            parseLyrics(lyrics).takeIf { it.isNotEmpty() }
        }?.also { lyricsCache.put(lookup, it) }
    }

    override suspend fun lyricOffsetMillis(trackId: String): Long {
        val instance = sdk ?: return 0L
        if (!isYoutubeVideoId(trackId)) return 0L
        return runCatching { instance.getLyricOffset(trackId) }.getOrDefault(0L)
    }

    override fun setLyricOffsetMillis(trackId: String, offsetMillis: Long) {
        val instance = sdk ?: return
        val coroutineScope = scope ?: return
        if (!isYoutubeVideoId(trackId)) return
        val clamped = offsetMillis.coerceIn(-10_000L, 10_000L)
        coroutineScope.launch {
            runCatching { instance.setLyricOffset(trackId, clamped) }
                .onFailure { error -> Log.w(TAG, "No se pudo guardar el offset de letra: ${error.message}") }
        }
    }

    private fun prefetchFirstTrack(hits: List<SearchHitUi>) {
        if (sdk != null || PaintCorePlaybackNative.isAvailable) return
        val id = (hits.firstOrNull { it is SearchHitUi.TrackHit } as? SearchHitUi.TrackHit)
            ?.track?.id ?: return
        if (isYoutubeVideoId(id)) streams.prefetch(id)
    }

    data class RadioPage(val tracks: List<TrackUi>, val cursor: Long)

    /**
     * Construye la cola automática según el género/estado de ánimo de la pista semilla:
     * - Si la pista proviene de un chip de género/mood en Inicio, busca canciones del mismo género.
     * - Si no, usa `personalRadio` del SDK (sesión activa) o el puente de radio de YouTube Music,
     *   que genera recomendaciones del mismo estilo a partir del `seed`.
     */
    suspend fun radio(seed: String, cursor: Long): RadioPage = withContext(Dispatchers.IO) {
        val seedMood = getTrack(seed)?.moodTag?.takeIf { it.isNotBlank() && it != "mood-all" }
        val genreQuery = seedMood?.let { moodId ->
            homeChips.firstOrNull { it.id == moodId }?.catalogQuery
        }
        if (genreQuery != null && cursor == 0L) {
            try {
                val genreTracks = searchCatalogAsync(genreQuery, SearchCategory.SONGS)
                    .filterIsInstance<SearchHitUi.TrackHit>()
                    .map { cacheTrack(it.track.copy(moodTag = seedMood)) }
                    .filter { isYoutubeVideoId(it.id) && it.id != seed }
                    .distinctBy { it.id }
                    .shuffled()
                if (genreTracks.isNotEmpty()) {
                    return@withContext RadioPage(tracks = genreTracks, cursor = 0L)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                handleSdkFailure(error)
            } catch (_: Exception) {
                // Fallback a radio por canción
            }
        }
        songRadio(seed, cursor)
    }

    private suspend fun songRadio(seed: String, cursor: Long, songsOnly: Boolean = false): RadioPage {
        if (authenticated && sdk != null) {
            val authSession = activeSession
            try {
                val page = sdk.personalRadio(seed, cursor.takeIf { it > 0L })
                val tracks = page.tracks
                    .filter { isYoutubeVideoId(it.videoId) && (!songsOnly || it.suggestionDetails?.kind != SuggestedTrackKind.Video) }
                    .map { mapSdkTrack(it) }
                if (!songsOnly || tracks.any { it.id != seed }) {
                    return RadioPage(tracks, page.cursorId ?: 0L)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                handleSdkFailure(error, authSession)
            } catch (_: Exception) {
                // Fallback a radio pública
            }
        }
        check(PaintCoreNative.isLoaded) { "El puente de radio de PaintCore no está disponible" }
        val root = JSONObject(PaintCoreNative.radioJson(seed, cursor))
        check(root.optBoolean("ok")) { "No se pudo cargar la radio" }
        return RadioPage(
            parseLegacyHits(root.optJSONArray("hits")).filterIsInstance<SearchHitUi.TrackHit>()
                .map { it.track }.filter { isYoutubeVideoId(it.id) },
            root.optLong("cursor"),
        )
    }

    override suspend fun loadNextHomeFeedPage(continuation: String): HomeFeedUi? {
        val instance = sdk ?: return null
        if (!authenticated || continuation.isBlank()) return null
        val authSession = activeSession
        val rich = try {
            instance.authenticatedHomeFeedNextPage(continuation)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: PaintCoreException) {
            handleSdkFailure(error, authSession)
            return null
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo cargar la siguiente página de Inicio: ${error.message}")
            return null
        }
        return mapRichHomeFeed(rich, HomeFeedSource.OFFICIAL_ACCOUNT, updateChips = false)
    }

    private suspend fun loadPublicRichHomeFeed(
        cacheKey: String,
        session: Int,
        forceRefresh: Boolean,
    ): HomeFeedUi {
        if (!forceRefresh) {
            cachedHomeFeedOrNull(cacheKey)?.let { return it }
        }
        val rich = checkNotNull(sdk).publicHomeFeedRich()
        val feed = mapRichHomeFeed(
            rich = rich,
            source = HomeFeedSource.OFFICIAL_PUBLIC,
            updateChips = session == homeRefreshTrigger.value,
        )
        if (feed.isEmpty) throw IllegalStateException("PaintCore no devolvió contenido de Inicio.")
        if (session == homeRefreshTrigger.value && !feed.stale) {
            homeFeedCache[cacheKey] = CachedHomeEntry(feed, android.os.SystemClock.elapsedRealtime())
        }
        return feed
    }

    private fun cachedHomeFeedOrNull(cacheKey: String): HomeFeedUi? {
        val entry = homeFeedCache[cacheKey] ?: return null
        val isFresh = android.os.SystemClock.elapsedRealtime() - entry.cachedAtMs < HOME_CACHE_TTL_MS
        if (!isFresh) return null
        return entry.feed.copy(
            tracks = entry.feed.tracks.map(::withKnownDuration),
            sections = entry.feed.sections.map { section ->
                section.copy(
                    items = section.items.map { item ->
                        when (item) {
                            is HomeItemUi.TrackItem -> item.copy(track = withKnownDuration(item.track))
                            is HomeItemUi.VideoItem -> item.copy(track = withKnownDuration(item.track))
                            else -> item
                        }
                    },
                )
            },
        )
    }

    private fun mapRichHomeFeed(
        rich: RichHomeFeed,
        source: HomeFeedSource,
        updateChips: Boolean,
    ): HomeFeedUi {
        val mappedChips = if (rich.chips.isNotEmpty()) {
            val official = rich.chips.mapNotNull { chip ->
                val title = chip.title.trim()
                val params = chip.params?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                if (title.isEmpty()) return@mapNotNull null
                HomeChipUi(
                    id = chip.id.ifBlank { "chip_${params.hashCode()}" },
                    label = title,
                    catalogQuery = title,
                    params = params,
                    selected = chip.selected,
                    isOfficial = true,
                )
            }.distinctBy { it.params }
            if (official.isNotEmpty()) {
                val defaultRoot = HomeChipUi(
                    id = "mood-all",
                    label = "Para ti",
                    catalogQuery = "top music hits",
                    selected = official.none { it.selected },
                    isOfficial = true,
                )
                listOf(defaultRoot) + official
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }
        if (updateChips && mappedChips.isNotEmpty()) {
            _homeChipsFlow.value = mappedChips
        }

        val preservedSections = rich.sections.mapIndexedNotNull { index, section ->
            mapRichHomeSection(index, section, source)
        }
        val allTracks = preservedSections.flatMap { it.trackItems }.distinctBy { it.id }
        val allPlaylists = preservedSections.flatMap { section ->
            section.items.mapNotNull { (it as? HomeItemUi.PlaylistItem)?.playlist }
        }.distinctBy { it.id }
        val allAlbums = preservedSections.flatMap { section ->
            section.items.mapNotNull { (it as? HomeItemUi.AlbumItem)?.album }
        }.distinctBy { it.id }
        return HomeFeedUi(
            tracks = allTracks,
            playlists = allPlaylists,
            albums = allAlbums,
            sections = preservedSections,
            source = source,
            hasMore = !rich.continuation.isNullOrBlank(),
            chips = mappedChips,
            continuation = rich.continuation,
            stale = rich.stale,
        )
    }

    private fun mapRichHomeSection(
        index: Int,
        section: RichHomeSection,
        source: HomeFeedSource,
    ): HomeSectionUi? {
        val mappedItems = section.items.mapNotNull { richItem ->
            mapSdkHomeItem(richItem.item, richItem.subtitle)
        }
        if (mappedItems.isEmpty()) return null
        val sectionSource = when (section.provenance) {
            "local_generated" -> HomeFeedSource.GENERATED_LOCAL
            else -> source
        }
        val classified = classifyHomeSection(
            index = index,
            rawTitle = section.title,
            items = mappedItems,
            source = sectionSource,
        )
        val mappedType = mapCoreSectionKind(section.kind) ?: classified.type
        val mappedLayout = mapCorePresentation(section.presentation) ?: classified.layout
        val rowsPerColumn = section.itemsPerColumn?.coerceIn(2, 5) ?: classified.rowsPerColumn
        val trackCount = mappedItems.count { it is HomeItemUi.TrackItem || it is HomeItemUi.VideoItem }
        val paginationToken = section.navigation?.playlistId ?: section.navigation?.browseId
        return classified.copy(
            id = section.id.ifBlank { classified.id },
            title = section.title?.takeIf(String::isNotBlank) ?: classified.title,
            subtitle = section.subtitle?.takeIf(String::isNotBlank) ?: classified.subtitle,
            thumbnailUrl = section.thumbnail?.url ?: classified.thumbnailUrl,
            type = mappedType,
            layout = mappedLayout,
            rowsPerColumn = rowsPerColumn,
            source = sectionSource,
            canPlayAll = trackCount >= 2,
            canSeeAll = classified.canSeeAll || !paginationToken.isNullOrBlank(),
            paginationToken = paginationToken,
        )
    }

    private fun mapCoreSectionKind(kind: String): HomeSectionType? = when {
        kind == "forgotten_favorites" -> HomeSectionType.FORGOTTEN_FAVORITES
        kind == "quick_picks" -> HomeSectionType.QUICK_PICKS
        kind == "speed_dial" -> HomeSectionType.QUICK_ACCESS
        kind == "your_favorites" -> HomeSectionType.FAVORITES
        kind == "listen_again" -> HomeSectionType.CHRONOLOGICAL_HISTORY
        kind == "continue_listening" -> HomeSectionType.CONTINUE_LISTENING
        kind == "similar_to_artist" -> HomeSectionType.SIMILAR_TO
        kind == "recommended_albums" -> HomeSectionType.RECOMMENDED_ALBUMS
        kind == "recommended_artists" -> HomeSectionType.RECOMMENDED_ARTISTS
        kind == "my_supermix" ||
            kind.startsWith("my_mix_") ||
            kind == "discover_mix" ||
            kind == "new_release_mix" ||
            kind == "replay_mix" ||
            kind == "genre_mix" ||
            kind == "mood_activity_mix" -> HomeSectionType.PERSONAL_MIX
        kind == "recommended_radios" -> HomeSectionType.RECOMMENDED_RADIOS
        kind == "new_releases" -> HomeSectionType.NEW_RELEASES
        kind == "recommended_playlists" -> HomeSectionType.RECOMMENDED_PLAYLISTS
        kind == "versions_and_remixes" -> HomeSectionType.COVERS_AND_REMIXES
        kind == "recommended_videos" -> HomeSectionType.RECOMMENDED_VIDEOS
        kind == "related_artists_music" -> HomeSectionType.RECOMMENDED_ARTISTS
        kind == "community_picks" -> HomeSectionType.COMMUNITY_PICKS
        kind == "popular_songs" -> HomeSectionType.POPULAR_SONGS
        kind == "recommended_podcasts" -> HomeSectionType.PODCASTS
        else -> null
    }

    private fun mapCorePresentation(presentation: String): HomeSectionLayout? = when (presentation) {
        "horizontal_carousel" -> HomeSectionLayout.HORIZONTAL_CAROUSEL
        "vertical_list" -> HomeSectionLayout.VERTICAL_LIST
        "grid", "multi_row_horizontal_list" -> HomeSectionLayout.HORIZONTAL_GRID
        "featured_card" -> HomeSectionLayout.FEATURED_CARD
        else -> null
    }

    private fun mapSdkHomeItem(item: CatalogItem, subtitleOverride: String? = null): HomeItemUi? = when (item.type) {
        CatalogItemType.Track -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.TrackHit
                ?: return null
            val track = hit.track
            val isVideo = item.track?.suggestionDetails?.kind == SuggestedTrackKind.Video ||
                track.isVideo || track.isWideThumbnail
            if (isVideo) {
                HomeItemUi.VideoItem(
                    track = track.copy(isVideo = true),
                    subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: track.artistName,
                )
            } else {
                HomeItemUi.TrackItem(
                    track = track,
                    subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: track.artistName,
                )
            }
        }
        CatalogItemType.Artist -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.ArtistHit
                ?: return null
            HomeItemUi.ArtistItem(
                hit.artist,
                subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: "Artista",
            )
        }
        CatalogItemType.Album -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.AlbumHit
                ?: return null
            val cleanAlbum = hit.album.copy(subtitle = "Álbum")
            dynamicAlbums[cleanAlbum.id] = cleanAlbum
            HomeItemUi.AlbumItem(
                cleanAlbum,
                subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: cleanAlbum.artistName,
            )
        }
        CatalogItemType.Playlist -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.PlaylistHit
                ?: return null
            val isMix = isMixTitle(hit.playlist.title) || hit.playlist.id.startsWith("RD")
            val isRadio = hit.playlist.title.contains("radio", ignoreCase = true)
            if (isRadio) {
                HomeItemUi.RadioItem(
                    id = hit.playlist.id,
                    title = hit.playlist.title,
                    subtitle = subtitleOverride?.takeIf(String::isNotBlank)
                        ?: hit.playlist.author.ifBlank { "Radio" },
                    playlistId = hit.playlist.id,
                    palette = hit.playlist.palette,
                    thumbnailUrl = hit.playlist.thumbnailUrl,
                )
            } else {
                HomeItemUi.PlaylistItem(
                    playlist = hit.playlist,
                    subtitle = subtitleOverride?.takeIf(String::isNotBlank)
                        ?: if (isMix) "Mix personalizado" else hit.playlist.author.ifBlank { "Playlist" },
                    isMix = isMix,
                )
            }
        }
        CatalogItemType.PodcastShow -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.PodcastHit
                ?: return null
            HomeItemUi.PodcastShowItem(
                hit.podcast,
                subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: "Podcast",
            )
        }
        CatalogItemType.PodcastEpisode -> {
            val hit = mapSdkCatalogItem(item, includeVideos = true) as? SearchHitUi.EpisodeHit
                ?: return null
            HomeItemUi.PodcastEpisodeItem(
                hit.episode,
                subtitle = subtitleOverride?.takeIf(String::isNotBlank) ?: "Episodio",
            )
        }
        CatalogItemType.Unknown -> {
            if (item.title.isBlank()) return null
            HomeItemUi.UnknownItem(
                id = item.id.ifBlank { item.title },
                title = item.title,
                subtitle = subtitleOverride?.takeIf(String::isNotBlank)
                    ?: item.author?.takeIf { it.isNotBlank() },
                palette = paletteFor(item.id.ifBlank { item.title }),
                thumbnailUrl = bestThumbnailUrl(item.thumbnails),
            )
        }
    }

    private fun mapSdkCatalogItem(item: CatalogItem, includeVideos: Boolean = false): SearchHitUi? = when (item.type) {
        CatalogItemType.Track -> {
            val sdkTrack = item.track
            if (!includeVideos && sdkTrack?.suggestionDetails?.kind == SuggestedTrackKind.Video) {
                null
            } else if (sdkTrack != null) {
                val track = mapSdkTrack(
                    track = sdkTrack,
                    fallbackDurationSec = (item.durationSeconds ?: 0L).toInt(),
                )
                SearchHitUi.TrackHit(track)
            } else {
                val track = TrackUi(
                    id = item.id,
                    title = item.title,
                    artistName = item.author?.takeIf { it.isNotBlank() } ?: "YouTube Music",
                    artistId = "yt_art_${item.id}",
                    albumTitle = "Sencillo",
                    albumId = "yt_alb_${item.id}",
                    durationSec = item.durationSeconds?.toInt() ?: 0,
                    playCountText = "YouTube Music",
                    palette = paletteFor(item.id),
                    thumbnailUrl = bestThumbnailUrl(item.thumbnails),
                    isFavorite = item.id in favoriteTrackIds.value,
                    isWideThumbnail = hasWideThumbnail(item.thumbnails),
                    primaryArtistName = item.author?.takeIf { it.isNotBlank() },
                )
                SearchHitUi.TrackHit(cacheTrack(track))
            }
        }

        CatalogItemType.Artist -> {
            val artist = ArtistUi(
                id = item.id,
                name = item.title,
                monthlyListeners = "Artista de YouTube Music",
                bio = "Perfil encontrado mediante paint-core.",
                palette = paletteFor(item.id),
                topTrackIds = emptyList(),
                albumIds = emptyList(),
                thumbnailUrl = bestThumbnailUrl(item.thumbnails),
            )
            dynamicArtists.putIfAbsent(artist.id, artist)
            SearchHitUi.ArtistHit(artist)
        }

        CatalogItemType.Album -> {
            val album = AlbumUi(
                id = item.id,
                title = item.title,
                artistName = item.author?.takeIf { it.isNotBlank() } ?: "YouTube Music",
                artistId = "",
                year = "",
                subtitle = "Álbum · paint-core",
                palette = paletteFor(item.id),
                trackIds = emptyList(),
                thumbnailUrl = bestThumbnailUrl(item.thumbnails),
            )
            dynamicAlbums.putIfAbsent(album.id, album)
            SearchHitUi.AlbumHit(album)
        }

        CatalogItemType.Playlist -> {
            val playlist = PlaylistUi(
                id = item.id,
                title = item.title,
                author = item.author?.takeIf { it.isNotBlank() } ?: "Comunidad",
                description = "Playlist pública encontrada mediante paint-core.",
                palette = paletteFor(item.id),
                trackIds = emptyList(),
                thumbnailUrl = bestThumbnailUrl(item.thumbnails),
            )
            dynamicPlaylists.putIfAbsent(playlist.id, playlist)
            SearchHitUi.PlaylistHit(playlist)
        }

        CatalogItemType.PodcastShow -> SearchHitUi.PodcastHit(
            PodcastShowUi(item.id, item.title, paletteFor(item.id), bestThumbnailUrl(item.thumbnails)),
        )

        CatalogItemType.PodcastEpisode -> SearchHitUi.EpisodeHit(
            PodcastEpisodeUi(
                id = item.id,
                title = item.title,
                palette = paletteFor(item.id),
                thumbnailUrl = bestThumbnailUrl(item.thumbnails),
                durationSec = item.durationSeconds?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
            ),
        )

        CatalogItemType.Unknown -> null
    }

    private fun mapSdkTrack(
        track: Track,
        albumTitle: String? = null,
        albumId: String? = null,
        artistId: String? = null,
        fallbackDurationSec: Int = 0,
    ): TrackUi {
        val artists = track.artists.map { it.trim() }.filter { it.isNotEmpty() }
        val knownTrack = dynamicTracks[track.videoId]
        val resolvedDuration = track.durationSeconds?.toInt() ?: fallbackDurationSec
        return TrackUi(
            id = track.videoId,
            title = track.title,
            artistName = artists.joinToString(", ").ifEmpty { "YouTube Music" },
            artistId = artistId ?: knownTrack?.artistId ?: "yt_art_${track.videoId}",
            albumTitle = albumTitle ?: track.albumTitle?.takeIf(String::isNotBlank) ?: knownTrack?.albumTitle ?: "Sencillo",
            albumId = albumId ?: knownTrack?.albumId ?: "yt_alb_${track.videoId}",
            durationSec = resolvedDuration,
            playCountText = track.suggestionDetails?.playCountText?.takeIf { it.isNotBlank() }
                ?: "YouTube Music",
            palette = paletteFor(track.videoId),
            thumbnailUrl = bestThumbnailUrl(track.thumbnails),
            isFavorite = track.videoId in favoriteTrackIds.value,
            isVideo = track.suggestionDetails?.kind == SuggestedTrackKind.Video,
            isWideThumbnail = hasWideThumbnail(track.thumbnails),
            primaryArtistName = artists.firstOrNull(),
        ).let(::cacheTrack)
    }

    private fun parseLegacyHits(array: JSONArray?, includeVideos: Boolean = false): List<SearchHitUi> {
        if (array == null) return emptyList()
        val result = mutableListOf<SearchHitUi>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            when (obj.optString("type")) {
                "track" -> {
                    if (!includeVideos && obj.optBoolean("is_video")) continue
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val artistsArr = obj.optJSONArray("artists")
                    val artists = buildList {
                        if (artistsArr != null) {
                            for (j in 0 until artistsArr.length()) {
                                val artist = artistsArr.optString(j).trim()
                                if (artist.isNotEmpty()) add(artist)
                            }
                        }
                    }
                    val albumTitle = obj.optString("album_title").ifEmpty { "Sencillo" }
                    val durationSec = obj.optInt("duration_sec", 0)
                    val playCount = obj.optString("play_count_text").ifEmpty { "YouTube Music" }
                    val thumb = obj.optString("thumbnail_url").ifEmpty { null }

                    val track = TrackUi(
                        id = id,
                        title = title,
                        artistName = artists.joinToString(", ").ifEmpty { "YouTube Music" },
                        artistId = "yt_art_$id",
                        albumTitle = albumTitle,
                        albumId = "yt_alb_$id",
                        durationSec = durationSec.coerceAtLeast(0),
                        playCountText = playCount,
                        palette = paletteFor(id),
                        thumbnailUrl = thumb,
                        isFavorite = id in favoriteTrackIds.value,
                        isVideo = obj.optBoolean("is_video"),
                        primaryArtistName = artists.firstOrNull(),
                    )
                    result.add(SearchHitUi.TrackHit(cacheTrack(track)))
                }

                "artist" -> {
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val thumb = obj.optString("thumbnail_url").ifEmpty { null }
                    val artist = ArtistUi(
                        id = id,
                        name = title,
                        monthlyListeners = "Artista de YouTube Music",
                        bio = "Perfil encontrado mediante paint-core.",
                        palette = paletteFor(id),
                        topTrackIds = emptyList(),
                        albumIds = emptyList(),
                        thumbnailUrl = thumb,
                    )
                    dynamicArtists.putIfAbsent(id, artist)
                    result.add(SearchHitUi.ArtistHit(artist))
                }

                "album" -> {
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val thumb = obj.optString("thumbnail_url").ifEmpty { null }
                    val album = AlbumUi(
                        id = id,
                        title = title,
                        artistName = "YouTube Music",
                        artistId = "",
                        year = "",
                        subtitle = "Álbum · paint-core",
                        palette = paletteFor(id),
                        trackIds = emptyList(),
                        thumbnailUrl = thumb,
                    )
                    dynamicAlbums.putIfAbsent(id, album)
                    result.add(SearchHitUi.AlbumHit(album))
                }

                "playlist" -> {
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val author = obj.optString("author").ifEmpty { "Comunidad" }
                    val thumb = obj.optString("thumbnail_url").ifEmpty { null }
                    val playlist = PlaylistUi(
                        id = id,
                        title = title,
                        author = author,
                        description = "Playlist pública encontrada mediante paint-core.",
                        palette = paletteFor(id),
                        trackIds = emptyList(),
                        thumbnailUrl = thumb,
                    )
                    dynamicPlaylists.putIfAbsent(id, playlist)
                    result.add(SearchHitUi.PlaylistHit(playlist))
                }
            }
        }
        return result
    }

    companion object {
        private const val TAG = "PaintCoreCatalog"
        private const val MAX_PENDING_REMOTE_TRACKS = 15
        private const val PENDING_HISTORY_TTL_MS = 120_000L
        private const val PENDING_AUTH_GRACE_MS = 25_000L
        private const val HOME_CACHE_TTL_MS = 10 * 60_000L
        private const val MAX_FAVORITE_PAGES = 50
        private const val MAX_LIBRARY_PAGES = 25
        private const val MAX_HISTORY_PAGES = 5
        internal fun bestThumbnailUrl(thumbnails: List<Thumbnail>): String? =
            thumbnails.maxByOrNull { it.width ?: 0 }?.url ?: thumbnails.firstOrNull()?.url

        internal fun hasWideThumbnail(thumbnails: List<Thumbnail>): Boolean {
            val best = thumbnails.maxByOrNull { it.width ?: 0 } ?: return false
            val w = best.width ?: return false
            val h = best.height ?: return false
            return w > h && h > 0
        }

        internal fun paletteFor(seed: String): CoverPalette {
            val palettes = listOf(
                CoverPalette(Color(0xFF4C1D95), Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF22D3EE)),
                CoverPalette(Color(0xFF0E7490), Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFFDE047)),
                CoverPalette(Color(0xFF9F1239), Color(0xFFF43F5E), Color(0xFFF59E0B), Color(0xFFFDE68A)),
                CoverPalette(Color(0xFF1E1B4B), Color(0xFF4338CA), Color(0xFF06B6D4), Color(0xFFF472B6)),
                CoverPalette(Color(0xFF065F46), Color(0xFF10B981), Color(0xFF0EA5E9), Color(0xFFA7F3D0)),
                CoverPalette(Color(0xFF701A75), Color(0xFFD946EF), Color(0xFF8B5CF6), Color(0xFF67E8F9)),
            )
            return palettes[abs(seed.hashCode() % palettes.size)]
        }
    }
}

private fun SearchCategory.toSdkCategory(): SdkSearchCategory = when (this) {
    SearchCategory.ALL -> SdkSearchCategory.All
    SearchCategory.SONGS -> SdkSearchCategory.Songs
    SearchCategory.VIDEOS -> SdkSearchCategory.Videos
    SearchCategory.ARTISTS -> SdkSearchCategory.Artists
    SearchCategory.ALBUMS -> SdkSearchCategory.Albums
    SearchCategory.PLAYLISTS -> SdkSearchCategory.CommunityPlaylists
    SearchCategory.PODCASTS -> SdkSearchCategory.Podcasts
    SearchCategory.EPISODES -> SdkSearchCategory.Episodes
}

private fun parseLyrics(lyrics: JSONObject): List<LyricLineUi> {
    val synced = readLyricLines(lyrics.optJSONArray("lines"))
    if (synced.any { it.startMillis != null }) return synced

    val wordSynced = readLyricLines(lyrics.optJSONArray("word_synced_lines"))
    if (wordSynced.any { it.startMillis != null }) return wordSynced

    val plain = lyrics.optString("plain_text", "")
    if (!lyrics.isNull("plain_text") && plain.isNotBlank()) {
        return plain.lines().map { LyricLineUi(it) }
    }
    return wordSynced.ifEmpty { synced }
}

private fun readLyricLines(array: JSONArray?): List<LyricLineUi> = buildList {
    if (array == null) return@buildList
    for (index in 0 until array.length()) {
        val line = array.optJSONObject(index) ?: continue
        val text = line.optString("text")
        if (text.isBlank()) continue
        val start = line.optLong("start_ms", -1).takeIf { it >= 0 }
            ?: earliestWordTime(line.optJSONArray("words"))
        add(LyricLineUi(text, start))
    }
}

private fun earliestWordTime(words: JSONArray?): Long? {
    if (words == null) return null
    return (0 until words.length())
        .mapNotNull { index -> words.optJSONObject(index)?.optLong("start_ms", -1)?.takeIf { it >= 0 } }
        .minOrNull()
}
