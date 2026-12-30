package com.example.paintmusic.bridge

import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PaintCoreCatalogDetailsInstrumentedTest {
    @Test
    fun loadsArtistDiscographyAndFollowsItsAlbumThroughTheSdk(): Unit = runBlocking {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 10_000
            val requests = async(Dispatchers.IO) {
                listOf(serveBrowseRequest(server, artistFixture), serveBrowseRequest(server, albumFixture))
            }
            val sdk = PaintCoreSdk(
                baseUrl = "http://127.0.0.1:" + server.localPort,
                clientVersion = "1.test",
            )
            val streams = AndroidStreamResolver(this, fetch = { null })
            val gateway = AndroidPaintCoreCatalogGateway(sdk, streams)
            try {
                val artist = assertNotNull(gateway.loadArtistDetail(ARTIST_ID))
                assertEquals("Artista de prueba", artist.artist.name)
                assertEquals(TRACK_ID, artist.topTracks.single().id)
                assertEquals(listOf(ALBUM_ID), artist.artist.albumIds)
                assertEquals(ALBUM_ID, artist.albums.single().id)

                val album = assertNotNull(gateway.loadAlbumDetail(artist.albums.single().id))
                assertEquals("Álbum de prueba", album.album.title)
                assertEquals(ARTIST_ID, album.album.artistId)
                assertEquals(ALBUM_ID, album.tracks.single().albumId)
                assertEquals(listOf(TRACK_ID), gateway.tracksForAlbum(ALBUM_ID).map { it.id })
                assertEquals(listOf(ARTIST_ID, ALBUM_ID), requests.await().map { it.getString("browseId") })
            } finally {
                sdk.close()
            }
        }
    }

    @Test
    fun appendsPlaylistPagesInOrderAndStopsOnARepeatedCursor(): Unit = runBlocking {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 10_000
            val requests = async(Dispatchers.IO) {
                listOf(
                    serveBrowseRequest(server, playlistFixture),
                    serveBrowseRequest(server, "{}"),
                    serveBrowseRequest(server, nextPlaylistFixture),
                )
            }
            val sdk = PaintCoreSdk(baseUrl = "http://127.0.0.1:" + server.localPort, clientVersion = "1.test")
            val streams = AndroidStreamResolver(this, fetch = { null })
            val gateway = AndroidPaintCoreCatalogGateway(sdk, streams)
            try {
                val first = assertNotNull(gateway.loadPlaylistDetail("VL$PLAYLIST_ID"))
                assertNotNull(first.cursor)
                assertEquals(listOf(TRACK_ID), first.tracks.map { it.id })

                assertFailsWith<PaintCoreException> { gateway.loadNextPlaylistPage(first) }
                assertEquals(listOf(TRACK_ID), gateway.tracksForPlaylist(PLAYLIST_ID).map { it.id })

                val second = gateway.loadNextPlaylistPage(first)
                val expected = listOf(TRACK_ID, OTHER_TRACK_ID, TRACK_ID)
                assertEquals(expected, second.tracks.map { it.id })
                assertEquals(expected, second.playlist.trackIds)
                assertEquals(expected, gateway.tracksForPlaylist("VL$PLAYLIST_ID").map { it.id })
                assertNull(second.cursor)
                assertEquals(second, gateway.loadNextPlaylistPage(second))

                val payloads = requests.await()
                assertEquals("VL$PLAYLIST_ID", payloads[0].getString("browseId"))
                assertEquals(listOf(NEXT_CURSOR, NEXT_CURSOR), payloads.drop(1).map { it.getString("continuation") })
            } finally {
                sdk.close()
            }
        }
    }

    private fun serveBrowseRequest(server: ServerSocket, fixture: String): JSONObject =
        server.accept().use { socket ->
            socket.soTimeout = 5_000
            val input = BufferedInputStream(socket.getInputStream())
            val request = input.readHttpLine().split(' ')
            assertEquals("POST", request[0])
            assertEquals("/youtubei/v1/browse", request[1].substringBefore('?'))
            val headers = generateSequence { input.readHttpLine() }
                .takeWhile { it.isNotEmpty() }
                .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
            val body = ByteArray(headers.getValue("content-length").toInt())
            DataInputStream(input).readFully(body)
            val payload = fixture.toByteArray(Charsets.UTF_8)
            val responseHeaders = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: " + payload.size + "\r\nConnection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(responseHeaders.toByteArray(Charsets.US_ASCII))
                write(payload)
                flush()
            }
            JSONObject(body.toString(Charsets.UTF_8))
        }

    private fun InputStream.readHttpLine(): String = buildString {
        while (true) {
            val next = read()
            if (next == -1 || next == '\n'.code) break
            if (next != '\r'.code) append(next.toChar())
        }
    }

    private fun browseFixture(header: String, additionalSections: String = "", tracks: String = trackFixture): String = """
        {
          "header": $header,
          "contents": {"singleColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {
            "selected": true,
            "content": {"sectionListRenderer": {"contents": [
              {"musicShelfRenderer": {"contents": [$tracks]}}$additionalSections
            ]}}
          }}]}}
        }
    """.trimIndent()

    private val trackFixture = trackFixture(TRACK_ID, "Pista de prueba")
    private val anotherTrackFixture = trackFixture(OTHER_TRACK_ID, "Otra pista")

    private fun trackFixture(id: String, title: String) = """
        {"musicResponsiveListItemRenderer": {
          "playlistItemData": {"videoId": "$id"},
          "flexColumns": [{"musicResponsiveListItemFlexColumnRenderer": {
            "text": {"runs": [{"text": "$title"}]}
          }}]
        }}
    """.trimIndent()

    private val artistFixture = browseFixture(
        """{"musicImmersiveHeaderRenderer": {"title": {"simpleText": "Artista de prueba"}}}""",
        """,
            {"musicCarouselShelfRenderer": {"contents": [{"musicTwoRowItemRenderer": {
              "title": {"simpleText": "Álbum de prueba"},
              "navigationEndpoint": {"browseEndpoint": {
                "browseId": "$ALBUM_ID",
                "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {
                  "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                }}
              }}
            }}]}}
        """.trimIndent(),
    )

    private val albumFixture = browseFixture(
        """{"musicDetailHeaderRenderer": {
          "title": {"simpleText": "Álbum de prueba"},
          "straplineTextOne": {"simpleText": "Artista de prueba"}
        }}""",
    )

    private val continuationFixture = """
        {"continuationItemRenderer": {"continuationEndpoint": {
          "continuationCommand": {"token": "$NEXT_CURSOR"}
        }}}
    """.trimIndent()

    private val playlistFixture = browseFixture(
        """{"musicDetailHeaderRenderer": {"title": {"simpleText": "Playlist de prueba"}}}""",
        tracks = "$trackFixture,$continuationFixture",
    )

    private val nextPlaylistFixture = """
        {"continuationContents": {"musicPlaylistShelfContinuation": {
          "contents": [$anotherTrackFixture,$trackFixture,$continuationFixture]
        }}}
    """.trimIndent()

    private companion object {
        const val ARTIST_ID = "UCdemoArtist"
        const val ALBUM_ID = "MPREbDemoAlbum"
        const val TRACK_ID = "demoTrack01"
        const val OTHER_TRACK_ID = "demoTrack02"
        const val PLAYLIST_ID = "PLdemoPlaylist"
        const val NEXT_CURSOR = "cursor-local-prueba"
    }
}
