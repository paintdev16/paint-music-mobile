package com.example.paintmusic.feature.search

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paintmusic.App
import com.example.paintmusic.awaitNode
import com.example.paintmusic.core.bridge.AuthController
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import kotlinx.coroutines.flow.MutableStateFlow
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
        visible("Colección local")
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
        visible("Colección local")
        tap("Inicio")
        visible("Para ti")
        tap("Buscar música")
        assertTrue(searchField().text.isNullOrEmpty())
        tap("Inicio")
        visible("Para ti")
    }

    @Test
    fun profileIsOnlyAvailableWhileSignedInAndOpensAccountSettings() {
        val auth = object : AuthController {
            override val state = MutableStateFlow(AuthUiState(isSupported = true))
            override fun requestSignIn() {
                state.value = state.value.copy(status = AuthStatusUi.AUTHENTICATED)
            }
            override fun signOut() {
                state.value = AuthUiState(isSupported = true)
            }
            override fun clearError() = Unit
        }
        val profile = "Abrir perfil en Ajustes"
        withApp(auth) {
            val automation = instrumentation.uiAutomation
            assertTrue(automation.rootInActiveWindow.findAccessibilityNodeInfosByText(profile).isEmpty())
            auth.requestSignIn()
            tap(profile)
            visible("Salir")
            tap("Inicio")
            tap("Buscar música")
            searchField()
            tap(profile)
            tap("Salir")
            visible("Acceder")
            tap("Inicio")
            visible("Para ti")
            assertTrue(automation.rootInActiveWindow.findAccessibilityNodeInfosByText(profile).isEmpty())
        }
    }

    private fun withApp(auth: AuthController? = null, test: () -> Unit) {
        val intent = Intent(instrumentation.targetContext, ComponentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as ComponentActivity
        try {
            instrumentation.runOnMainSync { activity.setContent { App(authController = auth) } }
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
