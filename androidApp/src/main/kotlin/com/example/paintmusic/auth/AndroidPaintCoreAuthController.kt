package com.example.paintmusic.auth

import android.content.Context
import android.util.Log
import com.example.paintmusic.core.bridge.AuthController
import com.example.paintmusic.core.model.AccountChannelUi
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.paintcore.PaintCoreException
import com.paintcore.PaintCoreSdk
import com.paintcore.SessionState
import java.util.UUID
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val cookiePersistMutex = Mutex()
    @Volatile private var sessionGeneration: Long = 0L
    @Volatile private var verifyingExpiration: Boolean = false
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
        scope.launch {
            var elapsedMs = 0L
            while (true) {
                kotlinx.coroutines.delay(COOKIE_ROTATION_POLL_MS)
                elapsedMs += COOKIE_ROTATION_POLL_MS
                if (elapsedMs >= ROTATE_COOKIES_INTERVAL_MS &&
                    _state.value.status == AuthStatusUi.AUTHENTICATED
                ) {
                    elapsedMs = 0L
                    rotateCookiesProactively()
                }
                persistRotatedCookieNow()
            }
        }
    }

    private suspend fun rotateCookiesProactively() {
        val instance = sdk ?: return
        if (_state.value.status != AuthStatusUi.AUTHENTICATED) return
        val generation = sessionGeneration
        try {
            instance.rotateCookies(force = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: PaintCoreException) {
            if (generation == sessionGeneration && isSessionFailureCode(error.code)) {
                Log.w(TAG, "RotateCookies detectó sesión inválida (${error.code})")
                handleSessionInvalidated(expired = true)
            }
        } catch (_: Throwable) {
            // Fallo de red transitorio: mantener la sesión actual.
        }
    }

    /** Persiste inmediatamente cualquier cookie rotada por YouTube Music. */
    fun persistRotatedCookie() {
        if (_state.value.status != AuthStatusUi.AUTHENTICATED) return
        scope.launch { persistRotatedCookieNow() }
    }

    private suspend fun persistRotatedCookieNow() {
        val instance = sdk ?: return
        if (_state.value.status != AuthStatusUi.AUTHENTICATED) return
        cookiePersistMutex.withLock {
            val rotated = runCatching { instance.takeRotatedCookie() }.getOrNull() ?: return
            withContext(Dispatchers.IO) {
                val saved = store.load() ?: return@withContext
                store.save(saved.copy(cookie = rotated))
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
                    if (!saved.visitorData.isNullOrBlank()) {
                        runCatching { instance.setSessionVisitorData(saved.visitorData) }
                    }
                    sessionGeneration++
                    val generation = sessionGeneration
                    _state.update {
                        it.copy(
                            status = AuthStatusUi.AUTHENTICATED,
                            accountLabel = saved.accountName ?: "Cuenta de YouTube Music",
                            avatarUrl = saved.avatarUrl,
                            errorMessage = null,
                            userId = saved.userId,
                            currentPageId = saved.pageId,
                            accountHandle = saved.accountHandle,
                            accountEmail = saved.accountEmail,
                        )
                    }
                    onSessionChanged(true)
                    refreshChannelsInBackground(generation)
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
            is WebViewLoginResult.Captured -> completeSignIn(result)
        }
    }

    private fun completeSignIn(captured: WebViewLoginResult.Captured) {
        val cookieHeader = captured.cookieHeader
        val avatarUrl = captured.avatarUrl
        val instance = sdk ?: return
        scope.launch {
            _state.update { it.copy(status = AuthStatusUi.AUTHENTICATING, errorMessage = null) }
            val expiresAt = System.currentTimeMillis() + SESSION_LIFETIME_MS
            try {
                val info = instance.activateSession(
                    accountId = DEFAULT_ACCOUNT_ID,
                    cookie = cookieHeader,
                    expiresAtEpochMs = expiresAt,
                    sessionIndex = captured.sessionIndex,
                    pageId = captured.pageId,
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

                if (!captured.visitorData.isNullOrBlank()) {
                    runCatching { instance.setSessionVisitorData(captured.visitorData) }
                }

                // Verificamos contra YouTube Music antes de persistir la sesión.
                instance.savedPlaylists()
                val latestCookie = runCatching { instance.takeRotatedCookie() }.getOrNull() ?: cookieHeader
                val cacheId = info.cacheId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

                withContext(Dispatchers.IO) {
                    store.save(
                        StoredAuthSession(
                            accountId = DEFAULT_ACCOUNT_ID,
                            cookie = latestCookie,
                            expiresAtEpochMs = expiresAt,
                            sessionIndex = captured.sessionIndex,
                            pageId = captured.pageId,
                            avatarUrl = avatarUrl,
                            visitorData = captured.visitorData,
                            cacheId = cacheId,
                        ),
                    )
                }

                sessionGeneration++
                val generation = sessionGeneration
                _state.update {
                    it.copy(
                        status = AuthStatusUi.AUTHENTICATED,
                        accountLabel = "Cuenta de YouTube Music",
                        avatarUrl = avatarUrl,
                        errorMessage = null,
                        currentPageId = captured.pageId,
                        userId = null,
                        accountHandle = null,
                        accountEmail = null,
                        channels = emptyList(),
                    )
                }
                onSessionChanged(true)
                refreshChannelsInBackground(generation)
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
        sessionGeneration++
        verifyingExpiration = false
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
                    userId = null,
                    currentPageId = null,
                    accountHandle = null,
                    accountEmail = null,
                    channels = emptyList(),
                )
            }
            onSessionChanged(false)
        }
    }

    override fun selectChannel(pageId: String?) {
        val instance = sdk ?: return
        if (_state.value.status != AuthStatusUi.AUTHENTICATED) return
        val normalized = pageId?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == _state.value.currentPageId) return
        scope.launch {
            try {
                val info = instance.switchChannel(normalized)
                if (info.status != SessionState.Authenticated) return@launch
                val selectedChannel = _state.value.channels.firstOrNull { it.pageId == normalized }
                val activeName = selectedChannel?.name
                val activeHandle = selectedChannel?.handle
                val activePhoto = profilePhotoUrl(selectedChannel?.photoUrl)
                withContext(Dispatchers.IO) {
                    val saved = store.load() ?: return@withContext
                    store.save(
                        saved.copy(
                            pageId = normalized,
                            userId = info.userId ?: saved.userId,
                            accountName = activeName ?: saved.accountName,
                            accountHandle = activeHandle,
                            avatarUrl = activePhoto ?: saved.avatarUrl,
                        ),
                    )
                }
                sessionGeneration++
                val generation = sessionGeneration
                _state.update {
                    it.copy(
                        currentPageId = normalized,
                        accountLabel = activeName ?: it.accountLabel,
                        accountHandle = activeHandle,
                        avatarUrl = activePhoto ?: it.avatarUrl,
                        userId = info.userId ?: it.userId,
                    )
                }
                onSessionChanged(true)
                refreshChannelsInBackground(generation)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                if (isSessionFailureCode(error.code)) {
                    handleSessionInvalidated(expired = true)
                }
            } catch (_: Throwable) {
                // Error transitorio: conservar el canal actual.
            }
        }
    }

    private fun refreshChannelsInBackground(generation: Long) {
        val instance = sdk ?: return
        scope.launch {
            var resolvedName: String? = null
            var resolvedHandle: String? = null
            var resolvedPhoto: String? = null
            var resolvedEmail: String? = null
            var resolvedUserId: String? = null
            var resolvedPageId: String? = _state.value.currentPageId
            var resolvedChannels: List<AccountChannelUi>? = null

            // 1. Account profile from account/account_menu (matching grapedjuice/aeri).
            try {
                val profile = instance.accountProfile()
                if (generation != sessionGeneration || _state.value.status != AuthStatusUi.AUTHENTICATED) {
                    return@launch
                }
                resolvedName = profile.name?.takeIf { it.isNotBlank() }
                resolvedHandle = profile.handle?.takeIf { it.isNotBlank() }
                resolvedPhoto = profilePhotoUrl(profile.photoUrl)
                resolvedEmail = profile.email?.takeIf { it.isNotBlank() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                if (generation == sessionGeneration && isSessionFailureCode(error.code)) {
                    handleSessionInvalidated(expired = true)
                    return@launch
                }
            } catch (_: Throwable) {
                // El menú de cuenta es complementario; continuar con canales.
            }

            // 2. Channels and datasync userId from account/accounts_list.
            try {
                val result = instance.accountChannels()
                if (generation != sessionGeneration || _state.value.status != AuthStatusUi.AUTHENTICATED) {
                    return@launch
                }
                val channels = result.channels.map {
                    AccountChannelUi(
                        name = it.name,
                        handle = it.handle,
                        hasChannel = it.hasChannel,
                        pageId = it.pageId,
                        photoUrl = profilePhotoUrl(it.photoUrl),
                    )
                }
                val activePageId = result.currentPageId
                val activeChannel = channels.firstOrNull { it.pageId == activePageId }
                resolvedUserId = result.userId?.takeIf { it.isNotBlank() }
                resolvedPageId = activePageId
                resolvedChannels = channels
                if (resolvedName == null) resolvedName = activeChannel?.name
                if (resolvedHandle == null) resolvedHandle = activeChannel?.handle
                if (resolvedPhoto == null) resolvedPhoto = activeChannel?.photoUrl
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PaintCoreException) {
                if (generation == sessionGeneration && isSessionFailureCode(error.code)) {
                    handleSessionInvalidated(expired = true)
                    return@launch
                }
            } catch (_: Throwable) {
                // La lista de canales es opcional; no interrumpe la sesión.
            }

            if (generation != sessionGeneration || _state.value.status != AuthStatusUi.AUTHENTICATED) {
                return@launch
            }
            if (resolvedName != null || resolvedHandle != null || resolvedPhoto != null ||
                resolvedEmail != null || resolvedUserId != null
            ) {
                withContext(Dispatchers.IO) {
                    val saved = store.load() ?: return@withContext
                    val updated = saved.copy(
                        userId = resolvedUserId ?: saved.userId,
                        accountName = resolvedName ?: saved.accountName,
                        accountHandle = resolvedHandle ?: saved.accountHandle,
                        accountEmail = resolvedEmail ?: saved.accountEmail,
                        avatarUrl = resolvedPhoto ?: saved.avatarUrl,
                    )
                    if (updated != saved) {
                        store.save(updated)
                    }
                }
            }
            _state.update {
                it.copy(
                    userId = resolvedUserId ?: it.userId,
                    currentPageId = resolvedPageId,
                    channels = resolvedChannels ?: it.channels,
                    accountLabel = resolvedName ?: it.accountLabel,
                    accountHandle = resolvedHandle ?: it.accountHandle,
                    accountEmail = resolvedEmail ?: it.accountEmail,
                    avatarUrl = resolvedPhoto ?: it.avatarUrl,
                )
            }
        }
    }

    override fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun notifyAuthError(code: String) {
        if (!isSessionFailureCode(code)) return
        if (_state.value.status != AuthStatusUi.AUTHENTICATED) return
        val instance = sdk ?: return
        val generation = sessionGeneration

        if (code == "session_expired" || code == "session_revoked") {
            scope.launch {
                if (generation != sessionGeneration) return@launch
                handleSessionInvalidated(expired = true)
            }
            return
        }

        if (verifyingExpiration) return
        verifyingExpiration = true
        scope.launch {
            try {
                // Antes de cerrar la sesión por un rechazo puntual, verificamos si sigue activa.
                val probe = try {
                    instance.savedPlaylists()
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: PaintCoreException) {
                    error
                } catch (_: Throwable) {
                    // Error de red/transitorio: no borrar la sesión guardada.
                    return@launch
                }

                if (generation != sessionGeneration) return@launch
                if (probe == null) {
                    // La sesión sigue viva; persistimos cualquier cookie rotada.
                    persistRotatedCookieNow()
                    return@launch
                }
                if (isSessionFailureCode(probe.code)) {
                    Log.w(TAG, "Sesión confirmada como inválida (${probe.code})")
                    handleSessionInvalidated(expired = true)
                }
            } finally {
                if (generation == sessionGeneration) {
                    verifyingExpiration = false
                }
            }
        }
    }

    private suspend fun handleSessionInvalidated(expired: Boolean) {
        sessionGeneration++
        verifyingExpiration = false
        withContext(Dispatchers.IO) { store.clear() }
        runCatching { sdk?.signOut() }
        _state.update {
            it.copy(
                status = if (expired) AuthStatusUi.EXPIRED else AuthStatusUi.ANONYMOUS,
                accountLabel = null,
                avatarUrl = null,
                userId = null,
                currentPageId = null,
                accountHandle = null,
                accountEmail = null,
                channels = emptyList(),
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
        private const val COOKIE_ROTATION_POLL_MS = 30_000L
        private const val ROTATE_COOKIES_INTERVAL_MS = 10L * 60L * 1000L

        fun isSessionFailureCode(code: String): Boolean =
            code == "session_expired" ||
                code == "session_revoked" ||
                code == "auth_rejected" ||
                code == "invalid_credential"
    }
}
