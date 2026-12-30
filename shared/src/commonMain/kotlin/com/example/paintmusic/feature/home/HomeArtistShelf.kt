package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.ui.ArtistCircleCard

/** Carrusel horizontal de artistas circulares reutilizando [ArtistCircleCard]. */
@Composable
internal fun HomeArtistShelf(
    items: List<HomeItemUi>,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val artists = items.mapNotNull { (it as? HomeItemUi.ArtistItem)?.artist }
    if (artists.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = artists, key = { it.id }) { artist ->
            ArtistCircleCard(
                artist = artist,
                onClick = { onOpenArtist(artist.id) },
            )
        }
    }
}
