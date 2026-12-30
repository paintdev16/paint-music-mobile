package com.example.paintmusic.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.DownloadAction
import com.example.paintmusic.core.ui.LocalTrackDurations
import com.example.paintmusic.core.ui.PaintIcons
import kotlinx.coroutines.flow.Flow

@Composable
fun FullPlayerScreen(
    playbackState: PlaybackUiState,
    isFavorite: Boolean,
    onCollapse: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSeekTo: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onSkipPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggleLyrics: (() -> Unit)?,
    lyricsOverlay: (@Composable () -> Unit)?,
    onShowVolume: () -> Unit,
    onOpenAudioPanel: (PlayerAudioPanel) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    waveform: Flow<Long>? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    isExpanded: Boolean = true,
    showLyrics: Boolean = lyricsOverlay != null,
) {
    val entry = playbackState.current ?: return
    val track = entry.track
    val local = track.id.startsWith("local-")
    val lyricsVisible = !local && showLyrics && lyricsOverlay != null
    var artworkColor by remember(track.id, track.thumbnailUrl) { mutableStateOf<Color?>(null) }
    val onColor: (Color) -> Unit = remember(track.id, track.thumbnailUrl) {
        { artworkColor = it }
    }
    var artworkAspect by remember(track.id, track.thumbnailUrl) {
        mutableStateOf(if (track.isWideThumbnail) 16f / 9f else 1f)
    }
    val onAspectRatio: (Float) -> Unit = remember(track.id, track.thumbnailUrl) {
        { ratio ->
            if (ratio.isFinite() && ratio > 0f) {
                artworkAspect = ratio.coerceIn(0.75f, 1.9f)
            }
        }
    }
    val coverKey = remember(track.id, track.thumbnailUrl, track.title, track.palette) {
        CoverKey(track.id, track.thumbnailUrl, track.title, track.palette)
    }
    val tint by animateColorAsState(artworkColor ?: track.palette.middle, tween(450), label = "coverTint")
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val topGlow = lerp(colors.background, tint, if (isLight) 0.16f else 0.30f)
    val panel = lerp(colors.background, tint, if (isLight) 0.08f else 0.16f)
    val accent = remember(tint, panel, colors.onBackground) {
        playerAccent(tint, panel, colors.onBackground)
    }

    val collapseThresholdPx = with(LocalDensity.current) { 80.dp.toPx() }
    val currentOnCollapse by rememberUpdatedState(onCollapse)
    val scope = rememberCoroutineScope()
    val collapse = remember { PlayerCollapseState(scope) }
    LaunchedEffect(isExpanded) {
        if (isExpanded) collapse.onReopen()
    }
    val collapseGesture = if (isExpanded && !lyricsVisible) {
        Modifier.pointerInput(collapse, collapseThresholdPx) {
            try {
                detectVerticalDragGestures(
                    onDragEnd = { collapse.endDrag(collapseThresholdPx, currentOnCollapse) },
                    onDragCancel = collapse::cancelDrag,
                    onVerticalDrag = { _, delta -> collapse.dragBy(delta) },
                )
            } finally {
                // Al cambiar de orientación o abrir la letra puede desaparecer el detector.
                collapse.cancelDrag()
            }
        }
    } else {
        Modifier
    }

    Surface(
        color = colors.background,
        contentColor = colors.onBackground,
        modifier = modifier.fillMaxSize().graphicsLayer { translationY = collapse.offsetPx },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
            val wide = maxWidth > maxHeight && maxWidth >= 570.dp
            val compact = maxHeight < 650.dp || maxWidth < 360.dp
            val inset = when {
                wide || maxWidth < 360.dp -> 16.dp
                else -> maxOf(24.dp, (maxWidth - 528.dp) / 2)
            }
            val header: @Composable () -> Unit = {
                PlayerHeader(
                    localSource = entry.isLocalSource,
                    waveform = waveform.takeIf {
                        playbackState.isPlaying && !playbackState.isLoading &&
                            playbackState.pendingSeekPositionSec == null && playbackState.audioSettings.volume > 0f
                    },
                    accent = accent,
                    overlay = false,
                    onCollapse = onCollapse,
                    onOpenAudioSettings = { onOpenAudioPanel(PlayerAudioPanel.SETTINGS) },
                )
            }

            val controls: @Composable (Modifier) -> Unit = { area ->
                Column(
                    area
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = inset)
                        .padding(top = if (compact) 4.dp else 10.dp, bottom = if (compact) 4.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TrackDetails(
                        track = track,
                        compact = compact,
                        accent = accent,
                        isFavorite = isFavorite,
                        publicLikes = if (local) null else playbackState.publicLikes,
                        onToggleFavorite = onToggleFavorite,
                        onArtist = if (local || track.artistId.isBlank()) null else {
                            {
                                onCollapse()
                                onOpenArtist(track.artistId)
                            }
                        },
                    )
                    key(entry.entryId) {
                        PlayerTimeline(
                            positionSec = playbackState.displayedPositionSec,
                            durationSec = LocalTrackDurations.current[track.id] ?: track.durationSec,
                            loading = playbackState.isLoading,
                            accent = accent,
                            onSeekTo = onSeekTo,
                            heatmap = if (local) null else playbackState.heatmap,
                            skipSegments = if (!local && playbackState.audioSettings.sponsorBlockEnabled) {
                                playbackState.skipSegments
                            } else {
                                emptyList()
                            },
                        )
                    }
                    Spacer(Modifier.height(if (compact) 0.dp else 6.dp))
                    PlaybackControls(
                        playing = playbackState.isPlaying,
                        loading = playbackState.isLoading,
                        canGoPrevious = playbackState.canGoPrevious,
                        shuffle = playbackState.shuffleEnabled,
                        repeatMode = playbackState.repeatMode,
                        compact = compact,
                        accent = accent,
                        onToggleShuffle = onToggleShuffle,
                        onSkipPrevious = onSkipPrevious,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onCycleRepeat = onCycleRepeat,
                    )
                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                    PlayerActions(
                        queueCount = playbackState.upNext.size,
                        showingLyrics = lyricsVisible,
                        audioSettings = playbackState.audioSettings,
                        accent = accent,
                        onOpenQueue = onOpenQueue,
                        onShowVolume = onShowVolume,
                        onOpenAudioPanel = onOpenAudioPanel,
                        onAddToPlaylist = onAddToPlaylist,
                        onToggleLyrics = if (local) null else onToggleLyrics,
                    )
                }
            }

            val backdrop = Brush.verticalGradient(
                0f to topGlow,
                0.52f to panel,
                1f to colors.background,
            )
            if (wide) {
                Column(Modifier.fillMaxSize().background(backdrop)) {
                    Box(collapseGesture) { header() }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            PlayerStage(
                                coverKey = coverKey,
                                aspectRatio = artworkAspect,
                                isPlaying = playbackState.isPlaying,
                                showLyrics = lyricsVisible,
                                lyricsOverlay = if (!local) lyricsOverlay else null,
                                tint = tint,
                                panel = panel,
                                onColor = onColor,
                                onAspectRatio = onAspectRatio,
                                wide = true,
                                inset = 20.dp,
                                modifier = Modifier.fillMaxSize().then(collapseGesture),
                            )
                        }
                        controls(Modifier.weight(1f))
                    }
                }
            } else {
                // Reserve the same space for the header and lyrics in both modes, even in split screen.
                val controlsHeight = (maxHeight - 252.dp).coerceAtLeast(96.dp)
                Column(
                    Modifier.fillMaxSize().background(backdrop),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(collapseGesture) { header() }
                    PlayerStage(
                        coverKey = coverKey,
                        aspectRatio = artworkAspect,
                        isPlaying = playbackState.isPlaying,
                        showLyrics = lyricsVisible,
                        lyricsOverlay = if (!local) lyricsOverlay else null,
                        tint = tint,
                        panel = panel,
                        onColor = onColor,
                        onAspectRatio = onAspectRatio,
                        wide = false,
                        inset = inset,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(collapseGesture),
                    )
                    controls(Modifier.fillMaxWidth().heightIn(max = controlsHeight))
                }
            }
        }
    }
}

