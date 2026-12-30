package com.example.paintmusic.bridge

import com.paintcore.CatalogItemType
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

class PaintCorePublicHomeInstrumentedTest {
    @Test
    fun publicHomeReturnsTypedSectionsFromBrowse(): Unit = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 10_000
            val request = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = BufferedInputStream(socket.getInputStream())
                    val requestLine = input.readHttpLine()
                    val headers = generateSequence { input.readHttpLine() }
                        .takeWhile { it.isNotEmpty() }
                        .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    val body = ByteArray(headers.getValue("content-length").toInt())
                    DataInputStream(input).readFully(body)
                    val payload = HOME_FIXTURE.toByteArray(Charsets.UTF_8)
                    val responseHeaders = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json; charset=utf-8\r\n" +
                        "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(responseHeaders.toByteArray(Charsets.US_ASCII))
                        write(payload)
                        flush()
                    }
                    requestLine to JSONObject(body.toString(Charsets.UTF_8))
                }
            }
            val sdk = PaintCoreSdk(baseUrl = "http://127.0.0.1:${server.localPort}", clientVersion = "1.test")
            try {
                val section = sdk.publicHomeFeed().sections.single()
                assertEquals("Selección de prueba", section.title)
                val item = section.items.single()
                assertEquals(CatalogItemType.Track, item.type)
                assertEquals("demoTrack01", item.id)
                assertEquals("Pista de prueba", item.title)
                val (requestLine, body) = request.await()
                assertEquals("POST", requestLine.substringBefore(' '))
                assertEquals("/youtubei/v1/browse", requestLine.split(' ')[1].substringBefore('?'))
                assertEquals("FEmusic_home", body.getString("browseId"))
            } finally {
                sdk.close()
            }
        }
    }

    private fun InputStream.readHttpLine(): String = buildString {
        while (true) {
            val next = read()
            if (next == -1 || next == '\n'.code) break
            if (next != '\r'.code) append(next.toChar())
        }
    }

    private companion object {
        val HOME_FIXTURE = """
            {
              "contents": {"singleColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {
                "content": {"sectionListRenderer": {"contents": [{"musicCarouselShelfRenderer": {
                  "header": {"musicCarouselShelfBasicHeaderRenderer": {
                    "title": {"simpleText": "Selección de prueba"}
                  }},
                  "contents": [{"musicResponsiveListItemRenderer": {
                    "playlistItemData": {"videoId": "demoTrack01"},
                    "flexColumns": [
                      {"musicResponsiveListItemFlexColumnRenderer": {"text": {"simpleText": "Pista de prueba"}}},
                      {"musicResponsiveListItemFlexColumnRenderer": {"text": {"simpleText": "Artista de prueba"}}}
                    ]
                  }}]
                }}]}}
              }}]}}
            }
        """.trimIndent()
    }
}
