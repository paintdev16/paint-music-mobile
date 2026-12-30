package com.example.paintmusic.feature.playlist

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.App
import com.example.paintmusic.awaitNode
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SavePlaylistTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun createFromThePlayerAndAddToAnExistingPlaylist() {
        val catalog = FakeCatalogGateway()
        val track = catalog.allTracks().first()
        val existing = catalog.savedPlaylists.value.first { track.id !in it.trackIds }
        val intent = Intent(instrumentation.targetContext, ComponentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        try {
            instrumentation.runOnMainSync { activity.setContent { App(catalogGateway = catalog) } }
            awaitNode("home") { it.text?.toString() == "Para ti" }
            tap("Biblioteca")
            awaitNode("library") { it.text?.toString() == "Colección local" }
            val next = awaitNode("mini player") { it.contentDescription?.toString() == "Siguiente" }
            val mini = generateSequence(next) { it.parent }.filter { it.isClickable }.elementAt(1)
            assertTrue(mini.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            tap("Guardar en playlist")
            awaitNode("playlist picker") { it.text?.toString() == "Nueva playlist" }
            tap("Nueva playlist")
            val input = awaitNode("playlist name") { it.isEditable && it.isFocused }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "  Mi selección  ")
            }
            assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            tap("Crear y guardar")
            awaitNode("return to player") { it.contentDescription?.toString() == "Minimizar reproductor" }
            val created = catalog.savedPlaylists.value.single { it.title == "Mi selección" }
            assertEquals(listOf(track.id), created.trackIds)

            tap("Guardar en playlist")
            awaitNode("saved row disabled") { node ->
                node.text?.toString() == created.title && generateSequence(node) { it.parent }.any { !it.isEnabled }
            }
            tap(existing.title)
            awaitNode("saved and closed") { it.contentDescription?.toString() == "Minimizar reproductor" }
            assertEquals(existing.trackIds + track.id, catalog.getPlaylist(existing.id)?.trackIds)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun tap(label: String) {
        awaitNode("tap $label") { node ->
            if (node.text?.toString() != label && node.contentDescription?.toString() != label) {
                return@awaitNode false
            }
            generateSequence(node) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        instrumentation.waitForIdleSync()
    }
}
