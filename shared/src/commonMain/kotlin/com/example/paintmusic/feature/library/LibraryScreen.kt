package com.example.paintmusic.feature.library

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.paintmusic.core.ui.TrackArtwork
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
    modifier: Modifier = Modifier,
    authState: AuthUiState = AuthUiState(),
    offlineState: OfflineStorageUiState = OfflineStorageUiState(),
    onSignIn: (() -> Unit)? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenLocalAudio: (() -> Unit)? = null,
) {
    var selectedFilter by rememberSaveable { mutableStateOf(LibraryFilter.PLAYLISTS) }
    var selectedSort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }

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
    val recentTracks = remember(historyTracks) { recentLibraryTracks(historyTracks) }
    val historyRank = remember(historyTracks) {
        historyTracks.withIndex().associate { (index, track) -> track.id to index }
    }
    val artists = remember(catalog, selectedFilter, favoriteIds, persistedHistory, authState.status) {
        catalog.allArtists()
    }

    val visiblePlaylists = remember(savedPlaylists, selectedSort) {
        when (selectedSort) {
            LibrarySort.RECENT -> savedPlaylists
            LibrarySort.TITLE_ASC -> savedPlaylists.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> savedPlaylists.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> savedPlaylists.sortedByDescending { it.trackIds.size }
        }
    }

    val visibleSongs = remember(allUserSongs, selectedSort, historyRank) {
        when (selectedSort) {
            LibrarySort.RECENT -> allUserSongs
            LibrarySort.TITLE_ASC -> allUserSongs.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> allUserSongs.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> allUserSongs.sortedBy { historyRank[it.id] ?: Int.MAX_VALUE }
        }
    }

    val visibleAlbums = remember(savedAlbums, selectedSort) {
        when (selectedSort) {
            LibrarySort.RECENT -> savedAlbums
            LibrarySort.TITLE_ASC -> savedAlbums.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> savedAlbums.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> savedAlbums.sortedByDescending { it.trackIds.size }
        }
    }

    val visibleArtists = remember(artists, selectedSort, historyTracks) {
        val artistPlayCounts = historyTracks
            .mapNotNull { it.primaryArtistName?.lowercase() ?: it.artistName.lowercase().takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
        when (selectedSort) {
            LibrarySort.RECENT -> artists
            LibrarySort.TITLE_ASC -> artists.sortedBy { it.name.lowercase() }
            LibrarySort.TITLE_DESC -> artists.sortedByDescending { it.name.lowercase() }
            LibrarySort.MOST_PLAYED -> artists.sortedByDescending { artistPlayCounts[it.name.lowercase()] ?: 0 }
        }
    }

    val visibleDownloads = remember(offlineState.offlineTracks, selectedSort, historyRank) {
        when (selectedSort) {
            LibrarySort.RECENT -> offlineState.offlineTracks
            LibrarySort.TITLE_ASC -> offlineState.offlineTracks.sortedBy { it.title.lowercase() }
            LibrarySort.TITLE_DESC -> offlineState.offlineTracks.sortedByDescending { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> offlineState.offlineTracks.sortedBy { historyRank[it.id] ?: Int.MAX_VALUE }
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
            LibraryHeader(authState)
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

        if (recentTracks.isNotEmpty()) {
            item(key = "recent_history_shelf") {
                RecentlyPlayedShelf(
                    tracks = recentTracks,
                    currentTrackId = playbackState.current?.track?.id,
                    isPlaying = playbackState.isPlaying,
                    isLoading = playbackState.isLoading,
                    onPlayTracks = onPlayTracks,
                )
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
                            title = "Aún no tienes playlists",
                            subtitle = "En el reproductor, toca Guardar para crear una playlist con la canción que estás escuchando.",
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
                            title = "Sin canciones guardadas",
                            subtitle = "Toca el corazón en el reproductor para guardar tus canciones favoritas aquí.",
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
                            title = "Sin álbumes guardados",
                            subtitle = "Los álbumes guardados en tu cuenta de YouTube Music aparecerán aquí.",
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
                            title = "Sin artistas seguidos",
                            subtitle = "Los artistas de tu biblioteca y favoritos aparecerán aquí.",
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
private fun LibraryHeader(authState: AuthUiState) {
    val colors = MaterialTheme.colorScheme
    val isConnected = authState.status == AuthStatusUi.AUTHENTICATED
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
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

internal fun recentLibraryTracks(history: List<TrackUi>): List<TrackUi> =
    history.asSequence().distinctBy { it.id }.take(12).toList()

@Composable
private fun RecentlyPlayedShelf(
    tracks: List<TrackUi>,
    currentTrackId: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayTracks: (List<TrackUi>, Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Recientes",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                val isCurrent = track.id == currentTrackId
                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPlayTracks(tracks, index) }
                        .padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TrackArtwork(track, isCurrent, isPlaying, isLoading, side = 96.dp)
                    Text(
                        text = track.title,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isCurrent) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.primaryArtistName?.takeIf { it.isNotBlank() } ?: track.artistName,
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
