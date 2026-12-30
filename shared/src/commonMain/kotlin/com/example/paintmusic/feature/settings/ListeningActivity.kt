package com.example.paintmusic.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
        .clickable(role = Role.Button) {
            expanded = !expanded
            if (expanded) onExpand()
        }
        .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).then(expandable)
            .heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Tu actividad", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (history.isNotEmpty()) {
            Icon(
                PaintIcons.ChevronDown,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(24.dp).rotate(if (expanded) 180f else 0f),
            )
        }
    }
    AnimatedVisibility(visible = expanded && history.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
        val artists = remember(history) { frequentArtists(history) }
        val duration = remember(history) { historyDuration(history) }
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Duración del historial", style = MaterialTheme.typography.titleSmall)
            Text(duration, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (artists.isNotEmpty()) {
                Text("Artistas frecuentes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Text(artists.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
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
