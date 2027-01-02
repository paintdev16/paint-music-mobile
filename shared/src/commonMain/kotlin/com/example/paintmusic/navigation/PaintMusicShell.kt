package com.example.paintmusic.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.paintmusic.core.bridge.AppSettingsController
import com.example.paintmusic.core.bridge.AuthController
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.InMemoryAppSettingsController
import com.example.paintmusic.core.bridge.PlaybackController
import com.example.paintmusic.core.model.AppUpdateStatusUi
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.LocalTrackMenuActions
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackMenuActions
import com.example.paintmusic.feature.detail.AlbumDetailScreen
import com.example.paintmusic.feature.detail.ArtistDetailScreen
import com.example.paintmusic.feature.detail.PlaylistDetailScreen
import com.example.paintmusic.feature.home.HomeActions
import com.example.paintmusic.feature.home.HomePlayback
import com.example.paintmusic.feature.home.HomeScreen
import com.example.paintmusic.feature.home.HomeSectionDetailScreen
import com.example.paintmusic.feature.home.rememberHomeState
import com.example.paintmusic.feature.library.LibraryScreen
import com.example.paintmusic.feature.playlist.PlaylistSaveState
import com.example.paintmusic.feature.playlist.SavePlaylistSheet
import com.example.paintmusic.feature.player.AudioSettingsSheet
import com.example.paintmusic.feature.player.FullPlayerScreen
import com.example.paintmusic.feature.player.LyricsContent
import com.example.paintmusic.feature.player.LyricsOverlay
import com.example.paintmusic.feature.player.MiniPlayerBar
import com.example.paintmusic.feature.player.PlayerAudioPanel
import com.example.paintmusic.feature.player.PlayerExpansionState
import com.example.paintmusic.feature.player.SleepTimerSheet
import com.example.paintmusic.feature.player.expandPlayerOnSwipe
import com.example.paintmusic.feature.player.rememberLyricsContent
import com.example.paintmusic.feature.queue.QueueSheet
import com.example.paintmusic.feature.search.PaintMusicSearchBar
import com.example.paintmusic.feature.search.SearchBackHandler
import com.example.paintmusic.feature.search.SearchProfileButton
import com.example.paintmusic.feature.settings.AppUpdateDialog
import com.example.paintmusic.feature.settings.SettingsScreen
import com.example.paintmusic.feature.settings.UpdateAvailableBanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class MainTab(val label: String) {
    HOME("Inicio"),
    LIBRARY("Biblioteca"),
    SETTINGS("Ajustes"),
}

sealed interface DetailRoute {
    data class Artist(val id: String) : DetailRoute
    data class Album(val id: String) : DetailRoute
    data class Playlist(val id: String) : DetailRoute
    data class HomeSection(val section: HomeSectionUi) : DetailRoute
}

