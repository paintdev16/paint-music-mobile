package com.example.paintmusic.bridge

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

internal data class ResolvedStream(val url: String, val userAgent: String, val durationSec: Int)

/** Main-thread coordinator for short-lived stream URLs. Only one speculative lookup runs at a time. */
internal class AndroidStreamResolver(
    private val scope: CoroutineScope,
    private val fetch: suspend (String) -> ResolvedStream?,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private data class CachedStream(val source: ResolvedStream, val expiresAt: Long)
    private data class Prefetch(val videoId: String, val result: Deferred<ResolvedStream?>)

    private val cache = LinkedHashMap<String, CachedStream>(16, 0.75f, true)
    private var pending: Prefetch? = null

    fun prefetch(videoId: String) {
        if (pending?.result?.isCompleted == false || cached(videoId) != null) return
        pending = Prefetch(videoId, scope.async { fetchAndCache(videoId) })
    }

    suspend fun resolve(videoId: String): ResolvedStream? {
        cached(videoId)?.let { return it }
        val sameTrack = pending?.takeIf { it.videoId == videoId && !it.result.isCompleted }
        return sameTrack?.result?.await() ?: fetchAndCache(videoId)
    }

    fun cached(videoId: String): ResolvedStream? {
        val entry = cache[videoId] ?: return null
        if (nowMillis() < entry.expiresAt) return entry.source
        cache.remove(videoId)
        return null
    }

    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    private suspend fun fetchAndCache(videoId: String): ResolvedStream? {
        val source = fetch(videoId) ?: return null
        cache[videoId] = CachedStream(source, nowMillis() + CACHE_TTL_MS)
        if (cache.size > CACHE_SIZE) cache.remove(cache.keys.first())
        return source
    }

    private companion object {
        const val CACHE_TTL_MS = 120_000L
        const val CACHE_SIZE = 12
    }
}
