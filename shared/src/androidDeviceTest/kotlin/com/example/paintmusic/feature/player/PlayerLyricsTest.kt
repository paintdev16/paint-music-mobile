package com.example.paintmusic.feature.player

import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.App
import com.example.paintmusic.awaitNode
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.bridge.FakePlaybackController
import com.example.paintmusic.core.model.LyricLineUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertTrue

class PlayerLyricsTest {
    @Test
    fun lyricsButtonFollowsTheCurrentTrackAndKeepsTheCoverWhenMissing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val catalog = object : CatalogGateway by FakeCatalogGateway() {
            private var attempts = 0

            override suspend fun lyrics(track: TrackUi) = when (track.id) {
                "trk_2" -> listOf(LyricLineUi("Texto de prueba"))
                "trk_3" -> emptyList()
                "trk_4" -> {
                    if (attempts++ == 0) error("Temporary failure")
                    listOf(LyricLineUi("Prueba de reintento"))
                }
                else -> null
            }
        }
        val scope = MainScope()
        val playback = FakePlaybackController(catalog, scope)
        val intent = Intent(instrumentation.targetContext, ComponentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        try {
            instrumentation.runOnMainSync {
                activity.setContent { App(catalogGateway = catalog, playbackController = playback) }
            }
            val next = awaitNode("mini player") { it.contentDescription?.toString() == "Siguiente" }
            val mini = generateSequence(next) { it.parent }.filter { it.isClickable }.elementAt(1)
            assertTrue(mini.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            awaitNode("full player") { it.contentDescription?.toString() == "Minimizar reproductor" }
            lyricsButton(enabled = false)
            playback.skipNext()
            assertTrue(lyricsButton(enabled = true).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            awaitNode("lyrics") { it.text?.toString() == "Texto de prueba" }
            playback.skipNext()
            lyricsButton(enabled = false)
            playback.skipNext()
            val button = lyricsButton(enabled = true)
            assertTrue(!button.isSelected)
            assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            val retry = awaitNode("retry") { it.text?.toString() == "Reintentar" }
            val action = generateSequence(retry) { it.parent }.first { it.isClickable }
            assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            awaitNode("lyrics after retry") { it.text?.toString() == "Prueba de reintento" }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            scope.cancel()
        }
    }

    private fun lyricsButton(enabled: Boolean): AccessibilityNodeInfo {
        val label = awaitNode("Letra enabled=$enabled") { node ->
            node.text?.toString() == "Letra" && generateSequence(node) { it.parent }.all { it.isEnabled } == enabled
        }
        return generateSequence(label) { it.parent }.first { it.isClickable || !it.isEnabled }
    }
}
