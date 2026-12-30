package com.example.paintmusic.core.ui

import java.net.URI
import java.net.URISyntaxException

private val CoverSizes = intArrayOf(128, 192, 256, 384, 512, 768, 1024, 1536)
private val ResizableCover = Regex("""w([0-9]+)-h([0-9]+)(-.+)?""")
private val VideoThumbnail = Regex("""/vi(?:_webp)?/([A-Za-z0-9_-]{11})/(default|mqdefault|hqdefault|sddefault|maxresdefault)\.(?:jpg|webp)""")

internal fun largerArtworkUrl(url: String, targetPixels: Int): String? {
    if (targetPixels <= 0) return null
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return null
    }
    if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port != -1) return null

    val path = uri.rawPath ?: return null
    val required = targetPixels.coerceAtMost(CoverSizes.last())
    val largerPath = when (uri.host) {
        "lh3.googleusercontent.com", "yt3.googleusercontent.com" -> {
            val optionsStart = path.lastIndexOf('=') + 1
            if (optionsStart == 0) return null
            val options = ResizableCover.matchEntire(path.substring(optionsStart)) ?: return null
            val width = options.groupValues[1].toIntOrNull() ?: return null
            val height = options.groupValues[2].toIntOrNull() ?: return null
            if (minOf(width, height) >= required) return null

            val size = CoverSizes.first { it >= required }
            "${path.substring(0, optionsStart)}w$size-h$size${options.groupValues[3]}"
        }
        "i.ytimg.com" -> {
            val match = VideoThumbnail.matchEntire(path) ?: return null
            val (id, quality) = match.destructured
            val available = when (quality) {
                "default" -> 90
                "mqdefault" -> 180
                "hqdefault" -> 360
                "sddefault" -> 480
                else -> return null
            }
            if (available >= required) return null
            val variant = when {
                required <= 360 -> "hqdefault"
                else -> "maxresdefault"
            }
            "/vi/$id/$variant.jpg"
        }
        else -> return null
    }

    return buildString {
        append("https://").append(uri.host).append(largerPath)
        uri.rawQuery?.let { append('?').append(it) }
        uri.rawFragment?.let { append('#').append(it) }
    }
}
