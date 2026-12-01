package com.gullyhunt.app.core

import okhttp3.Interceptor
import okhttp3.Response

/**
 * At most [max] calls in any [windowMs] (owner, 30 Nov 2026: 10 a second for every API). Pure
 * and clock-injected for tests: [reserve] returns how long the caller must wait first, and
 * books that slot.
 */
class RateWindow(private val max: Int, private val windowMs: Long) {
    private val starts = ArrayDeque<Long>()

    @Synchronized
    fun reserve(nowMs: Long): Long {
        while (starts.isNotEmpty() && nowMs - starts.first() >= windowMs) starts.removeFirst()
        val at = if (starts.size < max) nowMs else starts[starts.size - max] + windowMs
        starts.addLast(at)
        // Keep only what can still matter (the last `max` slots).
        while (starts.size > max) starts.removeFirst()
        return (at - nowMs).coerceAtLeast(0L)
    }
}

/**
 * One limit for every HTTP API the app calls (our AI server, Overpass, Google Places, Mappls,
 * Wikipedia): extra calls wait their turn instead of being dropped. Shared by every OkHttp
 * client in the app. Firestore has its own SDK and server-side limits.
 */
object ApiRateLimit : Interceptor {
    const val MAX_PER_SECOND = 10
    private val window = RateWindow(MAX_PER_SECOND, 1_000L)

    override fun intercept(chain: Interceptor.Chain): Response {
        val wait = window.reserve(System.currentTimeMillis())
        if (wait > 0) Thread.sleep(wait)
        return chain.proceed(chain.request())
    }
}
