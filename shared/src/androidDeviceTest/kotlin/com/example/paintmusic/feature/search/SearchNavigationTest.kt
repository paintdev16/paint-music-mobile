package com.example.paintmusic.feature.search

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.App
import com.example.paintmusic.awaitNode
import kotlin.test.Test
import kotlin.test.assertTrue

class SearchNavigationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun settingsShortcutDoesNotReopenSearchOnLaterHomeVisits() = withApp {
        tap("Ajustes")
        visible("Apariencia")
        tap("Buscar música")
        searchField()
        tap("Cerrar búsqueda")
        visible("Para ti")

        tap("Biblioteca")
        visible("Buscar en biblioteca")
        tap("Inicio")
        visible("Para ti")
        tap("Ajustes")
        visible("Apariencia")
        tap("Inicio")
        visible("Para ti")
    }

    @Test
    fun leavingAnOpenSearchOrReselectingHomeReturnsToTheFeed() = withApp {
        tap("Buscar música")
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "eco")
        }
        assertTrue(searchField().performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        visible("Borrar consulta")
        tap("Biblioteca")
        visible("Buscar en biblioteca")
        tap("Inicio")
        visible("Para ti")
        tap("Buscar música")
        assertTrue(searchField().text.isNullOrEmpty())
        tap("Inicio")
        visible("Para ti")
    }

    private fun withApp(test: () -> Unit) {
        val intent = Intent(instrumentation.targetContext, ComponentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        try {
            instrumentation.runOnMainSync { activity.setContent { App() } }
            visible("Para ti")
            test()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun searchField() = awaitNode("focused search") { it.isEditable && it.isFocused }

    private fun visible(label: String) = awaitNode(label) {
        it.text?.toString() == label || it.contentDescription?.toString() == label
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
