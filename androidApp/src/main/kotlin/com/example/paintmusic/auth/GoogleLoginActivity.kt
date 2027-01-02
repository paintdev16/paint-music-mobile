package com.example.paintmusic.auth

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.example.paintmusic.core.theme.PaintMusicTheme
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

internal data class WebViewSessionMetadata(
    val sessionIndex: Int = 0,
    val pageId: String? = null,
    val visitorData: String? = null,
)

internal sealed interface WebViewLoginResult {
    data class Captured(
        val cookieHeader: String,
        val avatarUrl: String? = null,
        val sessionIndex: Int = 0,
        val pageId: String? = null,
        val visitorData: String? = null,
    ) : WebViewLoginResult {
        override fun toString(): String =
            "Captured(<redacted>, sessionIndex=$sessionIndex, hasPageId=${!pageId.isNullOrBlank()}, hasVisitorData=${!visitorData.isNullOrBlank()})"
    }
    data object Cancelled : WebViewLoginResult
}

/**
 * Puente en memoria para entregar la cookie capturada sin pasarla por `Intent` extras
 * (evita exponer credenciales en IPC / dumps del sistema).
 */
internal object GoogleLoginBridge {
    private val pendingCallback = AtomicReference<((WebViewLoginResult) -> Unit)?>(null)

    fun register(onResult: (WebViewLoginResult) -> Unit) {
        pendingCallback.set(onResult)
    }

    fun deliver(result: WebViewLoginResult) {
        pendingCallback.getAndSet(null)?.invoke(result)
    }

    fun clear() {
        pendingCallback.set(null)
    }
}

/**
 * Actividad temporal con WebView del sistema para iniciar sesión en YouTube Music
 * (mismo flujo que `paint-music-ui` / `ytm-rs`). Se cierra y limpia cookies del WebView
 * en cuanto se capturan las cookies esenciales de sesión (`SAPISID` / `__Secure-3PAPISID`).
 */
class GoogleLoginActivity : ComponentActivity() {
    private var webViewRef: WebView? = null
    private var completed = false
    private var loadProgress by mutableIntStateOf(0)
    private var statusText by mutableStateOf("Inicia sesión con tu cuenta de Google")

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Empezamos siempre con cookies limpias en el WebView temporal.
        clearWebViewCookies()

