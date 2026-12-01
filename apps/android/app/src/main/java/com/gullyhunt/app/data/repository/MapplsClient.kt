package com.gullyhunt.app.data.repository

import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Spot
import com.gullyhunt.spots.MapplsConfig
import com.gullyhunt.spots.MapplsConvert
import com.gullyhunt.spots.MapplsParse
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Mappls Nearby (OAuth) → spots. Blocking: call from Dispatchers.IO.
 *
 * Credentials: MAPPLS_CLIENT_ID / MAPPLS_CLIENT_SECRET in apps/android/.env (gitignored),
 * exposed as BuildConfig fields by the secrets plugin.
 *
 * SECURITY: a client secret inside an APK can be extracted by anyone, so this runs in
 * **debug builds only**. Release builds need a server proxy (Cloud Function) that holds the
 * secret; see docs/ROADMAP.md. Never log URLs or tokens.
 */
class MapplsClient(
    private val http: OkHttpClient,
    private val clientId: String = BuildConfig.MAPPLS_CLIENT_ID,
    // A client secret must never ship in an APK: Mappls stays off until a server proxy holds it
    // (same pattern as apps/backend/src/llm-gateway). Pass a secret only from server-side code.
    private val clientSecret: String = "",
) {
    val enabled: Boolean get() = BuildConfig.DEBUG && clientId.isNotBlank() && clientSecret.isNotBlank()

    @Volatile private var token: String? = null
    @Volatile private var tokenExpiresAt = 0L

    /** All keyword groups around `center`. A failing group is skipped, not fatal. */
    fun fetchSpots(center: LatLng): List<Spot> {
        if (!enabled) return emptyList()
        val out = ArrayList<Spot>()
        for ((type, keywords) in MapplsConfig.QUERIES) {
            try {
                var page = 1
                var totalPages = 1
                while (page <= totalPages && page <= MapplsConfig.maxPages) {
                    val result = MapplsParse.nearby(nearby(center, keywords, page))
                    result.places.mapNotNullTo(out) { MapplsConvert.toSpot(it, type) }
                    totalPages = result.totalPages
                    page++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Mappls group ${type.wire} failed: ${e.javaClass.simpleName}")
            }
        }
        return out
    }

    private fun nearby(center: LatLng, keywords: String, page: Int): String {
        val url = MapplsConfig.nearbyUrl.toHttpUrl().newBuilder()
            .addQueryParameter("keywords", keywords)
            .addQueryParameter("refLocation", String.format(Locale.ROOT, "%.6f,%.6f", center.lat, center.lng))
            .addQueryParameter("radius", MapplsConfig.radiusMeters.toString())
            .addQueryParameter("page", page.toString())
            .build()
        val request = Request.Builder().url(url).header("Authorization", "bearer ${accessToken()}").build()
        http.newCall(request).execute().use { res ->
            if (res.code == 401) token = null // expired early: fetch a new one next time
            if (res.code == 204) return """{"suggestedLocations":[]}"""
            if (!res.isSuccessful) throw IOException("Mappls nearby HTTP ${res.code}")
            return res.body?.string() ?: throw IOException("Mappls: empty body")
        }
    }

    @Synchronized
    private fun accessToken(): String {
        val now = System.currentTimeMillis()
        token?.let { if (now < tokenExpiresAt) return it }
        val body = FormBody.Builder()
            .add("grant_type", "client_credentials")
            .add("client_id", clientId)
            .add("client_secret", clientSecret)
            .build()
        val request = Request.Builder().url(MapplsConfig.tokenUrl).post(body).build()
        val (t, expiresIn) = http.newCall(request).execute().use { res ->
            MapplsParse.token(res.body?.string() ?: throw IOException("Mappls token: empty body"))
        }
        token = t
        tokenExpiresAt = now + (expiresIn - 60).coerceAtLeast(60) * 1000
        return t
    }

    private companion object {
        const val TAG = "MapplsClient"
    }
}
