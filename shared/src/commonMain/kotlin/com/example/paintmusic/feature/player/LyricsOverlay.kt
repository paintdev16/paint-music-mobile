package com.example.paintmusic.feature.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.PlaybackController
import com.example.paintmusic.core.model.LyricLineUi
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.formatDuration
import com.example.paintmusic.core.ui.SkeletonBox
import com.example.paintmusic.core.ui.rememberSkeletonPhase
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

internal sealed interface LyricsContent {
    data object Loading : LyricsContent
    data object Missing : LyricsContent
    data object Failed : LyricsContent
    data class Ready(val lines: List<LyricLineUi>) : LyricsContent
}

@Composable
internal fun rememberLyricsContent(
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    expanded: Boolean,
    retry: Int,
): LyricsContent {
    val entry = playbackState.current ?: return LyricsContent.Missing
    val track = entry.track
    if (track.id.startsWith("local-")) return LyricsContent.Missing

    val waitingForDuration = track.durationSec == 0 && playbackState.isLoading
    // Reuse the result when reopening the same track, even if no lyrics were found.
    val result = remember(
        catalog, entry.entryId, track.id, track.title, track.primaryArtistName, track.durationSec, retry,
    ) {
        mutableStateOf<LyricsContent>(LyricsContent.Loading)
    }

    LaunchedEffect(result, expanded, waitingForDuration) {
        if (!expanded || waitingForDuration || result.value != LyricsContent.Loading) return@LaunchedEffect
        result.value = try {
            val lines = catalog.lyrics(track)
            if (lines.isNullOrEmpty() || lines.none { it.text.isNotBlank() }) {
                LyricsContent.Missing
            } else {
                LyricsContent.Ready(lines)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            LyricsContent.Failed
        }
    }

    return result.value
}

private const val VISUAL_LEAD_MS = 100L
private const val OFFSET_STEP_MS = 200L
private const val MAX_OFFSET_MS = 10_000L

@Composable
internal fun LyricsOverlay(
    content: LyricsContent,
    playback: PlaybackController,
    playbackState: PlaybackUiState,
    onRetry: () -> Unit,
    catalog: CatalogGateway? = null,
) {
    val entry = playbackState.current ?: return
    val trackId = entry.track.id
    var offsetMs by remember(trackId) { mutableLongStateOf(0L) }
    LaunchedEffect(catalog, trackId) {
        if (catalog != null) offsetMs = catalog.lyricOffsetMillis(trackId)
    }
    val updateOffset: (Long) -> Unit = { next ->
        val clamped = next.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        offsetMs = clamped
        catalog?.setLyricOffsetMillis(trackId, clamped)
    }
    val ink = MaterialTheme.colorScheme.onBackground
    Crossfade(
        targetState = content,
        animationSpec = tween(260),
        label = "lyricsContent",
        modifier = Modifier.fillMaxSize(),
    ) { current ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (current) {
                LyricsContent.Loading -> LyricsSkeleton(ink = ink)
                LyricsContent.Missing -> Unit
                LyricsContent.Failed -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("No se pudo cargar la letra", style = MaterialTheme.typography.titleMedium, color = ink)
                    FilledTonalButton(onClick = onRetry) { Text("Reintentar") }
                }
                is LyricsContent.Ready -> key(entry.entryId) {
                    LyricsLines(
                        lines = current.lines,
                        playback = playback,
                        seekInProgress = playbackState.pendingSeekPositionSec != null,
                        canSeek = !playbackState.isLoading,
                        offsetMs = offsetMs,
                        onAdjustOffset = if (catalog != null) updateOffset else null,
                        onSeek = { timestamp ->
                            if (playback.state.value.current?.entryId == entry.entryId) {
                                playback.seekToMillis((timestamp + offsetMs).coerceAtLeast(0L))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsLines(
    lines: List<LyricLineUi>,
    playback: PlaybackController,
    seekInProgress: Boolean,
    canSeek: Boolean,
    offsetMs: Long,
    onAdjustOffset: ((Long) -> Unit)?,
    onSeek: (Long) -> Unit,
) {
    val timeline = remember(lines) {
        lines.mapIndexedNotNull { index, line -> line.startMillis?.let { it to index } }
            .sortedBy { it.first }
            .distinctBy { it.first }
    }
    val synchronized = timeline.isNotEmpty()
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var following by remember(lines) { mutableStateOf(true) }
    var preferredLine by remember(lines) { mutableIntStateOf(-1) }
    var lastScrolledLine by remember(lines) { mutableIntStateOf(-1) }
    val positionState: State<Long>? = if (synchronized) {
        remember(playback) { playback.observePositionMillis() }
            .collectAsState(initial = playback.state.value.positionSec * 1000L)
    } else {
        null
    }
    val activeLine = if (synchronized && positionState != null) {
        val current by remember(timeline, positionState, offsetMs) {
            derivedStateOf {
                val preferredTime = lines.getOrNull(preferredLine)?.startMillis
                // Compensa la transición visual (~100 ms) y aplica el ajuste manual por canción.
                val elapsed = positionState.value + VISUAL_LEAD_MS - offsetMs
                val matchPosition = if (preferredTime != null && abs(preferredTime - elapsed) <= 40L) {
                    preferredTime
                } else {
                    elapsed
                }
                timeline.lastOrNull { it.first <= matchPosition }?.let { (time, index) ->
                    if (time == preferredTime) preferredLine else index
                }
            }
        }
        current
    } else {
        null
    }

    LaunchedEffect(dragged, synchronized) {
        if (dragged && synchronized) following = false
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxWidth < 360.dp || maxHeight < 300.dp
        val outerInset = if (maxWidth < 360.dp) 4.dp else 12.dp
        val minVerseHeight = 48.dp
        val verticalInset = if (synchronized) {
            ((maxHeight - minVerseHeight) * 0.5f).coerceAtLeast(0.dp)
        } else {
            maxHeight * 0.12f
        }
        val ink = MaterialTheme.colorScheme.onBackground
        val verseStyle = if (synchronized) {
            MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (compact) 19.sp else 23.sp,
                lineHeight = if (compact) 26.sp else 31.sp,
                letterSpacing = (-0.4).sp,
                fontWeight = FontWeight.Bold,
            )
        } else {
            MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (compact) 16.sp else 18.sp,
                lineHeight = if (compact) 24.sp else 27.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        LaunchedEffect(activeLine, following, dragged, maxWidth, maxHeight, seekInProgress) {
            if (!synchronized || !following || dragged || seekInProgress || maxHeight <= 0.dp) {
                return@LaunchedEffect
            }
            val index = activeLine ?: timeline.first().second
            val jump = lastScrolledLine >= 0 && abs(index - lastScrolledLine) > 4
            // Si el salto es grande (seek o cambio rápido) posiciona al instante sin arrastrar la lista.
            if (jump || listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                listState.scrollToItem(index)
            }
            lastScrolledLine = index
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return@LaunchedEffect
            val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
            val delta = item.offset + item.size / 2f - viewportCenter
            if (abs(delta) > 2f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val fade = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.055f to Color.Black.copy(alpha = 0.44f),
                        0.15f to Color.Black,
                        0.85f to Color.Black,
                        0.945f to Color.Black.copy(alpha = 0.44f),
                        1f to Color.Transparent,
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(fade, blendMode = BlendMode.DstIn)
                    }
                },
            contentPadding = PaddingValues(horizontal = outerInset, vertical = verticalInset),
            verticalArrangement = Arrangement.spacedBy(if (synchronized && !compact) 6.dp else 2.dp),
        ) {
            itemsIndexed(lines) { index, line ->
                if (line.text.isBlank()) {
                    Box(modifier = Modifier.height(12.dp))
                } else {
                    val current = index == activeLine
                    val timestamp = line.startMillis
                    val rowModifier = if (timestamp == null) {
                        Modifier.fillMaxWidth()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = minVerseHeight)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(
                                enabled = canSeek,
                                role = Role.Button,
                                onClickLabel = "Saltar a ${formatDuration((timestamp / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())}",
                            ) {
                                preferredLine = index
                                onSeek(timestamp)
                                following = true
                            }
                            .semantics { selected = current }
                    }
                    val lineColor by animateColorAsState(
                        targetValue = when {
                            !synchronized || current || activeLine == null -> ink
                            index < activeLine -> ink.copy(alpha = 0.62f)
                            else -> ink.copy(alpha = 0.74f)
                        },
                        animationSpec = tween(180),
                        label = "lyricHighlight",
                    )
                    val marker by animateColorAsState(
                        targetValue = if (current) ink else ink.copy(alpha = 0f),
                        animationSpec = tween(180),
                        label = "lyricMarker",
                    )
                    val verse = if (timestamp != null) {
                        rowModifier.drawWithCache {
                            val width = 3.dp.toPx()
                            val inset = 11.dp.toPx()
                            onDrawBehind {
                                drawRoundRect(
                                    color = marker,
                                    topLeft = Offset(0f, inset),
                                    size = Size(width, size.height - 2 * inset),
                                    cornerRadius = CornerRadius(width / 2),
                                )
                            }
                        }
                    } else {
                        rowModifier
                    }
                    val lineModifierPadded = verse.padding(horizontal = 12.dp, vertical = if (synchronized) 8.dp else 5.dp)
                    if (current && positionState != null && line.words.any { it.startMillis != null }) {
                        KaraokeLineText(
                            line = line,
                            positionState = positionState,
                            offsetMs = offsetMs,
                            ink = ink,
                            style = verseStyle,
                            modifier = lineModifierPadded,
                        )
                    } else {
                        Text(
                            text = line.text,
                            style = verseStyle,
                            color = lineColor,
                            modifier = lineModifierPadded,
                        )
                    }
                }
            }
        }

        if (synchronized && !following) {
            FilledTonalButton(
                onClick = { following = true },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                Text("Seguir reproducción")
            }
        }
        if (synchronized && following && onAdjustOffset != null) {
            LyricsOffsetChip(
                offsetMs = offsetMs,
                onAdjust = onAdjustOffset,
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp, end = 4.dp),
            )
        }
    }
}

@Composable
private fun LyricsSkeleton(ink: Color) {
    val phase = rememberSkeletonPhase(durationMillis = 1350)
    val base = ink.copy(alpha = 0.14f)
    val highlight = ink.copy(alpha = 0.30f)
    val widths = floatArrayOf(0.76f, 0.58f, 0.84f, 0.66f, 0.48f, 0.78f, 0.62f, 0.42f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.18f to Color.Black,
                    0.82f to Color.Black,
                    1f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            }
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        widths.forEachIndexed { index, fraction ->
            SkeletonBox(
                phase = phase,
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(if (index == 2) 24.dp else 19.dp),
                shape = RoundedCornerShape(10.dp),
                baseColor = base,
                highlightColor = highlight,
            )
        }
    }
}

@Composable
private fun KaraokeLineText(
    line: LyricLineUi,
    positionState: State<Long>,
    offsetMs: Long,
    ink: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val elapsedMs = positionState.value + VISUAL_LEAD_MS - offsetMs
    val dimmed = ink.copy(alpha = 0.42f)
    val annotated = buildAnnotatedString {
        var previousEndsWithSpace = true
        line.words.forEachIndexed { index, word ->
            val raw = word.text
            if (raw.isEmpty()) return@forEachIndexed
            val needsSpace = index > 0 && !previousEndsWithSpace && !raw.first().isWhitespace()
            if (needsSpace) append(' ')
            val start = word.startMillis
            val active = start != null && start <= elapsedMs
            withStyle(SpanStyle(color = if (active) ink else dimmed)) {
                append(raw)
            }
            previousEndsWithSpace = raw.last().isWhitespace()
        }
    }
    Text(
        text = if (annotated.isNotEmpty()) annotated else buildAnnotatedString { append(line.text) },
        style = style,
        modifier = modifier,
    )
}

@Composable
private fun LyricsOffsetChip(
    offsetMs: Long,
    onAdjust: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val tenths = (offsetMs / 100L).toInt()
    val sign = if (tenths > 0) "+" else if (tenths < 0) "−" else ""
    val absTenths = abs(tenths)
    val label = "$sign${absTenths / 10}.${absTenths % 10}s"
    Surface(
        shape = CircleShape,
        color = colors.surfaceContainerHigh.copy(alpha = 0.78f),
        contentColor = colors.onSurface,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(32.dp),
        ) {
            TextButton(
                onClick = { onAdjust(offsetMs - OFFSET_STEP_MS) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("−", style = MaterialTheme.typography.labelLarge)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (offsetMs != 0L) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier
                    .clickable(enabled = offsetMs != 0L) { onAdjust(0L) }
                    .padding(horizontal = 2.dp),
            )
            TextButton(
                onClick = { onAdjust(offsetMs + OFFSET_STEP_MS) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("+", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
