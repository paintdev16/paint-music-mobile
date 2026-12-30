package com.example.paintmusic.feature.library

import androidx.compose.ui.graphics.Color
import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibrarySortFilterTest {
    private val palette = CoverPalette(Color.Black, Color.DarkGray, Color.Gray, Color.White)

    private fun track(
        id: String,
        title: String,
        artist: String = "Artista",
        primaryArtist: String? = null,
        isFavorite: Boolean = false,
        artistId: String = "art_$id",
        albumId: String = "alb_$id",
    ) = TrackUi(
        id = id,
        title = title,
        artistName = artist,
        artistId = artistId,
        albumTitle = "Álbum",
        albumId = albumId,
        durationSec = 180,
        playCountText = "",
        palette = palette,
        isFavorite = isFavorite,
        primaryArtistName = primaryArtist,
    )

    @Test
    fun mergeLibrarySongsDeduplicatesAndSyncsFavoriteFlag() {
        val fav = track(id = "yt_1", title = "Uno", isFavorite = false)
        val libSame = track(id = "yt_1", title = "Uno (dup)", isFavorite = true)
        val libOnly = track(id = "yt_2", title = "Dos", isFavorite = true)

        val merged = mergeLibrarySongs(
            favoriteTracks = listOf(fav),
            librarySongs = listOf(libSame, libOnly),
            favoriteIds = setOf("yt_1"),
        )

        assertEquals(listOf("yt_1", "yt_2"), merged.map { it.id })
        assertEquals(true, merged[0].isFavorite)
        assertEquals(false, merged[1].isFavorite)
    }

    @Test
    fun filterLibrarySongsSupportsAllLikedAndLibraryScopes() {
        val songs = listOf(
            track(id = "a", title = "A", isFavorite = true),
            track(id = "b", title = "B", isFavorite = false),
            track(id = "c", title = "C", isFavorite = true),
        )
        val libraryIds = setOf("b", "c")

        assertEquals(listOf("a", "b", "c"), filterLibrarySongs(songs, libraryIds, SongsLibraryScope.ALL).map { it.id })
        assertEquals(listOf("a", "c"), filterLibrarySongs(songs, libraryIds, SongsLibraryScope.LIKED).map { it.id })
        assertEquals(listOf("b", "c"), filterLibrarySongs(songs, libraryIds, SongsLibraryScope.LIBRARY).map { it.id })
    }

    @Test
    fun sortTracksUsesHistoryRankAndTitleOrder() {
        val tracks = listOf(
            track(id = "1", title = "Zebra"),
            track(id = "2", title = "alfa"),
            track(id = "3", title = "Beta"),
        )
        val rank = mapOf("3" to 0, "1" to 1)

        assertEquals(listOf("1", "2", "3"), sortTracks(tracks, LibrarySort.RECENT, rank).map { it.id })
        assertEquals(listOf("2", "3", "1"), sortTracks(tracks, LibrarySort.TITLE_ASC, rank).map { it.id })
        assertEquals(listOf("1", "3", "2"), sortTracks(tracks, LibrarySort.TITLE_DESC, rank).map { it.id })
        assertEquals(listOf("3", "1", "2"), sortTracks(tracks, LibrarySort.MOST_PLAYED, rank).map { it.id })
    }

    @Test
    fun sortPlaylistsAndAlbumsSupportAlphabeticalAndSizeOrders() {
        val playlists = listOf(
            PlaylistUi("p1", "Beta", "Yo", "", palette, listOf("1")),
            PlaylistUi("p2", "alfa", "Yo", "", palette, listOf("1", "2", "3")),
            PlaylistUi("p3", "Gamma", "Yo", "", palette, emptyList()),
        )
        assertEquals(listOf("p1", "p2", "p3"), sortPlaylists(playlists, LibrarySort.RECENT).map { it.id })
        assertEquals(listOf("p2", "p1", "p3"), sortPlaylists(playlists, LibrarySort.TITLE_ASC).map { it.id })
        assertEquals(listOf("p3", "p1", "p2"), sortPlaylists(playlists, LibrarySort.TITLE_DESC).map { it.id })
        assertEquals(listOf("p2", "p1", "p3"), sortPlaylists(playlists, LibrarySort.MOST_PLAYED).map { it.id })

        val albums = listOf(
            AlbumUi("a1", "Uno", "Art", "art1", "2024", "", palette, listOf("1")),
            AlbumUi("a2", "Dos", "Art", "art1", "2025", "", palette, listOf("1", "2")),
        )
        assertEquals(listOf("a2", "a1"), sortAlbums(albums, LibrarySort.TITLE_ASC).map { it.id })
        assertEquals(listOf("a1", "a2"), sortAlbums(albums, LibrarySort.TITLE_DESC).map { it.id })
        assertEquals(listOf("a2", "a1"), sortAlbums(albums, LibrarySort.MOST_PLAYED).map { it.id })
    }

    @Test
    fun sortArtistsRanksByPlayCountWithAlphabeticalTieBreak() {
        val artists = listOf(
            ArtistUi("1", "Zoe", "", "", palette, emptyList(), emptyList()),
            ArtistUi("2", "Bad Bunny", "", "", palette, emptyList(), emptyList()),
            ArtistUi("3", "Ana", "", "", palette, emptyList(), emptyList()),
        )
        val history = listOf(
            track("h1", "T1", artist = "Bad Bunny feat. X", primaryArtist = "Bad Bunny"),
            track("h2", "T2", artist = "Bad Bunny"),
            track("h3", "T3", artist = "Zoe"),
        )

        assertEquals(listOf("2", "1", "3"), sortArtists(artists, LibrarySort.MOST_PLAYED, history).map { it.id })
        assertEquals(listOf("3", "2", "1"), sortArtists(artists, LibrarySort.TITLE_ASC, history).map { it.id })
        assertEquals(listOf("1", "2", "3"), sortArtists(artists, LibrarySort.TITLE_DESC, history).map { it.id })
    }

    @Test
    fun countsAndSyntheticIdGuardsWorkAsExpected() {
        val counts = computeLibraryCounts(
            playlistsCount = 4,
            songsCount = 20,
            albumsCount = 3,
            artistsCount = 7,
            downloadsCount = 2,
        )
        assertEquals(4, counts[LibraryFilter.PLAYLISTS])
        assertEquals(20, counts[LibraryFilter.SONGS])
        assertEquals(3, counts[LibraryFilter.ALBUMS])
        assertEquals(7, counts[LibraryFilter.ARTISTS])
        assertEquals(2, counts[LibraryFilter.DOWNLOADS])

        assertNull(realArtistIdOrNull(""))
        assertNull(realArtistIdOrNull("yt_art_abc"))
        assertEquals("UC123", realArtistIdOrNull("UC123"))

        assertNull(realAlbumIdOrNull(""))
        assertNull(realAlbumIdOrNull("yt_alb_xyz"))
        assertEquals("MPRE123", realAlbumIdOrNull("MPRE123"))
        assertTrue(filterLibrarySongs(emptyList(), emptySet(), SongsLibraryScope.LIKED).isEmpty())
    }
}
