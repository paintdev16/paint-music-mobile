    package com.example.paintmusic

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.paintmusic.auth.GoogleLoginActivity
import com.example.paintmusic.bridge.AndroidAppSettingsController
import com.example.paintmusic.bridge.AndroidPaintCoreCatalogGateway
import com.example.paintmusic.bridge.AndroidPaintCorePlaybackController
import com.example.paintmusic.auth.AndroidPaintCoreAuthController
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.splash.PaintMusicSplashScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Delega el ciclo de vida del SDK, catálogo y reproductor a [PaintMusicRuntime]
 * para que la reproducción y la notificación continúen activas en segundo plano.
 */
internal class PaintMusicAndroidViewModel(application: Application) : AndroidViewModel(application) {
    private val runtime = PaintMusicRuntime.get(application)
    private var importJob: Job? = null
    val catalogGateway = runtime.catalogGateway
    val authController = runtime.authController
    val appSettingsController = runtime.appSettingsController
    val playbackController = runtime.playbackController

    fun openLocalAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importJob?.cancel()
        importJob = viewModelScope.launch {
            val errors = mutableListOf<String>()
            val tracks = uris.distinct().mapNotNull { uri ->
                try {
                    runtime.localAudio.import(uri).also { runtime.library.setDownloaded(it, true) }
                } catch (error: IOException) {
                    errors.add(error.localizedMessage ?: "No se pudo abrir el audio.")
                    null
                } catch (_: SecurityException) {
                    errors.add("No se pudo acceder al archivo.")
                    null
                } catch (_: IllegalArgumentException) {
                    errors.add("Android no pudo abrir el archivo seleccionado.")
                    null
                }
            }
            if (tracks.isNotEmpty()) {
                playbackController.playTracks(tracks)
                appSettingsController.refreshStorage()
            }
            val message = when (errors.size) {
                0 -> null
                1 -> errors.single()
                else -> "No se pudieron abrir ${errors.size} archivos."
            }
            message?.let { Toast.makeText(getApplication(), it, Toast.LENGTH_LONG).show() }
        }
    }
}

class MainActivity : ComponentActivity() {
    private var appViewModel: PaintMusicAndroidViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()

        super.onCreate(savedInstanceState)
        setVolumeControlStream(AudioManager.STREAM_MUSIC)

        val runtime = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application),
        )[PaintMusicAndroidViewModel::class.java]
        appViewModel = runtime

        splashScreen.setOnExitAnimationListener { splashScreenView ->
            ObjectAnimator.ofFloat(splashScreenView.view, View.ALPHA, 1f, 0f).apply {
                duration = 220L
                interpolator = AccelerateInterpolator()
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        splashScreenView.remove()
                    }
                })
                start()
            }
        }

        setContent {
            val appSettingsState by runtime.appSettingsController.state.collectAsState()
            val darkTheme = when (appSettingsState.themeMode) {
                ThemeModeUi.SYSTEM -> isSystemInDarkTheme()
                ThemeModeUi.LIGHT -> false
                ThemeModeUi.DARK -> true
            }

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            PaintMusicAndroidRoot(
                catalogGateway = runtime.catalogGateway,
                playbackController = runtime.playbackController,
                authController = runtime.authController,
                appSettingsController = runtime.appSettingsController,
                onLocalAudioSelected = runtime::openLocalAudio,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        appViewModel?.appSettingsController?.onAppResumed()
    }

    override fun onStop() {
        appViewModel?.playbackController?.persistPlaybackState()
        appViewModel?.authController?.persistRotatedCookie()
        super.onStop()
    }
}

@Composable
private fun PaintMusicAndroidRoot(
    catalogGateway: AndroidPaintCoreCatalogGateway,
    playbackController: AndroidPaintCorePlaybackController,
    authController: AndroidPaintCoreAuthController,
    appSettingsController: AndroidAppSettingsController,
    onLocalAudioSelected: (List<Uri>) -> Unit,
) {
    val context = LocalContext.current
    var showSplash by rememberSaveable { mutableStateOf(true) }
    var notificationPermissionRequested by rememberSaveable { mutableStateOf(false) }
    val playbackState by playbackController.state.collectAsState()
    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
        onLocalAudioSelected,
    )
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}

    LaunchedEffect(playbackState.current?.entryId, showSplash) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !showSplash &&
            !notificationPermissionRequested &&
            playbackState.current != null &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequested = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(authController) {
        authController.launchWebViewEvents.collect {
            context.startActivity(GoogleLoginActivity.createIntent(context))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        App(
            catalogGateway = catalogGateway,
            playbackController = playbackController,
            authController = authController,
            appSettingsController = appSettingsController,
            onOpenLocalAudio = { audioPicker.launch(arrayOf("audio/*")) },
        )

        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            ) + scaleOut(
                targetScale = 1.06f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            ),
        ) {
            PaintMusicSplashScreen(
                onSplashFinished = { showSplash = false },
            )
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
