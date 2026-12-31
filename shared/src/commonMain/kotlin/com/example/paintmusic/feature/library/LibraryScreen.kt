package com.example.paintmusic.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackRowItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    catalog: CatalogGateway,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    bottomContentPadding: Dp,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayDownloads: (List<TrackUi>, Int) -> Unit,
    onPlayTracks: (List<TrackUi>, Int) -> Unit = onPlayDownloads,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    authState: AuthUiState = AuthUiState(),
    offlineState: OfflineStorageUiState = OfflineStorageUiState(),
    downloadsState: DownloadsUiState = DownloadsUiState(),
    sessionHistoryTracks: List<TrackUi> = emptyList(),
    onSignIn: (() -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenLocalAudio: (() -> Unit)? = null,
    onRefreshStorage: (() -> Unit)? = null,
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onRetryDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onPauseAllDownloads: () -> Unit = {},
    onResumeAllDownloads: () -> Unit = {},
) {
    var selectedFilter by rememberSaveable { mutableStateOf(LibraryFilter.PLAYLISTS) }
    var selectedSort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    var songsScope by rememberSaveable { mutableStateOf(SongsLibraryScope.ALL) }

    val savedPlaylists by catalog.savedPlaylists.collectAsState()
    val savedAlbums by catalog.savedAlbums.collectAsState()
    val savedArtists by catalog.savedArtists.collectAsState()
    val remoteLibrarySongs by catalog.librarySongs.collectAsState()
    val favoriteIds by catalog.favoriteTrackIds.collectAsState()
    val librarySyncing by catalog.librarySyncing.collectAsState()
    val librarySyncError by catalog.librarySyncError.collectAsState()
    val persistedHistory = catalog.listeningHistory?.collectAsState()?.value

    val isAuthenticated = authState.status == AuthStatusUi.AUTHENTICATED

    val favoriteTracks = remember(catalog, favoriteIds, remoteLibrarySongs, persistedHistory) {
        favoriteIds.mapNotNull { id ->
            catalog.getTrack(id)?.let { if (it.isFavorite) it else it.copy(isFavorite = true) }
        }
    }
    val allUserSongs = remember(favoriteTracks, remoteLibrarySongs, favoriteIds) {
        mergeLibrarySongs(
            favoriteTracks = favoriteTracks,
            librarySongs = remoteLibrarySongs,
            favoriteIds = favoriteIds,
        )
    }
    val librarySongIds = remember(remoteLibrarySongs) {
        remoteLibrarySongs.mapTo(mutableSetOf()) { it.id }
    }
    val showSongsScope = remoteLibrarySongs.isNotEmpty()
    val effectiveSongsScope = if (showSongsScope) songsScope else SongsLibraryScope.ALL

    val historyTracks = persistedHistory ?: sessionHistoryTracks
    val recentTracks = remember(historyTracks) { recentLibraryTracks(historyTracks) }
    val historyRank = remember(historyTracks) {
        historyTracks.withIndex().associate { (index, track) -> track.id to index }
    }

    val visiblePlaylists = remember(savedPlaylists, selectedSort) {
        sortPlaylists(savedPlaylists, selectedSort)
    }
    val scopedSongs = remember(allUserSongs, librarySongIds, effectiveSongsScope) {
        filterLibrarySongs(allUserSongs, librarySongIds, effectiveSongsScope)
    }
    val visibleSongs = remember(scopedSongs, selectedSort, historyRank) {
        sortTracks(scopedSongs, selectedSort, historyRank)
    }
    val visibleAlbums = remember(savedAlbums, selectedSort) {
        sortAlbums(savedAlbums, selectedSort)
    }
    val visibleArtists = remember(savedArtists, selectedSort, historyTracks) {
        sortArtists(savedArtists, selectedSort, historyTracks)
    }
    val visibleDownloads = remember(offlineState.offlineTracks, selectedSort, historyRank) {
        sortTracks(offlineState.offlineTracks, selectedSort, historyRank)
    }

    val counts = remember(
        savedPlaylists.size,
        allUserSongs.size,
        savedAlbums.size,
        savedArtists.size,
        offlineState.offlineTracks.size,
    ) {
        computeLibraryCounts(
            playlistsCount = savedPlaylists.size,
            songsCount = allUserSongs.size,
            albumsCount = savedAlbums.size,
            artistsCount = savedArtists.size,
            downloadsCount = offlineState.offlineTracks.size,
        )
    }

    val activeResultCount = when (selectedFilter) {
        LibraryFilter.PLAYLISTS -> visiblePlaylists.size
        LibraryFilter.SONGS -> visibleSongs.size
        LibraryFilter.ALBUMS -> visibleAlbums.size
        LibraryFilter.ARTISTS -> visibleArtists.size
        LibraryFilter.DOWNLOADS -> visibleDownloads.size
    }

    val onRefresh: () -> Unit = {
        onRefreshStorage?.invoke()
        if (isAuthenticated) {
            catalog.refreshLibrary(force = true)
        }
    }

    val listState = rememberLazyListState()

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val width = maxWidth.coerceAtMost(840.dp)

        PullToRefreshBox(
            isRefreshing = librarySyncing,
            onRefresh = onRefresh,
            modifier = Modifier
                .widthIn(max = width)
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding + 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "library_header") {
                    LibraryHeader(
                        authState = authState,
                        isSyncing = librarySyncing,
                        onRefresh = if (isAuthenticated) onRefresh else null,
                    )
                }

                if (librarySyncError != null && isAuthenticated) {
                    item(key = "library_sync_error") {
                        LibrarySyncErrorBanner(
                            message = librarySyncError.orEmpty(),
                            onRetry = onRefresh,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                if (authState.isSupported && authState.status != AuthStatusUi.AUTHENTICATED && onSignIn != null) {
                    item(key = "library_signin_prompt") {
                        AnonymousLibraryBanner(
                            authState = authState,
                            onSignIn = onSignIn,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                item(key = "quick_shortcuts") {
                    LibraryQuickShortcuts(
                        likedCount = favoriteTracks.size,
                        offlineState = offlineState,
                        onSelectLiked = {
                            selectedFilter = LibraryFilter.SONGS
                            if (showSongsScope) {
                                songsScope = SongsLibraryScope.LIKED
                            }
                        },
                        onSelectDownloads = { selectedFilter = LibraryFilter.DOWNLOADS },
                        onOpenLocalAudio = onOpenLocalAudio,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                if (recentTracks.isNotEmpty()) {
                    item(key = "recent_history_shelf") {
                        RecentlyPlayedShelf(
                            tracks = recentTracks,
                            currentTrackId = currentTrackId,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            onPlayTracks = onPlayTracks,
                        )
                    }
                }

                item(key = "filter_bar") {
                    LibraryFilterBar(
                        selected = selectedFilter,
                        counts = counts,
                        onSelect = { selectedFilter = it },
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                if (selectedFilter == LibraryFilter.SONGS && showSongsScope) {
                    item(key = "songs_scope_bar") {
                        SongsScopeRow(
                            selected = songsScope,
                            likedCount = favoriteTracks.size,
                            libraryCount = remoteLibrarySongs.size,
                            onSelect = { songsScope = it },
                        )
                    }
                }

                item(key = "sort_bar") {
                    LibrarySortRow(
                        filter = selectedFilter,
                        resultCount = activeResultCount,
                        selectedSort = selectedSort,
                        onSelectSort = { selectedSort = it },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }

                when (selectedFilter) {
                    LibraryFilter.PLAYLISTS -> {
                        if (visiblePlaylists.isEmpty()) {
                            if (librarySyncing && isAuthenticated) {
                                item(key = "loading_playlists") {
                                    LibraryLoadingSkeleton(LibraryFilter.PLAYLISTS)
                                }
                            } else {
                                item(key = "empty_playlists") {
                                    LibraryEmptyState(
                                        icon = PaintIcons.Library,
                                        title = "Aún no tienes playlists",
                                        subtitle = "En el reproductor, toca Guardar para crear una playlist con la canción que estás escuchando.",
                                    )
                                }
                            }
                        } else {
                            items(visiblePlaylists, key = { "pl_${it.id}" }) { playlist ->
                                PlaylistLibraryCard(
                                    playlist = playlist,
                                    onClick = { onOpenPlaylist(playlist.id) },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }

                    LibraryFilter.SONGS -> {
                        if (visibleSongs.isEmpty()) {
                            if (librarySyncing && isAuthenticated) {
                                item(key = "loading_songs") {
                                    LibraryLoadingSkeleton(LibraryFilter.SONGS)
                                }
                            } else {
                                val emptyTitle = when (effectiveSongsScope) {
                                    SongsLibraryScope.LIKED -> "Sin Me gusta todavía"
                                    SongsLibraryScope.LIBRARY -> "Sin canciones en tu biblioteca"
                                    SongsLibraryScope.ALL -> "Sin canciones guardadas"
                                }
                                item(key = "empty_songs") {
                                    LibraryEmptyState(
                                        icon = PaintIcons.HeartOutline,
                                        title = emptyTitle,
                                        subtitle = "Toca el corazón en el reproductor para guardar tus canciones favoritas aquí.",
                                    )
                                }
                            }
                        } else {
                            items(visibleSongs, key = { "song_${it.id}" }) { track ->
                                TrackRowItem(
                                    track = track,
                                    isCurrent = currentTrackId == track.id,
                                    isPlaying = isPlaying,
                                    isLoading = isLoading,
                                    onClick = { onPlayTrack(track) },
                                    onPlayNext = { onPlayNext(track) },
                                    onEnqueue = { onEnqueue(track) },
                                    onGoToArtist = realArtistIdOrNull(track.artistId)?.let { id -> { onOpenArtist(id) } },
                                    onGoToAlbum = realAlbumIdOrNull(track.albumId)?.let { id -> { onOpenAlbum(id) } },
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }

                    LibraryFilter.ALBUMS -> {
                        if (visibleAlbums.isEmpty()) {
                            if (librarySyncing && isAuthenticated) {
                                item(key = "loading_albums") {
                                    LibraryLoadingSkeleton(LibraryFilter.ALBUMS)
                                }
                            } else {
                                item(key = "empty_albums") {
                                    LibraryEmptyState(
                                        icon = PaintIcons.MusicNote,
                                        title = "Sin álbumes guardados",
                                        subtitle = "Los álbumes guardados en tu cuenta de YouTube Music aparecerán aquí.",
                                    )
                                }
                            }
                        } else {
                            items(visibleAlbums, key = { "lib_alb_${it.id}" }) { album ->
                                AlbumLibraryCard(
                                    album = album,
                                    onClick = { onOpenAlbum(album.id) },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }

                    LibraryFilter.ARTISTS -> {
                        if (visibleArtists.isEmpty()) {
                            if (librarySyncing && isAuthenticated) {
                                item(key = "loading_artists") {
                                    LibraryLoadingSkeleton(LibraryFilter.ARTISTS)
                                }
                            } else {
                                item(key = "empty_artists") {
                                    LibraryEmptyState(
                                        icon = PaintIcons.MusicNote,
                                        title = "Sin artistas seguidos",
                                        subtitle = "Los artistas de tu biblioteca y favoritos aparecerán aquí.",
                                    )
                                }
                            }
                        } else {
                            items(visibleArtists, key = { "lib_art_${it.id}" }) { artist ->
                                ArtistLibraryCard(
                                    artist = artist,
                                    onClick = { onOpenArtist(artist.id) },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }

                    LibraryFilter.DOWNLOADS -> {
                        if (downloadsState.queueItems.isNotEmpty()) {
                            item(key = "downloads_queue") {
                                DownloadQueueCard(
                                    downloads = downloadsState,
                                    onPause = onPauseDownload,
                                    onResume = onResumeDownload,
                                    onRetry = onRetryDownload,
                                    onCancel = onCancelDownload,
                                    onPauseAll = onPauseAllDownloads,
                                    onResumeAll = onResumeAllDownloads,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }

                        if (visibleDownloads.isEmpty() && downloadsState.queueItems.isEmpty()) {
                            item(key = "empty_downloads") {
                                LibraryEmptyState(
                                    icon = PaintIcons.Download,
                                    title = if (offlineState.offlineModeEnabled) {
                                        "Modo sin conexión activo"
                                    } else {
                                        "Sin descargas ni audio local"
                                    },
                                    subtitle = if (offlineState.offlineModeEnabled) {
                                        "Desactiva el modo sin conexión para descargar canciones o abrir archivos locales."
                                    } else if (onOpenLocalAudio != null) {
                                        "Elige Descargar en el menú de una canción o abre un archivo de audio local."
                                    } else {
                                        "Aquí aparecerán tus descargas y audios locales disponibles sin conexión."
                                    },
                                    actionLabel = if (!offlineState.offlineModeEnabled && onOpenLocalAudio != null) {
                                        "Abrir audio local"
                                    } else {
                                        null
                                    },
                                    onAction = onOpenLocalAudio,
                                )
                            }
                        } else if (visibleDownloads.isNotEmpty()) {
                            item(key = "downloads_hero") {
                                DownloadsSummaryCard(
                                    trackCount = visibleDownloads.size,
                                    cachedBytes = offlineState.cachedBytes,
                                    offlineModeEnabled = offlineState.offlineModeEnabled,
                                    onPlayAll = { onPlayDownloads(visibleDownloads, 0) },
                                    onShuffleAll = { onPlayDownloads(visibleDownloads.shuffled(), 0) },
                                    onOpenLocalAudio = if (!offlineState.offlineModeEnabled) onOpenLocalAudio else null,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }

                            itemsIndexed(
                                items = visibleDownloads,
                                key = { _, track -> "dl_${track.id}" },
                            ) { index, track ->
                                TrackRowItem(
                                    track = track,
                                    isCurrent = currentTrackId == track.id,
                                    isPlaying = isPlaying,
                                    isLoading = isLoading,
                                    onClick = { onPlayDownloads(visibleDownloads, index) },
                                    onPlayNext = { onPlayNext(track) },
                                    onEnqueue = { onEnqueue(track) },
                                    onGoToArtist = null,
                                    onGoToAlbum = null,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