        setContent {
            PaintMusicTheme {
                Scaffold(
                    topBar = {
                        Column {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = "Iniciar sesión en YouTube Music",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                },
                                navigationIcon = {
                                    TextButton(onClick = { cancelAndFinish() }) {
                                        Text("Cancelar")
                                    }
                                },
                            )
                            if (loadProgress in 1..99) {
                                LinearProgressIndicator(
                                    progress = { loadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx -> createLoginWebView(ctx) },
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createLoginWebView(context: Context): WebView {
        val webView = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.setSupportMultipleWindows(false)
            // Google rechaza WebViews con "; wv" en el User-Agent (403 disallowed_useragent).
            val cleanedUa = settings.userAgentString
                .replace("; wv", "")
                .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")
            settings.userAgentString = cleanedUa

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    loadProgress = newProgress
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return false
                    return uri.scheme != "http" && uri.scheme != "https"
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val uri = url?.let(Uri::parse) ?: return
                    checkCookiesIfMusicHost(uri)
                }
            }

            loadUrl(GOOGLE_LOGIN_URL)
        }
        webViewRef = webView
        return webView
    }

    private fun checkCookiesIfMusicHost(uri: Uri) {
        if (completed) return
        val host = uri.host?.lowercase() ?: return
        // Esperar a que termine de cargar music.youtube.com para capturar cookies rotatorias completas.
        if (host != "music.youtube.com") return

        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val rawMusic = cookieManager.getCookie(MUSIC_URL).orEmpty()
        val rawYoutube = cookieManager.getCookie(YOUTUBE_URL).orEmpty()
        val merged = mergeCookies(rawYoutube, rawMusic)
        val essential = extractEssentialCookies(merged) ?: return

        completed = true
        statusText = "Sesión verificada…"
        lifecycleScope.launch {
            var avatarUrl: String? = null
            var metadata = WebViewSessionMetadata()
            try {
                avatarUrl = webViewRef?.displayedProfilePhoto()
                metadata = webViewRef?.readSessionMetadata() ?: WebViewSessionMetadata()
            } finally {
                cleanupWebView()
                GoogleLoginBridge.deliver(
                    WebViewLoginResult.Captured(
                        cookieHeader = essential,
                        avatarUrl = avatarUrl,
                        sessionIndex = metadata.sessionIndex,
                        pageId = metadata.pageId,
                        visitorData = metadata.visitorData,
                    ),
                )
                finish()
            }
        }
    }

    private fun cancelAndFinish() {
        if (!completed) {
            completed = true
            cleanupWebView()
            GoogleLoginBridge.deliver(WebViewLoginResult.Cancelled)
        }
        finish()
    }

    override fun onDestroy() {
        cleanupWebView()
        if (!completed) {
            completed = true
            GoogleLoginBridge.deliver(WebViewLoginResult.Cancelled)
        }
        super.onDestroy()
    }

    private fun cleanupWebView() {
        webViewRef?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.clearHistory()
                wv.clearCache(true)
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        webViewRef = null
        clearWebViewCookies()
    }

    companion object {
        private const val GOOGLE_LOGIN_URL =
            "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"
        private const val MUSIC_URL = "https://music.youtube.com/"
        private const val YOUTUBE_URL = "https://www.youtube.com/"

        private val AUTH_SCHEME_KEYS = setOf("SAPISID", "__Secure-1PAPISID", "__Secure-3PAPISID")
        private val SESSION_PROOF_KEYS = setOf("SID", "__Secure-1PSID", "__Secure-3PSID", "LOGIN_INFO")
        private val PAGE_ID_REGEX = Regex("^[A-Za-z0-9_-]+$")
        private const val SESSION_METADATA_JS =
            "(function(){try{var c=window.ytcfg&&ytcfg.get?ytcfg:null;var si=c?c.get('SESSION_INDEX'):0;var p=c?c.get('DELEGATED_SESSION_ID'):null;var v=c?c.get('VISITOR_DATA'):null;return JSON.stringify({sessionIndex:si,pageId:p,visitorData:v});}catch(e){return '{}';}})()"

        fun createIntent(context: Context): Intent = Intent(context, GoogleLoginActivity::class.java)

        fun clearWebViewCookies() {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
        }

        private fun isSafeCookieToken(value: String): Boolean =
            value.isNotEmpty() && value.all { ch -> ch.code in 0x21..0x7E && ch != ';' }

        internal fun mergeCookies(first: String, second: String): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            fun parse(raw: String) {
                raw.split(';').forEach { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) {
                        val name = part.substring(0, idx).trim()
                        val value = part.substring(idx + 1).trim()
                        if (isSafeCookieToken(name) && isSafeCookieToken(value)) {
                            map[name] = value
                        }
                    }
                }
            }
            parse(first)
            parse(second)
            return map
        }

        /**
         * Preserves all valid youtube.com / music.youtube.com cookies matching `grapedjuice/aeri`
         * instead of stripping down to a static whitelist, while still enforcing auth proof.
         */
        internal fun extractEssentialCookies(cookies: Map<String, String>): String? {
            val hasScheme = AUTH_SCHEME_KEYS.any { it in cookies }
            val hasProof = SESSION_PROOF_KEYS.any { it in cookies }
            if (!hasScheme || !hasProof) return null
            val valid = cookies.entries.filter { (k, v) -> isSafeCookieToken(k) && isSafeCookieToken(v) }
            if (valid.isEmpty()) return null
            return valid.joinToString("; ") { "${it.key}=${it.value}" }
        }

        internal fun parseSessionMetadata(rawJson: String?): WebViewSessionMetadata {
            if (rawJson.isNullOrBlank()) return WebViewSessionMetadata()
            return runCatching {
                val json = JSONObject(rawJson)
                val rawIdx: Any? = json.opt("sessionIndex")
                val sessionIndex = when (rawIdx) {
                    null -> 0
                    is Number -> rawIdx.toInt()
                    is String -> rawIdx.toIntOrNull() ?: 0
                    else -> 0
                }.coerceAtLeast(0)
                val pageId = json.optString("pageId", "")
                    .trim()
                    .takeIf { it.isNotEmpty() && PAGE_ID_REGEX.matches(it) }
                val visitorData = json.optString("visitorData", "")
                    .trim()
                    .takeIf { v ->
                        v.isNotEmpty() &&
                            v.length <= 4096 &&
                            v.all { ch -> ch.code in 0x21..0x7E }
                    }
                WebViewSessionMetadata(
                    sessionIndex = sessionIndex,
                    pageId = pageId,
                    visitorData = visitorData,
                )
            }.getOrDefault(WebViewSessionMetadata())
        }

        private suspend fun WebView.readSessionMetadata(): WebViewSessionMetadata {
            val page = url ?: return WebViewSessionMetadata()
            if (!page.startsWith("https://music.youtube.com/") &&
                !page.startsWith("https://www.youtube.com/")
            ) {
                return WebViewSessionMetadata()
            }
            return withTimeoutOrNull(450L) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        evaluateJavascript(SESSION_METADATA_JS) { result ->
                            if (continuation.isActive) {
                                val decoded = runCatching {
                                    JSONTokener(result).nextValue() as? String
                                }.getOrNull()
                                continuation.resume(parseSessionMetadata(decoded))
                            }
                        }
                    } catch (_: RuntimeException) {
                        if (continuation.isActive) continuation.resume(WebViewSessionMetadata())
                    }
                }
            } ?: WebViewSessionMetadata()
        }
    }
}
