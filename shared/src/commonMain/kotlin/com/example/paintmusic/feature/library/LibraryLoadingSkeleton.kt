package com.example.paintmusic.feature.library

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
internal fun LibraryLoadingSkeleton(
    filter: LibraryFilter,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "library_skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.34f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 860),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "library_skeleton_alpha",
    )
    val barColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = pulse)
    val circular = filter == LibraryFilter.ARTISTS

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(6) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(if (circular) 50.dp else 54.dp)
                        .clip(if (circular) CircleShape else RoundedCornerShape(12.dp))
                        .background(barColor),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.68f else 0.52f)
                            .height(15.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.42f else 0.34f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}