private data class CoverKey(
    val id: String,
    val thumbnailUrl: String?,
    val title: String,
    val palette: CoverPalette,
)

@Composable
private fun PlayerStage(
    coverKey: CoverKey,
    aspectRatio: Float,
    isPlaying: Boolean,
    showLyrics: Boolean,
    lyricsOverlay: (@Composable () -> Unit)?,
    tint: Color,
    panel: Color,
    onColor: (Color) -> Unit,
    onAspectRatio: (Float) -> Unit,
    wide: Boolean,
    inset: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
) {
    val lyricsProgress by animateFloatAsState(
        targetValue = if (showLyrics) 1f else 0f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "lyricsProgress",
    )
    val background = MaterialTheme.colorScheme.background
    val cardShape = RoundedCornerShape(22.dp)
    val blurShape = RoundedCornerShape(if (wide) 24.dp else 0.dp)
    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.94f,
        animationSpec = tween(320),
        label = "artworkScale",
    )
    val animatedAspect by animateFloatAsState(
        targetValue = aspectRatio,
        animationSpec = tween(220),
        label = "artworkAspect",
    )
    val coverAlpha = (1f - lyricsProgress * 1.15f).coerceIn(0f, 1f)
    val coverScale = playScale * (1f - 0.08f * lyricsProgress)

    Box(modifier.clip(blurShape), contentAlignment = Alignment.Center) {
        // Capa 1A: fondo difuminado que aparece suavemente detrás de la letra (también en Android < 12 vía softFocus).
        Crossfade(
            targetState = coverKey,
            animationSpec = tween(320),
            label = "coverBackdrop",
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = lyricsProgress
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .clearAndSetSemantics {}
                .drawWithCache {
                    val veil = background.copy(alpha = 0.62f)
                    val mask = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.08f to Color.Black,
                        0.86f to Color.Black,
                        1f to Color.Transparent,
                    )
                    val bottomFade = Brush.verticalGradient(
                        0.68f to panel.copy(alpha = 0f),
                        1f to panel,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(veil)
                        if (!wide) drawRect(bottomFade)
                        drawRect(mask, blendMode = BlendMode.DstIn)
                    }
                }
                .blur((18f * lyricsProgress).dp),
        ) { cover ->
            ArtworkCover(
                palette = cover.palette,
                title = cover.title,
                thumbnailUrl = cover.thumbnailUrl,
                size = 320.dp,
                softFocus = true,
                shape = blurShape,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Capa 1B: tarjeta flotante nítida y sin recortes.
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = inset, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(
                targetState = coverKey,
                animationSpec = tween(320),
                label = "cover",
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .graphicsLayer {
                        alpha = coverAlpha
                        scaleX = coverScale
                        scaleY = coverScale
                    }
                    .aspectRatio(animatedAspect)
                    .shadow(
                        elevation = (18f * coverAlpha).dp,
                        shape = cardShape,
                        clip = false,
                        ambientColor = tint.copy(alpha = 0.44f * coverAlpha),
                        spotColor = tint.copy(alpha = 0.36f * coverAlpha),
                    )
                    .clip(cardShape)
                    .clearAndSetSemantics {},
            ) { cover ->
                ArtworkCover(
                    palette = cover.palette,
                    title = cover.title,
                    thumbnailUrl = cover.thumbnailUrl,
                    size = 320.dp,
                    fitContent = true,
                    shape = cardShape,
                    onArtworkColor = if (cover.id == coverKey.id && cover.thumbnailUrl == coverKey.thumbnailUrl) onColor else null,
                    onArtworkAspectRatio = if (cover.id == coverKey.id && cover.thumbnailUrl == coverKey.thumbnailUrl) onAspectRatio else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Capa 2: letra animada encima sin destruir la portada ni mover la cabecera.
        AnimatedVisibility(
            visible = showLyrics && lyricsOverlay != null,
            enter = fadeIn(tween(280, delayMillis = 60)) +
                slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 10 } +
                scaleIn(initialScale = 0.96f, animationSpec = tween(320, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(200)) +
                slideOutVertically(tween(240, easing = FastOutLinearInEasing)) { it / 14 },
            modifier = Modifier
                .widthIn(max = 576.dp)
                .fillMaxSize()
                .padding(horizontal = inset)
                .padding(bottom = if (!wide) 12.dp else 0.dp),
        ) {
            lyricsOverlay?.invoke()
        }
    }
}

@Composable
private fun PlayerHeader(
    localSource: Boolean,
    waveform: Flow<Long>?,
    accent: Color,
    overlay: Boolean,
    onCollapse: () -> Unit,
    onOpenAudioSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shade = if (overlay) {
        Modifier.background(
            Brush.verticalGradient(
                0f to colors.background.copy(alpha = 0.88f),
                0.64f to colors.background.copy(alpha = 0.64f),
                1f to colors.background.copy(alpha = 0f),
            ),
        ).padding(bottom = 24.dp)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier.fillMaxWidth().then(shade).statusBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val actionStyle = Modifier.background(colors.background.copy(alpha = 0.48f), CircleShape)
        IconButton(onClick = onCollapse, modifier = actionStyle) {
            Icon(PaintIcons.ChevronDown, contentDescription = "Minimizar reproductor")
        }
        Box(
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = colors.background.copy(alpha = 0.48f),
                contentColor = colors.onBackground,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaybackWaveform(waveform, accent)
                    Text(
                        text = if (localSource) "Local" else "En línea",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        IconButton(onClick = onOpenAudioSettings, modifier = actionStyle) {
            Icon(PaintIcons.Equalizer, contentDescription = "Ecualizador y audio")
        }
    }
}

@Composable
private fun TrackDetails(
    track: TrackUi,
    compact: Boolean,
    accent: Color,
    isFavorite: Boolean,
    publicLikes: Long?,
    onToggleFavorite: () -> Unit,
    onArtist: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val actionSize = 48.dp
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = track.title,
                style = if (compact) typography.titleLarge else typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artistAction = if (onArtist != null) {
                Modifier.clip(MaterialTheme.shapes.small).clickable(
                    onClickLabel = "Ver artista",
                    onClick = onArtist,
                )
            } else {
                Modifier
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 3.dp),
            ) {
                Text(
                    text = track.artistName,
                    style = typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).then(artistAction),
                )
                if (publicLikes != null && publicLikes > 0L) {
                    Text(
                        text = "·",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                    Icon(
                        imageVector = PaintIcons.HeartFilled,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = formatCompactCount(publicLikes),
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(actionSize), contentAlignment = Alignment.Center) {
                DownloadAction(track)
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(actionSize)) {
                Icon(
                    imageVector = if (isFavorite) PaintIcons.HeartFilled else PaintIcons.HeartOutline,
                    contentDescription = if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
                    tint = if (isFavorite) accent else colors.onBackground,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

private fun formatCompactCount(value: Long): String = when {
    value >= 1_000_000_000L -> "${((value / 100_000_000L) / 10.0).toString().removeSuffix(".0")}B"
    value >= 1_000_000L -> "${((value / 100_000L) / 10.0).toString().removeSuffix(".0")}M"
    value >= 1_000L -> "${((value / 100L) / 10.0).toString().removeSuffix(".0")}K"
    else -> value.toString()
}

// Retain the cover hue while keeping small highlighted controls legible on the tinted panel.
internal fun playerAccent(tint: Color, panel: Color, ink: Color): Color {
    val surface = panel.luminance() + 0.05f
    val candidate = lerp(tint, ink, 0.42f)
    val highlight = candidate.luminance() + 0.05f
    return if (maxOf(surface, highlight) / minOf(surface, highlight) >= 4.5f) candidate else lerp(tint, ink, 0.76f)
}
