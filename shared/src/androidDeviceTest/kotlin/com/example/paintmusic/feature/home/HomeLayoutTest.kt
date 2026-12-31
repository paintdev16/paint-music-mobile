package com.example.paintmusic.feature.home

import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.App
import com.example.paintmusic.awaitNode
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.HomeFeedSource
import com.example.paintmusic.core.model.HomeFeedUi
import com.example.paintmusic.core.model.HomeItemUi
import com.example.paintmusic.core.model.HomeSectionLayout
import com.example.paintmusic.core.model.HomeSectionUi
import kotlin.test.Test
import kotlin.test.assertTrue

class HomeLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val fake = FakeCatalogGateway()
    private val albums = fake.allAlbums().mapIndexed { i, album ->
        HomeItemUi.AlbumItem(album.copy(title = "Álbum ${i + 1}"))
    }
    private val catalog = object : CatalogGateway by fake {
        override suspend fun loadHomeFeedAsync(chipId: String, forceRefresh: Boolean): HomeFeedUi {
            val tracks = fake.allTracks()
            val songs = List(8) { i ->
                val track = tracks[i % tracks.size]
                val title = if (i == 1) "Canción de una noche de verano" else "Canción ${i + 1}"
                HomeItemUi.TrackItem(track.copy(id = "track-$i", title = title))
            }
            return HomeFeedUi(
                source = HomeFeedSource.OFFICIAL_PUBLIC,
                sections = listOf(
                    HomeSectionUi(
                        id = "quick",
                        title = "Selecciones rápidas",
                        layout = HomeSectionLayout.HORIZONTAL_GRID,
                        items = songs,
                        canSeeAll = true,
                        canPlayAll = true,
                    ),
                    HomeSectionUi(
                        id = "media",
                        title = "Para descubrir",
                        layout = HomeSectionLayout.HORIZONTAL_GRID,
                        items = albums + HomeItemUi.ArtistItem(fake.allArtists().first()),
                    ),
                ),
            )
        }
    }

    @Test
    fun compactHomeKeepsMixedContentVisible() = withHome(compact = true) {
        val search = bounds("Buscar música")
        val title = bounds("Selecciones rápidas")
        val song = bounds("Canción 1")
        assertTrue(title.top >= search.bottom && song.top >= title.bottom)
        scrollForward("Selecciones rápidas")
        val album = bounds("Álbum 1")
        assertTrue(album.bottom <= bounds("Biblioteca").top)
    }

    @Test
    fun horizontalPagingKeepsTheNextSongsAligned() = withHome(compact = true) {
        val start = bounds("Canción 1")
        scrollForward("Canción 1")
        awaitNode("Segunda página de canciones") { node ->
            node.text?.toString() == "Canción 5" &&
                Rect().also { node.getBoundsInScreen(it) }.left == start.left
        }
        assertTrue(bounds("Canción 8").bottom <= bounds("Biblioteca").top)
    }

    @Test
    fun fullSongListIsReachableFromTheHeader() = withHome(compact = false) {
        bounds("Canción 1")
        awaitNode("Ver todo") { node ->
            (node.text?.toString() == "Ver todo" || node.contentDescription?.toString() == "Ver todo") &&
                generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        awaitNode("Acción de reproducción") { it.text?.toString() in listOf("Reproducir todo", "Reproducir") }
        bounds("Canción 5")
    }

    private fun scrollForward(text: String) {
        awaitNode("Desplazar $text") { node ->
            node.text?.toString() == text &&
                generateSequence(node) { it.parent }.firstOrNull { it.isScrollable }
                    ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true
        }
        instrumentation.waitForIdleSync()
    }

    private fun bounds(text: String): Rect {
        val node = awaitNode(text) { it.text?.toString() == text && it.isVisibleToUser }
        return Rect().also { node.getBoundsInScreen(it) }
    }

    private fun withHome(compact: Boolean, test: () -> Unit) {
        val context = instrumentation.targetContext
        val intent = Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        try {
            instrumentation.runOnMainSync {
                val density = activity.resources.displayMetrics.widthPixels / 320f
                activity.setContent {
                    val screen = if (compact) Density(density, 1.3f) else LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides screen) {
                        App(catalogGateway = catalog)
                    }
                }
            }
            test()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
