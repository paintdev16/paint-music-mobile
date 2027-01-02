package com.example.paintmusic.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.ui.TrackRowSkeleton
import com.example.paintmusic.core.ui.rememberSkeletonPhase

private val LibraryTitleFractions = floatArrayOf(0.68f, 0.52f, 0.74f, 0.58f, 0.64f, 0.48f)
private val LibrarySubtitleFractions = floatArrayOf(0.42f, 0.34f, 0.46f, 0.36f, 0.40f, 0.32f)

@Composable
internal fun LibraryLoadingSkeleton(
    filter: LibraryFilter,
    modifier: Modifier = Modifier,
) {
    val phase = rememberSkeletonPhase()
    val circular = filter == LibraryFilter.ARTISTS
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(6) { index ->
            TrackRowSkeleton(
                phase = phase,
                artworkSize = if (circular) 50.dp else 54.dp,
                artworkShape = if (circular) CircleShape else RoundedCornerShape(12.dp),
                titleFraction = LibraryTitleFractions[index],
                subtitleFraction = LibrarySubtitleFractions[index],
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardColor)
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            )
        }
    }
}
