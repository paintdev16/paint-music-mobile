package com.example.paintmusic.auth

import android.webkit.WebView
import java.net.URI
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

private val photoHosts = setOf("yt3.ggpht.com", "yt3.googleusercontent.com", "lh3.googleusercontent.com")

internal fun profilePhotoUrl(value: String?): String? {
    if (value.isNullOrBlank() || value.length > 2048) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    return value.takeIf {
        uri.scheme == "https" && uri.host in photoHosts && uri.userInfo == null &&
            uri.port == -1 && uri.query == null && uri.fragment == null && uri.path.length > 1
    }
}

// Solo la imagen pública que ya aparece en la barra de YouTube. Puede no estar disponible.
private const val PROFILE_PHOTO = """
    (() => {
        if (location.origin !== 'https://music.youtube.com' &&
            location.origin !== 'https://www.youtube.com') return null;
        const img = document.querySelector(
            'ytmusic-nav-bar ytmusic-settings-button img, ytmusic-nav-bar #avatar-btn img, ' +
            'ytmusic-nav-bar #avatar img, ytd-masthead #avatar-btn img'
        );
        return img?.currentSrc || img?.src || null;
    })()
"""

internal suspend fun WebView.displayedProfilePhoto(): String? {
    val page = url ?: return null
    if (!page.startsWith("https://music.youtube.com/") && !page.startsWith("https://www.youtube.com/")) {
        return null
    }
    return withTimeoutOrNull(350L) {
        suspendCancellableCoroutine { continuation ->
            try {
                evaluateJavascript(PROFILE_PHOTO) { result ->
                    if (continuation.isActive) {
                        val src = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
                        continuation.resume(profilePhotoUrl(src))
                    }
                }
            } catch (_: RuntimeException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }
}
