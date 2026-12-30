package com.example.paintmusic.auth

import android.content.Context
import android.util.Log
import com.example.paintmusic.core.bridge.AuthController
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import com.paintcore.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Controlador de autenticación de YouTube Music para Android.
 *
 * - Restaura automáticamente la sesión cifrada desde [AndroidSessionStore] al iniciar.
 * - Coordina el flujo temporal de WebView ([GoogleLoginActivity]) y activa la sesión en [PaintCoreSdk].
 * - Notifica a la capa de catálogo cuando la sesión cambia para sincronizar Home, favoritos y playlists.
 */
internal class AndroidPaintCoreAuthController(
    context: Context,
    private val sdk: PaintCoreSdk?,
    private val scope: CoroutineScope,
    private val onSessionChanged: suspend (authenticated: Boolean) -> Unit,
) : AuthController {

    private val store = AndroidSessionStore(context)
    private val _state = MutableStateFlow(
        AuthUiState(
            status = AuthStatusUi.ANONYMOUS,
            isSupported = sdk != null,
        ),
    )
    override val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _launchWebViewEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val launchWebViewEvents = _launchWebViewEvents.asSharedFlow()

    init {
        if (sdk != null) {
            restoreStoredSession()
            startCookieRotationPersistence()
        }
    }

    private fun startCookieRotationPersistence() {
        val instance = sdk ?: return
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(5 * 60 * 1000L)
                if (_state.value.status != AuthStatusUi.AUTHENTICATED) continue
                val rotated = runCatching { instance.takeRotatedCookie() }.getOrNull() ?: continue
                withContext(Dispatchers.IO) {
                    val saved = store.load() ?: return@withContext
                    store.save(saved.copy(cookie = rotated))
                }
            }
        }
    }

    private fun restoreStoredSession() {
        val instance = sdk ?: return
        scope.launch {
            val saved = withContext(Dispatchers.IO) { store.load() } ?: return@launch
            val now = System.currentTimeMillis()
            if (saved.expiresAtEpochMs <= now) {
                withContext(Dispatchers.IO) { store.clear() }
                _state.update {
                    it.copy(status = AuthStatusUi.EXPIRED, accountLabel = null, avatarUrl = null, errorMessage = null)
                }
                return@launch
            }

            _state.update { it.copy(status = AuthStatusUi.AUTHENTICATING, errorMessage = null) }
            try {
                val info = instance.activateSession(
                    accountId = saved.accountId,
                    cookie = saved.cookie,
                    expiresAtEpochMs = saved.expiresAtEpochMs,
                    sessionIndex = saved.sessionIndex,
                    pageId = saved.pageId,
                )
                if (info.status == SessionState.Authenticated) {
                    _state.update {
                        it.copy(
                            status = AuthStatusUi.AUTHENTICATED,
                            accountLabel = "Cuenta de YouTube Music",
                            avatarUrl = saved.avatarUrl,
                            errorMessage = null,
                        )
                    }
                    onSessionChanged(true)
                } else {
                    handleSessionInvalidated(expired = info.status == SessionState.Expired)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                Log.w(TAG, "No se pudo restaurar la sesión (${error.code})")
                if (isSessionFailureCode(error.code)) {
                    handleSessionInvalidated(expired = error.code == "session_expired")
                } else {
                    _state.update { it.copy(status = AuthStatusUi.ANONYMOUS) }
                }
            } catch (_: Throwable) {
                _state.update { it.copy(status = AuthStatusUi.ANONYMOUS) }
            }
        }
    }

    override fun requestSignIn() {
        if (sdk == null) {
            _state.update {
                it.copy(errorMessage = "El inicio de sesión requiere Android 8.0 o superior.")
            }
            return
        }
        if (_state.value.status == AuthStatusUi.AUTHENTICATING) return
        _state.update { it.copy(status = AuthStatusUi.AUTHENTICATING, avatarUrl = null, errorMessage = null) }
        GoogleLoginBridge.register(::handleWebViewResult)
        _launchWebViewEvents.tryEmit(Unit)
    }

    private fun handleWebViewResult(result: WebViewLoginResult) {
        when (result) {
            WebViewLoginResult.Cancelled -> {
                _state.update { prev ->
                    if (prev.status == AuthStatusUi.AUTHENTICATING) {
                        prev.copy(status = AuthStatusUi.ANONYMOUS)
                    } else {
                        prev
                    }
                }
            }
            is WebViewLoginResult.Captured -> completeSignIn(result.cookieHeader, result.avatarUrl)
        }
    }

    private fun completeSignIn(cookieHeader: String, avatarUrl: String?) {
        val instance = sdk ?: return
        scope.launch {
            _state.update { it.copy(status = AuthStatusUi.AUTHENTICATING, errorMessage = null) }
            val expiresAt = System.currentTimeMillis() + SESSION_LIFETIME_MS
            try {
                val info = instance.activateSession(
                    accountId = DEFAULT_ACCOUNT_ID,
                    cookie = cookieHeader,
                    expiresAtEpochMs = expiresAt,
                    sessionIndex = 0,
                    pageId = null,
                )
                if (info.status != SessionState.Authenticated) {
                    _state.update {
                        it.copy(
                            status = AuthStatusUi.ANONYMOUS,
                            errorMessage = "No se pudo activar la sesión de YouTube Music.",
                        )
                    }
                    return@launch
                }

                // Verificamos contra YouTube Music antes de persistir la sesión.
                instance.savedPlaylists()

                withContext(Dispatchers.IO) {
                    store.save(
                        StoredAuthSession(
                            accountId = DEFAULT_ACCOUNT_ID,
                            cookie = cookieHeader,
                            expiresAtEpochMs = expiresAt,
                            avatarUrl = avatarUrl,
                        ),
                    )
                }

                _state.update {
                    it.copy(
                        status = AuthStatusUi.AUTHENTICATED,
                        accountLabel = "Cuenta de YouTube Music",
                        avatarUrl = avatarUrl,
                        errorMessage = null,
                    )
                }
                onSessionChanged(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                Log.w(TAG, "Falló la activación de sesión (${error.code})")
                runCatching { instance.signOut() }
                withContext(Dispatchers.IO) { store.clear() }
                val message = when (error.code) {
                    "auth_rejected", "invalid_credential" ->
                        "YouTube Music rechazó la sesión. Intenta iniciar sesión nuevamente."
                    "session_expired", "session_revoked" ->
                        "La sesión expiró antes de completarse."
                    else ->
                        "No se pudo conectar tu cuenta de YouTube Music."
                }
                _state.update {
                    it.copy(
                        status = AuthStatusUi.ANONYMOUS,
                        accountLabel = null,
                        avatarUrl = null,
                        errorMessage = message,
                    )
                }
            } catch (_: Throwable) {
                runCatching { instance.signOut() }
                withContext(Dispatchers.IO) { store.clear() }
                _state.update {
                    it.copy(
                        status = AuthStatusUi.ANONYMOUS,
                        accountLabel = null,
                        avatarUrl = null,
                        errorMessage = "Error al verificar la sesión con YouTube Music.",
                    )
                }
            }
        }
    }

    override fun signOut() {
        val instance = sdk
        scope.launch {
            runCatching { instance?.signOut() }
            withContext(Dispatchers.IO) { store.clear() }
            GoogleLoginActivity.clearWebViewCookies()
            _state.update {
                it.copy(
                    status = AuthStatusUi.ANONYMOUS,
                    accountLabel = null,
                    avatarUrl = null,
                    errorMessage = null,
                )
            }
            onSessionChanged(false)
        }
    }

    override fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun notifyAuthError(code: String) {
        if (!isSessionFailureCode(code)) return
        scope.launch {
            handleSessionInvalidated(expired = true)
        }
    }

    private suspend fun handleSessionInvalidated(expired: Boolean) {
        withContext(Dispatchers.IO) { store.clear() }
        runCatching { sdk?.signOut() }
        _state.update {
            it.copy(
                status = if (expired) AuthStatusUi.EXPIRED else AuthStatusUi.ANONYMOUS,
                accountLabel = null,
                avatarUrl = null,
                errorMessage = if (expired) {
                    "Tu sesión de YouTube Music expiró. Inicia sesión nuevamente."
                } else {
                    null
                },
            )
        }
        onSessionChanged(false)
    }

    fun release() {
        GoogleLoginBridge.clear()
    }

    companion object {
        private const val TAG = "PaintCoreAuth"
        private const val DEFAULT_ACCOUNT_ID = "ytm_primary"
        private const val SESSION_LIFETIME_MS = 30L * 24L * 60L * 60L * 1000L

        fun isSessionFailureCode(code: String): Boolean =
            code == "session_expired" ||
                code == "session_revoked" ||
                code == "auth_rejected" ||
                code == "invalid_credential"
    }
}
