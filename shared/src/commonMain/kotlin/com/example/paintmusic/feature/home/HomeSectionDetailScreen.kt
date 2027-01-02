package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.TrackRowSkeleton
import com.example.paintmusic.core.ui.rememberSkeletonPhase
import kotlinx.coroutines.CancellationException

internal fun String.isLoadablePlaylistToken(): Boolean {
    val token = trim()
    return token.startsWith("VL") ||
        token.startsWith("PL") ||
        token.startsWith("RD") ||
        token.startsWith("OLAK") ||
        token.startsWith("LL") ||
        token.startsWith("LM")
}

@Composable
internal fun HomeSectionDetailScreen(
    section: HomeSectionUi,
    playback: HomePlayback,
    actions: HomeActions,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackUi>, Boolean) -> Unit,
    catalog: CatalogGateway? = null,
    modifier: Modifier = Modifier,
) {
    var displayedItems by remember(section.id, section.items) { mutableStateOf(section.items) }
    var loadingExtra by remember(section.id, section.paginationToken) { mutableStateOf(false) }

    LaunchedEffect(section.id, section.paginationToken, catalog) {
        val token = section.paginationToken?.takeIf { it.isLoadablePlaylistToken() } ?: return@LaunchedEffect
        val gateway = catalog ?: return@LaunchedEffect
        loadingExtra = true
        try {
            val detail = gateway.loadPlaylistDetail(token)
            if (detail != null && detail.tracks.isNotEmpty()) {
                val existingIds = section.items.mapNotNull { it.trackOrNull?.id }.toSet()
                val extra = detail.tracks
                    .filterNot { it.id in existingIds }
                    .distinctBy { it.id }
                    .map { HomeItemUi.TrackItem(it) }
                if (extra.isNotEmpty()) {
                    displayedItems = section.items + extra
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Mantiene los ítems recibidos en memoria si falla la colección remota.
        } finally {
            loadingExtra = false
        }
    }

    val tracks = remember(displayedItems) { displayedItems.mapNotNull { it.trackOrNull } }
    val skeletonPhase = if (loadingExtra) rememberSkeletonPhase() else null
    LazyColumn(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
    ) {
        item(key = "section_detail_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(PaintIcons.ArrowBack, contentDescription = "Volver")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }
        }
        if (tracks.size >= 2) {
            item(key = "section_detail_actions") {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = HomeMargin, vertical = 6.dp)) {
                    val compact = maxWidth < 320.dp * LocalDensity.current.fontScale
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPlayTracks(tracks, false) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(10.dp),
                        ) {
                            Icon(PaintIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (compact) "Reproducir" else "Reproducir todo")
                        }
                        FilledTonalButton(
                            onClick = { onPlayTracks(tracks, true) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(10.dp),
                        ) {
                            Icon(PaintIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Aleatorio")
                        }
                    }
                }
            }
        }
        itemsIndexed(displayedItems, key = { index, item -> "$index:${item.itemKey}" }) { _, item ->
            HomeItemRow(item, playback, actions)
        }
        if (loadingExtra && skeletonPhase != null) {
            items(2, key = { "section_detail_skeleton_$it" }) {
                TrackRowSkeleton(
                    phase = skeletonPhase,
                    modifier = Modifier.padding(horizontal = HomeMargin),
                )
            }
        }
    }
}
