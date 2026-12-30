package com.example.paintmusic.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.model.formatByteSize
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackRowItem

private enum class LibraryFilter(val label: String) {
    PLAYLISTS("Playlists"),
    SONGS("Canciones"),
    ALBUMS("Álbumes"),
    ARTISTS("Artistas"),
    DOWNLOADS("Descargas"),
}

private enum class LibrarySort(val label: String) {
    RECENT("Recientes"),
    TITLE_ASC("A-Z"),
    TITLE_DESC("Z-A"),
    MOST_PLAYED("Más reproducidas"),
}

@Composable
fun LibraryScreen(
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayDownloads: (List<TrackUi>, Int) -> Unit,
    onPlayTracks: (List<TrackUi>, Int) -> Unit = onPlayDownloads,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlaylistCreated: (String) -> Unit,
    modifier: Modifier = Modifier,
    authState: AuthUiState = AuthUiState(),
    offlineState: OfflineStorageUiState = OfflineStorageUiState(),
    onSignIn: (() -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenLocalAudio: (() -> Unit)? = null,
) {
    var selectedFilter by rememberSaveable { mutableStateOf(LibraryFilter.PLAYLISTS) }
    var selectedSort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    val savedPlaylists by catalog.savedPlaylists.collectAsState()
    val savedAlbums by catalog.savedAlbums.collectAsState()
    val remoteLibrarySongs by catalog.librarySongs.collectAsState()
    val favoriteIds by catalog.favoriteTrackIds.collectAsState()

    val favoriteTracks = remember(catalog, favoriteIds) { favoriteIds.mapNotNull(catalog::getTrack) }
    val allUserSongs = remember(favoriteTracks, remoteLibrarySongs) {
        (favoriteTracks + remoteLibrarySongs).distinctBy { it.id }
    }
    val persistedHistory = catalog.listeningHistory?.collectAsState()?.value
    val historyTracks = persistedHistory ?: remember(playbackState.played, playbackState.current) {
        (listOfNotNull(playbackState.current) + playbackState.played.reversed())
            .map { it.track }
            .distinctBy { it.id }
    }
    val historyRank = remember(historyTracks) {
        historyTracks.withIndex().associate { (index, track) -> track.id to index }
    }
    val artists = remember(catalog, selectedFilter, favoriteIds, persistedHistory, authState.status) {
        catalog.allArtists()
    }

    val normalizedQuery = searchQuery.trim().lowercase()

    val visiblePlaylists = remember(savedPlaylists, normalizedQuery, selectedSort) {
        val filtered = if (normalizedQuery.isEmpty()) {
            savedPlaylists
        } else {
            savedPlaylists.filter {
                it.title.lowercase().contains(normalizedQuery) ||
                    it.author.lowercase().contains(normalizedQuery)
            }
        }
        when (selectedSort) {
            LibrarySort.RECENT -> filtered
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedByDescending { it.trackIds.size }
        }
    }

    val visibleSongs = remember(allUserSongs, normalizedQuery, selectedSort, historyRank) {
        val filtered = if (normalizedQuery.isEmpty()) {
            allUserSongs
        } else {
            allUserSongs.filter {
                it.title.lowercase().contains(normalizedQuery) ||
                    it.artistName.lowercase().contains(normalizedQuery)
            }
        }
        when (selectedSort) {
            LibrarySort.RECENT -> filtered
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedBy { historyRank[it.id] ?: Int.MAX_VALUE }
        }
    }

    val visibleAlbums = remember(savedAlbums, normalizedQuery, selectedSort) {
        val filtered = if (normalizedQuery.isEmpty()) {
            savedAlbums
        } else {
            savedAlbums.filter {
                it.title.lowercase().contains(normalizedQuery) ||
                    it.artistName.lowercase().contains(normalizedQuery)
            }
        }
        when (selectedSort) {
            LibrarySort.RECENT -> filtered
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedByDescending { it.trackIds.size }
        }
    }

    val visibleArtists = remember(artists, normalizedQuery, selectedSort, historyTracks) {
        val artistPlayCounts = historyTracks
            .mapNotNull { it.primaryArtistName?.lowercase() ?: it.artistName.lowercase().takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
        val filtered = if (normalizedQuery.isEmpty()) {
            artists
        } else {
            artists.filter { it.name.lowercase().contains(normalizedQuery) }
        }
        when (selectedSort) {
            LibrarySort.RECENT -> filtered
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.name.lowercase() }
            LibrarySort.TITLE_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedByDescending { artistPlayCounts[it.name.lowercase()] ?: 0 }
        }
    }

    val visibleDownloads = remember(offlineState.offlineTracks, normalizedQuery, selectedSort, historyRank) {
        val filtered = if (normalizedQuery.isEmpty()) {
            offlineState.offlineTracks
        } else {
            offlineState.offlineTracks.filter {
                it.title.lowercase().contains(normalizedQuery) ||
                    it.artistName.lowercase().contains(normalizedQuery)
            }
        }
        when (selectedSort) {
            LibrarySort.RECENT -> filtered
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> filtered.sortedBy { historyRank[it.id] ?: Int.MAX_VALUE }
        }
    }

    val counts = remember(
        savedPlaylists.size,
        allUserSongs.size,
        savedAlbums.size,
        artists.size,
        offlineState.offlineTracks.size,
    ) {
        mapOf(
            LibraryFilter.PLAYLISTS to savedPlaylists.size,
            LibraryFilter.SONGS to allUserSongs.size,
            LibraryFilter.ALBUMS to savedAlbums.size,
            LibraryFilter.ARTISTS to artists.size,
            LibraryFilter.DOWNLOADS to offlineState.offlineTracks.size,
        )
    }

    val activeResultCount = when (selectedFilter) {
        LibraryFilter.PLAYLISTS -> visiblePlaylists.size
        LibraryFilter.SONGS -> visibleSongs.size
        LibraryFilter.ALBUMS -> visibleAlbums.size
        LibraryFilter.ARTISTS -> visibleArtists.size
        LibraryFilter.DOWNLOADS -> visibleDownloads.size
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding + 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "library_header") {
            LibraryHeader(
                authState = authState,
                searchActive = searchVisible,
                onToggleSearch = {
                    searchVisible = !searchVisible
                    if (!searchVisible) searchQuery = ""
                },
                onCreatePlaylist = { showCreateDialog = true },
            )
        }

        // Inline search inside Library
        item(key = "library_search_bar") {
            AnimatedVisibility(visible = searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar en tu biblioteca") },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    leadingIcon = {
                        Icon(
                            imageVector = PaintIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = PaintIcons.Close,
                                    contentDescription = "Limpiar búsqueda",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
            }
        }

        // Sign-in prompt banner only when NOT authenticated
        if (authState.isSupported && authState.status != AuthStatusUi.AUTHENTICATED && onSignIn != null) {
            item(key = "library_signin_prompt") {
                AnonymousLibraryBanner(
                    authState = authState,
                    onSignIn = onSignIn,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        // System quick lists: Me gusta + Descargas
        if (normalizedQuery.isEmpty()) {
            item(key = "quick_shortcuts") {
                LibraryQuickShortcuts(
                    likedCount = favoriteTracks.size,
                    offlineState = offlineState,
                    onSelectLiked = { selectedFilter = LibraryFilter.SONGS },
                    onSelectDownloads = { selectedFilter = LibraryFilter.DOWNLOADS },
                    onOpenLocalAudio = onOpenLocalAudio,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            // Recently played compact horizontal shelf
            if (historyTracks.isNotEmpty()) {
                item(key = "recent_history_shelf") {
                    RecentlyPlayedShelf(
                        tracks = historyTracks.take(12),
                        currentTrackId = playbackState.current?.track?.id,
                        onPlayTracks = onPlayTracks,
                    )
                }
            }
        }

        // Top category filter chips: Playlists · Canciones · Álbumes · Artistas · Descargas
        item(key = "filter_bar") {
            LibraryFilterBar(
                selected = selectedFilter,
                counts = counts,
                onSelect = { selectedFilter = it },
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        // Sort & item count row
        item(key = "sort_bar") {
            LibrarySortRow(
                filter = selectedFilter,
                resultCount = activeResultCount,
                selectedSort = selectedSort,
                onSelectSort = { selectedSort = it },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        // Main user content
        when (selectedFilter) {
            LibraryFilter.PLAYLISTS -> {
                if (visiblePlaylists.isEmpty()) {
                    item(key = "empty_playlists") {
                        LibraryEmptyState(
                            icon = PaintIcons.Library,
                            title = if (normalizedQuery.isNotEmpty()) {
                                "Sin coincidencias en playlists"
                            } else {
                                "Aún no tienes playlists"
                            },
                            subtitle = if (normalizedQuery.isNotEmpty()) {
                                "Prueba con otro término en tu biblioteca."
                            } else {
                                "Crea una playlist o inicia sesión para sincronizar tus playlists guardadas."
                            },
                            actionLabel = if (normalizedQuery.isEmpty()) "Crear playlist" else null,
                            onAction = { showCreateDialog = true },
                        )
                    }
                } else {
                    items(visiblePlaylists, key = { it.id }) { playlist ->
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
                    item(key = "empty_songs") {
                        LibraryEmptyState(
                            icon = PaintIcons.HeartOutline,
                            title = if (normalizedQuery.isNotEmpty()) {
                                "Sin coincidencias en canciones"
                            } else {
                                "Sin canciones guardadas"
                            },
                            subtitle = if (normalizedQuery.isNotEmpty()) {
                                "Prueba con otro título o artista."
                            } else {
                                "Toca el corazón en el reproductor para guardar tus canciones favoritas aquí."
                            },
                        )
                    }
                } else {
                    itemsIndexed(visibleSongs, key = { index, t -> "song_${t.id}_$index" }) { _, track ->
                        TrackRowItem(
                            track = track,
                            isCurrent = playbackState.current?.track?.id == track.id,
                            isPlaying = playbackState.isPlaying,
                            onClick = { onPlayTrack(track) },
                            onPlayNext = { onPlayNext(track) },
                            onEnqueue = { onEnqueue(track) },
                            onGoToArtist = track.artistId.takeIf(String::isNotBlank)?.let { id -> { onOpenArtist(id) } },
                            onGoToAlbum = track.albumId.takeIf(String::isNotBlank)?.let { id -> { onOpenAlbum(id) } },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }

            LibraryFilter.ALBUMS -> {
                if (visibleAlbums.isEmpty()) {
                    item(key = "empty_albums") {
                        LibraryEmptyState(
                            icon = PaintIcons.MusicNote,
                            title = if (normalizedQuery.isNotEmpty()) {
                                "Sin coincidencias en álbumes"
                            } else {
                                "Sin álbumes guardados"
                            },
                            subtitle = if (normalizedQuery.isNotEmpty()) {
                                "Prueba con otro nombre de álbum o artista."
                            } else {
                                "Los álbumes guardados en tu cuenta de YouTube Music aparecerán aquí."
                            },
                        )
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
                    item(key = "empty_artists") {
                        LibraryEmptyState(
                            icon = PaintIcons.MusicNote,
                            title = if (normalizedQuery.isNotEmpty()) {
                                "Sin coincidencias en artistas"
                            } else {
                                "Sin artistas seguidos"
                            },
                            subtitle = if (normalizedQuery.isNotEmpty()) {
                                "Prueba con otro nombre de artista."
                            } else {
                                "Los artistas de tu biblioteca y favoritos aparecerán aquí."
                            },
                        )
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
                if (visibleDownloads.isEmpty()) {
                    item(key = "empty_downloads") {
                        LibraryEmptyState(
                            icon = PaintIcons.Download,
                            title = if (normalizedQuery.isNotEmpty()) {
                                "Sin coincidencias en descargas"
                            } else if (offlineState.offlineModeEnabled) {
                                "Modo sin conexión activo"
                            } else {
                                "Sin descargas ni audio local"
                            },
                            subtitle = if (offlineState.offlineModeEnabled) {
                                "Desactiva el modo sin conexión para descargar canciones o abrir archivos locales."
                            } else if (onOpenLocalAudio != null && normalizedQuery.isEmpty()) {
                                "Elige Descargar en el menú de una canción o abre un archivo de audio local."
                            } else {
                                "Aquí aparecerán tus descargas y audios locales disponibles sin conexión."
                            },
                            actionLabel = if (!offlineState.offlineModeEnabled && onOpenLocalAudio != null && normalizedQuery.isEmpty()) {
                                "Abrir audio local"
                            } else {
                                null
                            },
                            onAction = onOpenLocalAudio,
                        )
                    }
                } else {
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

                    item(key = "downloads_list_group") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 4.dp),
                            ) {
                                visibleDownloads.forEachIndexed { index, track ->
                                    TrackRowItem(
                                        track = track,
                                        isCurrent = playbackState.current?.track?.id == track.id,
                                        isPlaying = playbackState.isPlaying,
                                        onClick = { onPlayDownloads(visibleDownloads, index) },
                                        onPlayNext = { onPlayNext(track) },
                                        onEnqueue = { onEnqueue(track) },
                                        onGoToArtist = null,
                                        onGoToAlbum = null,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { title, desc ->
                val created = catalog.createPlaylist(title, desc)
                showCreateDialog = false
                onPlaylistCreated(created.title)
            },
        )
    }
}

@Composable
private fun DownloadsSummaryCard(
    trackCount: Int,
    cachedBytes: Long,
    offlineModeEnabled: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onOpenLocalAudio: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val countLabel = if (trackCount == 1) "1 canción" else "$trackCount canciones"
    val metaLabel = buildString {
        append(countLabel)
        if (cachedBytes > 0L) {
            append(" · ")
            append(formatByteSize(cachedBytes))
        }
        if (offlineModeEnabled) {
            append(" · Sin conexión")
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (offlineModeEnabled) colors.primaryContainer else colors.tertiaryContainer,
                    contentColor = if (offlineModeEnabled) colors.onPrimaryContainer else colors.onTertiaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = PaintIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descargas",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onOpenLocalAudio != null) {
                    FilledTonalIconButton(
                        onClick = onOpenLocalAudio,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Plus,
                            contentDescription = "Abrir audio local",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = onPlayAll,
                    shape = RoundedCornerShape(50),
                    color = colors.onBackground,
                    contentColor = colors.background,
                    modifier = Modifier.weight(1f).height(42.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Play,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Reproducir",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    onClick = onShuffleAll,
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    modifier = Modifier.weight(1f).height(42.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = PaintIcons.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Aleatorio",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    authState: AuthUiState,
    searchActive: Boolean,
    onToggleSearch: () -> Unit,
    onCreatePlaylist: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isConnected = authState.status == AuthStatusUi.AUTHENTICATED

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Biblioteca",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.45f),
                        ),
                )
                Text(
                    text = if (isConnected) "Sincronizada con YouTube Music" else "Colección local",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onToggleSearch,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (searchActive) colors.primary else colors.surfaceContainerHigh,
                    contentColor = if (searchActive) colors.onPrimary else colors.onSurface,
                ),
            ) {
                Icon(
                    imageVector = if (searchActive) PaintIcons.Close else PaintIcons.Search,
                    contentDescription = if (searchActive) "Cerrar búsqueda" else "Buscar en biblioteca",
                    modifier = Modifier.size(19.dp),
                )
            }

            FilledTonalIconButton(
                onClick = onCreatePlaylist,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = PaintIcons.Plus,
                    contentDescription = "Nueva playlist",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun AnonymousLibraryBanner(
    authState: AuthUiState,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isAuthenticating = authState.status == AuthStatusUi.AUTHENTICATING
    val isExpired = authState.status == AuthStatusUi.EXPIRED

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isExpired) {
                        "Sesión de YouTube Music expirada"
                    } else {
                        "Sincroniza tu biblioteca"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isAuthenticating) {
                        "Completando inicio de sesión…"
                    } else {
                        "Inicia sesión para ver tus playlists, Me gusta, álbumes y artistas."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            if (isAuthenticating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                FilledTonalButton(
                    onClick = onSignIn,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(if (isExpired) "Reconectar" else "Acceder")
                }
            }
        }
    }
}

@Composable
private fun LibraryQuickShortcuts(
    likedCount: Int,
    offlineState: OfflineStorageUiState,
    onSelectLiked: () -> Unit,
    onSelectDownloads: () -> Unit,
    onOpenLocalAudio: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val downloadsSubtitle = when {
        offlineState.offlineModeEnabled -> "Modo offline activo"
        offlineState.offlineTracks.isNotEmpty() -> {
            val count = offlineState.offlineTracks.size
            if (count == 1) "1 pista" else "$count pistas"
        }
        offlineState.cachedBytes > 0L -> formatByteSize(offlineState.cachedBytes)
        onOpenLocalAudio != null -> "Audio local y offline"
        else -> "Disponible offline"
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuickShortcutTile(
            icon = PaintIcons.HeartFilled,
            iconContainer = colors.secondaryContainer,
            iconTint = colors.onSecondaryContainer,
            title = "Me gusta",
            subtitle = if (likedCount == 1) "1 canción" else "$likedCount canciones",
            onClick = onSelectLiked,
            modifier = Modifier.weight(1f),
        )

        QuickShortcutTile(
            icon = PaintIcons.Download,
            iconContainer = if (offlineState.offlineModeEnabled) {
                colors.primaryContainer
            } else {
                colors.tertiaryContainer
            },
            iconTint = if (offlineState.offlineModeEnabled) {
                colors.onPrimaryContainer
            } else {
                colors.onTertiaryContainer
            },
            title = "Descargas",
            subtitle = downloadsSubtitle,
            onClick = onSelectDownloads,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickShortcutTile(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = iconContainer,
                contentColor = iconTint,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RecentlyPlayedShelf(
    tracks: List<TrackUi>,
    currentTrackId: String?,
    onPlayTracks: (List<TrackUi>, Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Escuchado recientemente",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(tracks, key = { index, t -> "recent_${t.id}_$index" }) { index, track ->
                val isCurrent = track.id == currentTrackId
                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayTracks(tracks, index) }
                        .padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ArtworkCover(
                        palette = track.palette,
                        title = track.title,
                        thumbnailUrl = track.thumbnailUrl,
                        size = 96.dp,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isCurrent) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterBar(
    selected: LibraryFilter,
    counts: Map<LibraryFilter, Int>,
    onSelect: (LibraryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LibraryFilter.entries, key = { it.name }) { filter ->
            val isSelected = filter == selected
            val count = counts[filter] ?: 0
            Surface(
                onClick = { onSelect(filter) },
                shape = RoundedCornerShape(50),
                color = if (isSelected) colors.primary else colors.surfaceContainerHigh,
                contentColor = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                    if (count > 0) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) {
                                colors.onPrimary.copy(alpha = 0.85f)
                            } else {
                                colors.onSurfaceVariant.copy(alpha = 0.75f)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySortRow(
    filter: LibraryFilter,
    resultCount: Int,
    selectedSort: LibrarySort,
    onSelectSort: (LibrarySort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "${filter.label} · $resultCount",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )

        Box {
            Surface(
                onClick = { menuExpanded = true },
                shape = RoundedCornerShape(50),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedSort.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurface,
                    )
                    Icon(
                        imageVector = PaintIcons.ChevronDown,
                        contentDescription = "Ordenar",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                LibrarySort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = sort.label,
                                fontWeight = if (sort == selectedSort) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (sort == selectedSort) colors.primary else colors.onSurface,
                            )
                        },
                        onClick = {
                            onSelectSort(sort)
                            menuExpanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistLibraryCard(
    playlist: PlaylistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val trackCount = playlist.trackIds.size
    val subtitle = if (trackCount > 0) {
        val countLabel = if (trackCount == 1) "1 canción" else "$trackCount canciones"
        "${playlist.author} · $countLabel"
    } else {
        playlist.author
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = playlist.palette,
                title = playlist.title,
                thumbnailUrl = playlist.thumbnailUrl,
                size = 54.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AlbumLibraryCard(
    album: AlbumUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = album.palette,
                title = album.title,
                thumbnailUrl = album.thumbnailUrl,
                size = 54.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = album.artistName.ifBlank { album.subtitle },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ArtistLibraryCard(
    artist: ArtistUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkCover(
                palette = artist.palette,
                title = artist.name,
                thumbnailUrl = artist.thumbnailUrl,
                size = 50.dp,
                shape = CircleShape,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                artist.monthlyListeners.takeIf(String::isNotBlank)?.let { summary ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurfaceVariant,
            shape = CircleShape,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
            ) {
                Icon(
                    imageVector = PaintIcons.Plus,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, description: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Nueva playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción (opcional)") },
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title.trim(), description.trim()) },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(50),
            ) {
                Text("Crear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}
