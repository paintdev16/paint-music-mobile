package com.example.paintmusic.feature.search

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.awaitNode
import com.example.paintmusic.core.bridge.FakeCatalogGateway
import com.example.paintmusic.core.model.PlaybackUiState
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertTrue

class SearchKeyboardTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun playbackAndPlayerOverlayReleaseFocusWithoutLosingTheQuery() {
        val intent = Intent(instrumentation.targetContext, ComponentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        val catalog = FakeCatalogGateway()
        val covered = mutableStateOf(false)
        val played = CountDownLatch(1)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    PaintMusicSearchBar(
                        catalog = catalog,
                        playbackState = PlaybackUiState(),
                        bottomContentPadding = 0.dp,
                        isInteractive = !covered.value,
                        onPlayTrack = { played.countDown() },
                        onPlayNext = {},
                        onEnqueue = {},
                        onOpenAlbum = {},
                        onOpenPlaylist = {},
                        onOpenArtist = {},
                        onClose = {},
                    )
                }
            }
            val title = "Eco Ultravioleta"
            val query = title.lowercase()
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
            }
            val field = awaitNode("focused search") { it.isEditable && it.isFocused }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            val result = awaitNode("quick result") { !it.isEditable && it.text?.toString() == title }
            val row = generateSequence(result) { it.parent }.first { it.isClickable }
            assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            assertTrue(played.await(5, TimeUnit.SECONDS))
            val saved = awaitNode("unfocused query after playback") {
                it.isEditable && !it.isFocused && it.text?.toString() == query
            }
            assertTrue(saved.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            awaitNode("editing again") { it.isEditable && it.isFocused }
            instrumentation.runOnMainSync { covered.value = true }
            awaitNode("unfocused search under player") { it.isEditable && !it.isFocused }

            // Leave the activity and return without recreating its search state.
            val other = instrumentation.startActivitySync(
                Intent(activity, Activity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            instrumentation.runOnMainSync { other.finish() }
            awaitNode("unfocused search after resume") { it.isEditable && !it.isFocused }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val insets = checkNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView))
                check(!insets.isVisible(WindowInsetsCompat.Type.ime())) { "Keyboard reopened on resume" }
            }

            instrumentation.runOnMainSync { covered.value = false }
            instrumentation.waitForIdleSync()
            awaitNode("preserved query after minimizing") {
                it.isEditable && !it.isFocused && it.text?.toString() == query
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
