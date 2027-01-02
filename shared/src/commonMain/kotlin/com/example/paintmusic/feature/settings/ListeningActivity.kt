package com.example.paintmusic.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.PaintIcons

@Composable
internal fun ListeningActivity(catalog: CatalogGateway, playback: PlaybackUiState, onExpand: () -> Unit) {
    val favorites by catalog.favoriteTrackIds.collectAsState()
    val playlists by catalog.savedPlaylists.collectAsState()
    val history = catalog.listeningHistory?.collectAsState()?.value ?: remember(playback.played, playback.current) {
        (listOfNotNull(playback.current) + playback.played.reversed()).map { it.track }.distinctBy { it.id }
    }
    val summary = remember(history.size, favorites.size, playlists.size) {
        activitySummary(history.size, favorites.size, playlists.size)
    }
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expandable = if (history.isEmpty()) Modifier else Modifier
        .clip(RoundedCornerShape(16.dp))
        .clickable(role = Role.Button) {
            expanded = !expanded
            if (expanded) onExpand()
        }
        .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.22f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().then(expandable),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Tu actividad",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                    )
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (history.isNotEmpty()) {
                    Icon(
                        PaintIcons.ChevronDown,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActivityStatTile(
                    value = history.size.toString(),
                    label = if (history.size == 1) "Canción" else "Canciones",
                    modifier = Modifier.weight(1f),
                )
                ActivityStatTile(
                    value = favorites.size.toString(),
                    label = if (favorites.size == 1) "Favorito" else "Favoritos",
                    modifier = Modifier.weight(1f),
                )
                ActivityStatTile(
                    value = playlists.size.toString(),
                    label = if (playlists.size == 1) "Playlist" else "Playlists",
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedVisibility(
                visible = expanded && history.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val artists = remember(history) { frequentArtists(history) }
                val duration = remember(history) { historyDuration(history) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.35f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Tiempo del historial",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Text(
                            duration,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                    }
                    if (artists.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Artistas frecuentes",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                artists.forEach { artist ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = colors.surfaceContainerHigh,
                                    ) {
                                        Text(
                                            text = artist,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
}

@Composable
private fun ActivityStatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurface,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun activitySummary(songs: Int, favorites: Int, playlists: Int): String {
    if (songs == 0 && favorites == 0 && playlists == 0) return "Aún no hay actividad"
    return listOf(
        if (songs == 1) "1 canción" else "$songs canciones",
        if (favorites == 1) "1 favorito" else "$favorites favoritos",
        if (playlists == 1) "1 playlist" else "$playlists playlists",
    ).joinToString(" · ")
}

internal fun historyDuration(tracks: List<TrackUi>): String {
    val seconds = tracks.sumOf { it.durationSec.coerceAtLeast(0).toLong() }
    val minutes = seconds / 60
    return when {
        seconds == 0L -> "Sin datos"
        minutes == 0L -> "Menos de 1 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

internal fun frequentArtists(tracks: List<TrackUi>): List<String> = tracks
    .map { (it.primaryArtistName?.takeIf(String::isNotBlank) ?: it.artistName).trim() }
    .filter { it.isNotBlank() && it != "YouTube Music" }
    .groupingBy { it }
    .eachCount()
    .entries
    .sortedByDescending { it.value }
    .take(5)
    .map { it.key }
