package com.example.paintmusic.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.TrackArtwork

internal fun recentHomeTracks(history: List<TrackUi>): List<TrackUi> =
    history.asSequence().distinctBy { it.id }.take(12).toList()

@Composable
internal fun RecentTracks(
    tracks: List<TrackUi>,
    side: Dp,
    currentId: String?,
    playing: Boolean,
    loading: Boolean,
    onPlay: (TrackUi) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    HomeShelf("Recientes", tracks, { it.id }) { track ->
        val current = currentId == track.id
        Column(
            modifier = Modifier.width(side)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClickLabel = if (current && playing) "Pausar" else "Reproducir") { onPlay(track) }
                .padding(bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TrackArtwork(track, current, playing, loading, side = side)
            Text(
                text = track.title,
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.titleSmall,
                color = if (current) colors.primary else colors.onSurface,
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