@Composable
fun PaintMusicShell(
    catalog: CatalogGateway,
    playback: PlaybackController,
    modifier: Modifier = Modifier,
    authController: AuthController? = null,
    appSettingsController: AppSettingsController = remember { InMemoryAppSettingsController() },
    onOpenLocalAudio: (() -> Unit)? = null,
) {
    val playbackState by playback.state.collectAsState()
    val favoriteIds by catalog.favoriteTrackIds.collectAsState()
    val authState = authController?.state?.collectAsState()?.value ?: AuthUiState()
    val appSettingsState by appSettingsController.state.collectAsState()
    val downloadsState by appSettingsController.downloads.collectAsState()

    var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    val detailStack = remember { mutableStateListOf<DetailRoute>() }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }

    var isFullPlayerOpen by rememberSaveable { mutableStateOf(false) }
    var isQueueOpen by rememberSaveable { mutableStateOf(false) }
    var isLyricsOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsRetry by remember { mutableIntStateOf(0) }
    val lyrics = rememberLyricsContent(catalog, playbackState, isFullPlayerOpen, lyricsRetry)
    val missingLyrics = lyrics == LyricsContent.Missing
    val canToggleLyrics = !missingLyrics && (isLyricsOpen || lyrics != LyricsContent.Loading)
    LaunchedEffect(missingLyrics) {
        if (missingLyrics) isLyricsOpen = false
    }
    var audioPanel by rememberSaveable { mutableStateOf<PlayerAudioPanel?>(null) }
    var playlistSave by remember { mutableStateOf<PlaylistSaveState?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    val canHandleSystemBack =
        showUpdateDialog ||
            playlistSave != null ||
            audioPanel != null ||
            isQueueOpen ||
            isFullPlayerOpen ||
            isSearchOpen ||
            detailStack.isNotEmpty() ||
            activeTab != MainTab.HOME

    SearchBackHandler(enabled = canHandleSystemBack) {
        when {
            showUpdateDialog -> showUpdateDialog = false
            playlistSave != null -> playlistSave = null
            audioPanel != null -> audioPanel = null
            isQueueOpen -> isQueueOpen = false
            isFullPlayerOpen && isLyricsOpen -> isLyricsOpen = false
            isFullPlayerOpen -> isFullPlayerOpen = false
            isSearchOpen -> isSearchOpen = false
            detailStack.isNotEmpty() -> detailStack.removeAt(detailStack.lastIndex)
            activeTab != MainTab.HOME -> activeTab = MainTab.HOME
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val expansion = remember { PlayerExpansionState(scope) }
    val openPlayer = { isFullPlayerOpen = true }
    val expandGesture = Modifier.expandPlayerOnSwipe(expansion, openPlayer)
    LaunchedEffect(playbackState.current == null) {
        if (playbackState.current == null) expansion.reset()
    }

    fun showToast(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
    ) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }

    fun openSearch() {
        activeTab = MainTab.HOME
        detailStack.clear()
        isSearchOpen = true
    }

    val profileButton: (@Composable () -> Unit)? = remember(authState.status, authState.avatarUrl) {
        if (authState.status == AuthStatusUi.AUTHENTICATED) {
            {
                SearchProfileButton(avatarUrl = authState.avatarUrl) {
                    isSearchOpen = false
                    detailStack.clear()
                    activeTab = MainTab.SETTINGS
                }
            }
        } else {
            null
        }
    }

    fun playNext(track: TrackUi) {
        playback.playNext(track)
        showToast("\"${track.title}\" se reproducirá a continuación")
    }

    fun enqueue(track: TrackUi) {
        playback.enqueue(track)
        showToast("\"${track.title}\" añadida a la cola")
    }

    val homeState = rememberHomeState(catalog, playbackState.current?.track, ::showToast)
    val homeScrollState = rememberSaveableStateHolder()
    val currentTrackId = playbackState.current?.track?.id
    val homePlayback = remember(currentTrackId, playbackState.isPlaying, playbackState.isLoading) {
        HomePlayback(currentTrackId, playbackState.isPlaying, playbackState.isLoading)
    }
    val speedDialPinnedIds by catalog.speedDialPinnedIds.collectAsState()
    var quickPickRadioJob by remember { mutableStateOf<Job?>(null) }
    val homeActions = remember(playback, catalog, scope, speedDialPinnedIds) {
        HomeActions(
            play = {
                quickPickRadioJob?.cancel()
                playback.playTrack(it)
            },
            playQuickPick = { track ->
                quickPickRadioJob?.cancel()
                playback.playTrack(track)
                if (!playback.state.value.autoplayEnabled) {
                    quickPickRadioJob = scope.launch {
                        val radio = try {
                            catalog.mixRadio(track.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyList()
                        }.filterNot { it.id == track.id }
                            .distinctBy { it.id }
                            .take(20)
                        if (radio.isNotEmpty() && playback.state.value.current?.track?.id == track.id) {
                            playback.enqueueAll(radio)
                        }
                    }
                }
            },
            playNext = ::playNext,
            enqueue = ::enqueue,
            openAlbum = { detailStack.add(DetailRoute.Album(it)) },
            openPlaylist = { detailStack.add(DetailRoute.Playlist(it)) },
            openArtist = { detailStack.add(DetailRoute.Artist(it)) },
            startRadio = { radio ->
                when {
                    radio.seedTrack != null -> playback.playTrack(radio.seedTrack)
                    !radio.playlistId.isNullOrBlank() -> detailStack.add(DetailRoute.Playlist(radio.playlistId))
                    else -> showToast("Esta radio no está disponible aún")
                }
            },
            openUnknown = { title -> showToast("\"$title\" aún no tiene vista dedicada") },
            openPodcast = { showToast("Pódcasts proximamente") },
            pinnedIds = speedDialPinnedIds,
            onTogglePin = { item ->
                val pinId = when (item) {
                    is com.example.paintmusic.core.model.HomeItemUi.TrackItem -> item.track.id
                    is com.example.paintmusic.core.model.HomeItemUi.VideoItem -> item.track.id
                    is com.example.paintmusic.core.model.HomeItemUi.PlaylistItem -> item.playlist.id
                    is com.example.paintmusic.core.model.HomeItemUi.ArtistItem -> item.artist.id
                    is com.example.paintmusic.core.model.HomeItemUi.AlbumItem -> item.album.id
                    is com.example.paintmusic.core.model.HomeItemUi.RadioItem -> item.playlistId ?: item.id
                    else -> ""
                }
                if (pinId.isNotBlank()) {
                    val pinned = catalog.toggleSpeedDialPin(pinId)
                    showToast(
                        if (pinned) "Fijado en Acceso rápido" else "Quitado de Acceso rápido",
                    )
                }
            },
        )
    }
    val trackMenuActions = remember(favoriteIds, catalog) {
        TrackMenuActions(
            favoriteIds = favoriteIds,
            onToggleFavorite = { track ->
                val added = catalog.toggleFavorite(track.id)
                showToast(if (added) "Añadida a favoritos" else "Quitada de favoritos")
            },
            onAddToPlaylist = if (catalog.supportsLocalPlaylistEdits) {
                { track -> playlistSave = PlaylistSaveState(listOf(track)) }
            } else {
                null
            },
        )
    }

    if (isFullPlayerOpen && playbackState.current != null && playbackState.audioSettings.supportsVolumeControl) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(playback, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Las teclas y los auriculares pueden cambiar la salida incluso con la música en pausa.
                while (isActive) {
                    playback.refreshVolume()
                    delay(1_000L)
                }
            }
        }
    }

    LaunchedEffect(playbackState.isPlaying) {
        while (playbackState.isPlaying) {
            delay(1000L)
            playback.tickOneSecond()
        }
    }

    LaunchedEffect(playback) {
        playback.errors.collect { message ->
            val canSkip = message.contains("lenta", ignoreCase = true) ||
                message.contains("interrumpió", ignoreCase = true) ||
                message.contains("siguiente", ignoreCase = true)
            if (canSkip) {
                showToast(message, actionLabel = "Siguiente", onAction = { playback.skipNext() })
            } else {
                showToast(message)
            }
        }
    }
    LaunchedEffect(appSettingsController) {
        appSettingsController.downloadMessages.collect { showToast(it) }
    }

    LaunchedEffect(authState.errorMessage) {
        val message = authState.errorMessage ?: return@LaunchedEffect
        showToast(message)
        authController?.clearError()
    }

    CompositionLocalProvider(LocalTrackMenuActions provides trackMenuActions) {
    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                // La columna permanece fija aunque el minirreproductor suba con el dedo.
                Column(Modifier.onGloballyPositioned { expansion.travelPx = it.positionInRoot().y }) {
                    AnimatedVisibility(
                        visible = detailStack.isEmpty() &&
                            !isSearchOpen &&
                            activeTab == MainTab.HOME &&
                            appSettingsState.appUpdate.showBanner,
                        enter = fadeIn(tween(220)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 2 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
                    ) {
                        UpdateAvailableBanner(
                            state = appSettingsState.appUpdate,
                            onOpenDetails = { showUpdateDialog = true },
                            onDismiss = appSettingsController::dismissUpdateBanner,
                        )
                    }
                    if (playbackState.current != null) {
                        MiniPlayerBar(
                            playbackState = playbackState,
                            modifier = Modifier.graphicsLayer { translationY = expansion.miniOffsetPx }
                                .then(expandGesture),
                            onOpenFullPlayer = { expansion.open(openPlayer) },
                            onTogglePlayPause = { playback.togglePlayPause() },
                            onSkipNext = { playback.skipNext() },
                            onSkipPrevious = { playback.skipPrevious() },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    )
                    CompactBottomBar(
                        activeTab = activeTab,
                        showSelected = detailStack.isEmpty() && !isSearchOpen,
                        hasUpdateBadge = appSettingsState.appUpdate.hasUpdate,
                        onSelectTab = { tab ->
                            if (tab == MainTab.HOME && activeTab != MainTab.HOME) {
                                scope.launch { homeState.rotateRecommendations(catalog) }
                            }
                            isSearchOpen = false
                            activeTab = tab
                            detailStack.clear()
                        },
                    )
                }
            },
        ) { innerPadding ->
            val listBottomPadding = innerPadding.calculateBottomPadding() + 16.dp
            val activeDetail = detailStack.lastOrNull()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                if (activeDetail != null) {
                    when (activeDetail) {
                        is DetailRoute.Album -> AlbumDetailScreen(
                            albumId = activeDetail.id,
                            catalog = catalog,
                            playbackState = playbackState,
                            bottomContentPadding = listBottomPadding,
                            onBack = { detailStack.removeAt(detailStack.lastIndex) },
                            onPlayTracks = { tracks, startIndex, shuffle ->
                                playback.playTracks(tracks, startIndex, shuffle)
                            },
                            onPlayNext = ::playNext,
                            onEnqueue = ::enqueue,
                            onOpenArtist = { detailStack.add(DetailRoute.Artist(it)) },
                        )

                        is DetailRoute.Playlist -> PlaylistDetailScreen(
                            playlistId = activeDetail.id,
                            catalog = catalog,
                            playbackState = playbackState,
                            bottomContentPadding = listBottomPadding,
                            onBack = { detailStack.removeAt(detailStack.lastIndex) },
                            onPlayTracks = { tracks, startIndex, shuffle ->
                                playback.playTracks(tracks, startIndex, shuffle)
                            },
                            onEnqueueAll = { tracks ->
                                playback.enqueueAll(tracks)
                                showToast("${tracks.size} canciones añadidas a la cola")
                            },
                            onPlayNext = ::playNext,
                            onEnqueue = ::enqueue,
                            onOpenArtist = { detailStack.add(DetailRoute.Artist(it)) },
                            onOpenAlbum = { detailStack.add(DetailRoute.Album(it)) },
                        )

                        is DetailRoute.Artist -> ArtistDetailScreen(
                            artistId = activeDetail.id,
                            catalog = catalog,
                            playbackState = playbackState,
                            bottomContentPadding = listBottomPadding,
                            onBack = { detailStack.removeAt(detailStack.lastIndex) },
                            onPlayTracks = { tracks, startIndex, shuffle ->
                                playback.playTracks(tracks, startIndex, shuffle)
                            },
                            onPlayNext = ::playNext,
                            onEnqueue = ::enqueue,
                            onOpenAlbum = { detailStack.add(DetailRoute.Album(it)) },
                        )

                        is DetailRoute.HomeSection -> HomeSectionDetailScreen(
                            section = activeDetail.section,
                            playback = homePlayback,
                            actions = homeActions,
                            bottomContentPadding = listBottomPadding,
                            onBack = { detailStack.removeAt(detailStack.lastIndex) },
                            onPlayTracks = { tracks, shuffle -> playback.playTracks(tracks, 0, shuffle) },
                            catalog = catalog,
                        )
                    }
                } else if (isSearchOpen) {
                    PaintMusicSearchBar(
                        catalog = catalog,
                        profileButton = profileButton,
                        playbackState = playbackState,
                        bottomContentPadding = listBottomPadding,
                        isInteractive = !isFullPlayerOpen && !isQueueOpen && audioPanel == null,
                        onPlayTrack = { playback.playTrack(it) },
                        onPlayNext = ::playNext,
                        onEnqueue = ::enqueue,
                        onOpenAlbum = { detailStack.add(DetailRoute.Album(it)) },
                        onOpenPlaylist = { detailStack.add(DetailRoute.Playlist(it)) },
                        onOpenArtist = { detailStack.add(DetailRoute.Artist(it)) },
                        onClose = { isSearchOpen = false },
                    )
                } else {
                    when (activeTab) {
                        MainTab.HOME -> homeScrollState.SaveableStateProvider("home") {
                            HomeScreen(
                                state = homeState,
                                profileButton = profileButton,
                                catalog = catalog,
                                playback = homePlayback,
                                actions = homeActions,
                                bottomContentPadding = innerPadding.calculateBottomPadding(),
                                onSearch = ::openSearch,
                                onPlayAll = { playback.playTracks(it, 0, false) },
                                onOpenSection = { detailStack.add(DetailRoute.HomeSection(it)) },
                            )
                        }

                        MainTab.LIBRARY -> homeScrollState.SaveableStateProvider("library") {
                            val sessionHistory = remember(
                                catalog.listeningHistory,
                                playbackState.current?.track?.id,
                                playbackState.played.size,
                            ) {
                                if (catalog.listeningHistory != null) {
                                    emptyList()
                                } else {
                                    (listOfNotNull(playbackState.current) + playbackState.played.reversed())
                                        .map { it.track }
                                        .distinctBy { it.id }
                                }
                            }
                            LibraryScreen(
                                onPlayDownloads = { tracks, index -> playback.playTracks(tracks, index) },
                                onPlayTracks = { tracks, index -> playback.playTracks(tracks, index) },
                                catalog = catalog,
                                currentTrackId = playbackState.current?.track?.id,
                                isPlaying = playbackState.isPlaying,
                                isLoading = playbackState.isLoading,
                                bottomContentPadding = listBottomPadding,
                                onPlayTrack = { playback.playTrack(it) },
                                onPlayNext = ::playNext,
                                onEnqueue = ::enqueue,
                                onOpenAlbum = { detailStack.add(DetailRoute.Album(it)) },
                                onOpenPlaylist = { detailStack.add(DetailRoute.Playlist(it)) },
                                onOpenArtist = { detailStack.add(DetailRoute.Artist(it)) },
                                authState = authState,
                                offlineState = appSettingsState.offline,
                                downloadsState = downloadsState,
                                sessionHistoryTracks = sessionHistory,
                                onSignIn = { authController?.requestSignIn() },
                                onSignOut = {
                                    authController?.signOut()
                                    showToast("Sesión cerrada")
                                },
                                onOpenLocalAudio = onOpenLocalAudio,
                                onRefreshStorage = appSettingsController::refreshStorage,
                                onPauseDownload = appSettingsController::pauseDownload,
                                onResumeDownload = appSettingsController::resumeDownload,
                                onRetryDownload = appSettingsController::retryDownload,
                                onCancelDownload = appSettingsController::cancelDownload,
                                onPauseAllDownloads = appSettingsController::pauseAllDownloads,
                                onResumeAllDownloads = appSettingsController::resumeAllDownloads,
                            )
                        }

                        MainTab.SETTINGS -> SettingsScreen(
                            catalog = catalog,
                            playbackState = playbackState,
                            authState = authState,
                            appSettings = appSettingsState,
                            bottomContentPadding = listBottomPadding,
                            onSignIn = if (authController != null) {
                                { authController.requestSignIn() }
                            } else {
                                null
                            },
                            onSignOut = if (authController != null) {
                                {
                                    authController.signOut()
                                    showToast("Sesión cerrada")
                                }
                            } else {
                                null
                            },
                            onSelectChannel = if (authController != null) {
                                { pageId -> authController.selectChannel(pageId) }
                            } else {
                                null
                            },
                            onSelectThemeMode = appSettingsController::setThemeMode,
                            onToggleOfflineMode = { enabled ->
                                appSettingsController.setOfflineMode(enabled)
                                showToast(
                                    if (enabled) "Activando modo sin conexión…" else "Volviendo a modo en línea…",
                                )
                            },
                            onClearOfflineCache = appSettingsController::clearOfflineCache,
                            onRefreshStorage = appSettingsController::refreshStorage,
                            onToggleUserSourcesEnabled = appSettingsController::setUserSourcesEnabled,
                            onAddUserSource = appSettingsController::addUserSource,
                            onToggleUserSource = appSettingsController::setUserSourceEnabled,
                            onRemoveUserSource = appSettingsController::removeUserSource,
                            onClearUserSourceError = appSettingsController::clearUserSourceError,
                            onToggleSponsorBlock = appSettingsController::setSponsorBlockEnabled,
                            onCheckForUpdates = { appSettingsController.checkForUpdates(manual = true) },
                            onDownloadOrInstallUpdate = appSettingsController::downloadAndInstallUpdate,
                            onOpenInstallPermissionSettings = appSettingsController::openInstallPermissionSettings,
                            onOpenUpdateReleasePage = appSettingsController::openUpdateReleasePage,
                            onOpenSearch = ::openSearch,
                            downloadsState = downloadsState,
                            onSelectDownloadQuality = appSettingsController::setDownloadQuality,
                            onToggleDownloadWifiOnly = appSettingsController::setDownloadWifiOnly,
                        )
                    }
                }
            }
        }

        // Full-Screen Expandable Player Overlay
        AnimatedVisibility(
            visible = (isFullPlayerOpen || expansion.showPreview) && playbackState.current != null,
            modifier = Modifier.graphicsLayer {
                translationY = expansion.panelOffsetPx
                alpha = expansion.panelAlpha
            },
            enter = if (expansion.manualTransition) EnterTransition.None else slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(320, easing = FastOutSlowInEasing),
            ) + fadeIn(tween(220)),
            exit = if (expansion.manualTransition) ExitTransition.None else slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(280, easing = FastOutSlowInEasing),
            ) + fadeOut(tween(200)),
        ) {
            val currentTrack = playbackState.current?.track
            val isFavorite = currentTrack != null && currentTrack.id in favoriteIds
            val entryId = playbackState.current?.entryId
            val waveform = remember(playback, entryId) { entryId?.let(playback::observeWaveform) }

            FullPlayerScreen(
                playbackState = playbackState,
                isExpanded = isFullPlayerOpen,
                waveform = waveform,
                isFavorite = isFavorite,
                onCollapse = {
                    isLyricsOpen = false
                    isFullPlayerOpen = false
                },
                onToggleFavorite = {
                    if (currentTrack != null) {
                        val added = catalog.toggleFavorite(currentTrack.id)
                        showToast(if (added) "Añadida a favoritos" else "Quitada de favoritos")
                    }
                },
                onSeekTo = { playback.seekTo(it) },
                onToggleShuffle = { playback.toggleShuffle() },
                onSkipPrevious = { playback.skipPrevious() },
                onTogglePlayPause = { playback.togglePlayPause() },
                onSkipNext = { playback.skipNext() },
                onCycleRepeat = { playback.cycleRepeatMode() },
                onOpenQueue = { isQueueOpen = true },
                onToggleLyrics = if (canToggleLyrics) {
                    { isLyricsOpen = !isLyricsOpen }
                } else {
                    null
                },
                showLyrics = isLyricsOpen && !missingLyrics,
                lyricsOverlay = { LyricsOverlay(lyrics, playback, playbackState, onRetry = { lyricsRetry++ }, catalog = catalog) },
                onShowVolume = playback::showVolumePanel,
                onOpenAudioPanel = { audioPanel = it },
                onAddToPlaylist = if (catalog.supportsLocalPlaylistEdits && currentTrack != null) {
                    { playlistSave = PlaylistSaveState(listOf(currentTrack)) }
                } else {
                    null
                },
                onOpenArtist = { artistId ->
                    isLyricsOpen = false
                    isFullPlayerOpen = false
                    isSearchOpen = false
                    detailStack.add(DetailRoute.Artist(artistId))
                },
            )
            // Permite retomar el arrastre sobre la vista previa sin accionar sus controles.
            if (expansion.showPreview) Box(Modifier.fillMaxSize().then(expandGesture))
        }

        // Queue Bottom Sheet
        if (isQueueOpen) {
            QueueSheet(
                playbackState = playbackState,
                onDismiss = { isQueueOpen = false },
                onToggleAutoplay = { playback.setAutoplay(it) },
                onPlayEntry = { playback.playQueueEntry(it) },
                onMoveEntry = { entryId, moveUp -> playback.moveQueueItem(entryId, moveUp) },
                onRemoveEntry = { playback.removeFromQueue(it) },
                onSelectRadioMix = playback::setRadioMix,
                onClearQueue = {
                    val entries = playbackState.upNext
                    entries.forEach { playback.removeFromQueue(it.entryId) }
                    if (entries.isNotEmpty()) showToast("Cola limpiada")
                },
                onSaveQueueAsPlaylist = if (catalog.supportsLocalPlaylistEdits) {
                    {
                        val tracks = listOfNotNull(playbackState.current?.track) + playbackState.upNext.map { it.track }
                        if (tracks.isNotEmpty()) {
                            isQueueOpen = false
                            playlistSave = PlaylistSaveState(tracks, fromQueue = true)
                        }
                    }
                } else {
                    null
                },
            )
        }

        when (audioPanel) {
            PlayerAudioPanel.SLEEP_TIMER -> SleepTimerSheet(
                timer = playbackState.audioSettings.sleepTimer,
                onSet = playback::setSleepTimer,
                onDismiss = { audioPanel = null },
            )
            PlayerAudioPanel.SETTINGS -> AudioSettingsSheet(
                settings = playbackState.audioSettings,
                onDismiss = { audioPanel = null },
                onSetEqualizerPreset = playback::setEqualizerPreset,
                onSetSpeed = { playback.setPlaybackSpeed(it) },
                onSetPreservePitch = { playback.setPreservePitch(it) },
                onSetNormalization = { playback.setNormalization(it) },
                supportsPlaybackSpeed = playbackState.supportsPlaybackSpeed,
                onSetCrossfade = playback::setCrossfadeMillis,
                onSetPitchSemitones = playback::setPitchSemitones,
                onStop = if (playbackState.current == null) null else ({
                    playback.stop()
                    audioPanel = null
                    isFullPlayerOpen = false
                    isLyricsOpen = false
                }),
            )
            null -> Unit
        }

        playlistSave?.let { save ->
            SavePlaylistSheet(
                state = save,
                catalog = catalog,
                connected = authState.status == AuthStatusUi.AUTHENTICATED,
                onDismiss = { playlistSave = null },
                onSaved = { playlist ->
                    playlistSave = null
                    val message = if (save.fromQueue) {
                        "Cola guardada en «${playlist.title}»"
                    } else {
                        "Canción guardada en «${playlist.title}»"
                    }
                    showToast(message)
                },
            )
        }

        if (showUpdateDialog && appSettingsState.appUpdate.latestVersion != null &&
            (appSettingsState.appUpdate.hasUpdate || appSettingsState.appUpdate.status == AppUpdateStatusUi.ERROR)
        ) {
            AppUpdateDialog(
                state = appSettingsState.appUpdate,
                onDismiss = { showUpdateDialog = false },
                onDownloadOrInstall = appSettingsController::downloadAndInstallUpdate,
                onOpenPermissionSettings = appSettingsController::openInstallPermissionSettings,
                onOpenReleasePage = appSettingsController::openUpdateReleasePage,
            )
        }

        val snackbarTop = isFullPlayerOpen && playbackState.current != null
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = if (snackbarTop) {
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 16.dp, end = 16.dp)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (playbackState.current != null) 134.dp else 66.dp)
            },
        )
    }
    }
}

@Composable
private fun CompactBottomBar(
    activeTab: MainTab,
    showSelected: Boolean,
    hasUpdateBadge: Boolean,
    onSelectTab: (MainTab) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val unselectedColor = if (isLight) {
        colors.onSurfaceVariant
    } else {
        colors.onSurfaceVariant.copy(alpha = 0.82f)
    }
    Surface(
        color = colors.background,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                val selected = activeTab == tab && showSelected
                val icon: ImageVector = when (tab) {
                    MainTab.HOME -> PaintIcons.Home
                    MainTab.LIBRARY -> PaintIcons.Library
                    MainTab.SETTINGS -> PaintIcons.Settings
                }
                val tint = if (selected) colors.onBackground else unselectedColor
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = 48.dp, height = 26.dp)
                            .clip(CircleShape)
                            .background(if (selected) colors.surfaceContainerHighest else Color.Transparent),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                        if (tab == MainTab.SETTINGS && hasUpdateBadge) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-10).dp, y = 3.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary),
                            )
                        }
                    }
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
