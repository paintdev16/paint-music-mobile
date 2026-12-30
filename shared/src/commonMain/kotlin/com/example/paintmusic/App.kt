package com.example.paintmusic

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.tooling.preview.Preview
import com.example.paintmusic.core.bridge.AppSettingsController
import com.example.paintmusic.core.bridge.AuthController
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.bridge.FakePlaybackController
import com.example.paintmusic.core.bridge.InMemoryAppSettingsController
import com.example.paintmusic.core.bridge.PlaybackController
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.core.theme.PaintMusicTheme
import com.example.paintmusic.core.ui.LocalTrackDurations
import com.example.paintmusic.core.ui.LocalDownloads
import com.example.paintmusic.navigation.PaintMusicShell

@Composable
@Preview
fun App(
    catalogGateway: CatalogGateway? = null,
    playbackController: PlaybackController? = null,
    authController: AuthController? = null,
    appSettingsController: AppSettingsController? = null,
    onOpenLocalAudio: (() -> Unit)? = null,
) {
    val catalog = remember(catalogGateway) { catalogGateway ?: FakeCatalogGateway() }
    val scope = rememberCoroutineScope()
    val playback = remember(playbackController, catalog) {
        playbackController ?: FakePlaybackController(catalog, scope)
    }
    val settings = remember(appSettingsController) {
        appSettingsController ?: InMemoryAppSettingsController()
    }
    val appSettingsState by settings.state.collectAsState()
    val darkTheme = when (appSettingsState.themeMode) {
        ThemeModeUi.SYSTEM -> isSystemInDarkTheme()
        ThemeModeUi.LIGHT -> false
        ThemeModeUi.DARK -> true
    }

    PaintMusicTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(
            LocalTrackDurations provides catalog.trackDurations,
            LocalDownloads provides settings,
        ) {
            PaintMusicShell(
                catalog = catalog,
                playback = playback,
                authController = authController,
                appSettingsController = settings,
                onOpenLocalAudio = onOpenLocalAudio,
            )
        }
    }
}
