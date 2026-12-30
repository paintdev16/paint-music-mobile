package com.example.paintmusic.feature.library

import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi

internal enum class LibraryFilter(val label: String) {
    PLAYLISTS("Playlists"),
    SONGS("Canciones"),
    ALBUMS("Álbumes"),
    ARTISTS("Artistas"),
    DOWNLOADS("Descargas"),
}

internal enum class SongsLibraryScope(val label: String) {
    ALL("Todas"),
    LIKED("Me gusta"),
    LIBRARY("En biblioteca"),
}

internal enum class LibrarySort(val label: String) {
    RECENT("Recientes"),
    TITLE_ASC("A-Z"),
    TITLE_DESC("Z-A"),
    MOST_PLAYED("Más reproducidas"),
}

internal fun recentLibraryTracks(history: List<TrackUi>): List<TrackUi> =
    history.asSequence().distinctBy { it.id }.take(12).toList()

internal fun mergeLibrarySongs(
    favoriteTracks: List<TrackUi>,
    librarySongs: List<TrackUi>,
    favoriteIds: Set<String>,
): List<TrackUi> = (favoriteTracks + librarySongs)
    .distinctBy { it.id }
    .map { track ->
        val liked = track.id in favoriteIds
        if (track.isFavorite == liked) track else track.copy(isFavorite = liked)
    }

internal fun filterLibrarySongs(
    allSongs: List<TrackUi>,
    librarySongIds: Set<String>,
    scope: SongsLibraryScope,
): List<TrackUi> = when (scope) {
    SongsLibraryScope.ALL -> allSongs
    SongsLibraryScope.LIKED -> allSongs.filter { it.isFavorite }
    SongsLibraryScope.LIBRARY -> allSongs.filter { it.id in librarySongIds }
}

internal fun sortPlaylists(
    playlists: List<PlaylistUi>,
    sort: LibrarySort,
): List<PlaylistUi> = when (sort) {
    LibrarySort.RECENT -> playlists
    LibrarySort.TITLE_ASC -> playlists.sortedBy { it.title.lowercase() }
    LibrarySort.TITLE_DESC -> playlists.sortedByDescending { it.title.lowercase() }
    LibrarySort.MOST_PLAYED -> playlists.sortedByDescending { it.trackIds.size }
}

internal fun sortTracks(
    tracks: List<TrackUi>,
    sort: LibrarySort,
    historyRank: Map<String, Int>,
): List<TrackUi> = when (sort) {
    LibrarySort.RECENT -> tracks
    LibrarySort.TITLE_ASC -> tracks.sortedBy { it.title.lowercase() }
    LibrarySort.TITLE_DESC -> tracks.sortedByDescending { it.title.lowercase() }
    LibrarySort.MOST_PLAYED -> tracks.sortedBy { historyRank[it.id] ?: Int.MAX_VALUE }
}

internal fun sortAlbums(
    albums: List<AlbumUi>,
    sort: LibrarySort,
): List<AlbumUi> = when (sort) {
    LibrarySort.RECENT -> albums
    LibrarySort.TITLE_ASC -> albums.sortedBy { it.title.lowercase() }
    LibrarySort.TITLE_DESC -> albums.sortedByDescending { it.title.lowercase() }
    LibrarySort.MOST_PLAYED -> albums.sortedByDescending { it.trackIds.size }
}

internal fun sortArtists(
    artists: List<ArtistUi>,
    sort: LibrarySort,
    historyTracks: List<TrackUi>,
): List<ArtistUi> {
    if (sort == LibrarySort.RECENT) return artists
    return when (sort) {
        LibrarySort.RECENT -> artists
        LibrarySort.TITLE_ASC -> artists.sortedBy { it.name.lowercase() }
        LibrarySort.TITLE_DESC -> artists.sortedByDescending { it.name.lowercase() }
        LibrarySort.MOST_PLAYED -> {
            val artistPlayCounts = historyTracks
                .mapNotNull { track ->
                    track.primaryArtistName?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
                        ?: track.artistName.trim().lowercase().takeIf(String::isNotEmpty)
                }
                .groupingBy { it }
                .eachCount()
            artists.sortedWith(
                compareByDescending<ArtistUi> { artistPlayCounts[it.name.trim().lowercase()] ?: 0 }
                    .thenBy { it.name.lowercase() },
            )
        }
    }
}

internal fun computeLibraryCounts(
    playlistsCount: Int,
    songsCount: Int,
    albumsCount: Int,
    artistsCount: Int,
    downloadsCount: Int,
): Map<LibraryFilter, Int> = mapOf(
    LibraryFilter.PLAYLISTS to playlistsCount,
    LibraryFilter.SONGS to songsCount,
    LibraryFilter.ALBUMS to albumsCount,
    LibraryFilter.ARTISTS to artistsCount,
    LibraryFilter.DOWNLOADS to downloadsCount,
)

internal fun realArtistIdOrNull(artistId: String): String? =
    artistId.takeIf { it.isNotBlank() && !it.startsWith("yt_art_") }

internal fun realAlbumIdOrNull(albumId: String): String? =
    albumId.takeIf { it.isNotBlank() && !it.startsWith("yt_alb_") }
