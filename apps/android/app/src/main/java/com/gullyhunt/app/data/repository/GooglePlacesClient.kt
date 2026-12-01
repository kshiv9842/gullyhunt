package com.gullyhunt.app.data.repository

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Spot
import com.gullyhunt.spots.GooglePlacesConfig
import com.gullyhunt.spots.GooglePlacesConvert
import com.gullyhunt.spots.GooglePlacesParse
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException

/**
 * Google Places API (New) Nearby → spots. Blocking: call from Dispatchers.IO.
 *
 * The key is meant to be restricted to this Android app in Cloud Console. Plain REST calls
 * from an app must then say which app they come from, so we send the package name and the
 * signing certificate's SHA-1 (X-Android-Package / X-Android-Cert).
 * Billing: one request per group (4 per new hunt area); results are cached by SpotRepository.
 */
class GooglePlacesClient(
    context: Context,
    private val http: OkHttpClient,
    private val apiKey: String = BuildConfig.GOOGLE_MAPS_API_KEY,
) {
    val packageName: String = context.packageName
    val certSha1: String? = signingSha1(context)

    val enabled: Boolean get() = apiKey.isNotBlank()

    /** All groups in parallel; a failing group is skipped. */
    /** After a 429 (quota / rate limit), wait before asking again instead of making it worse. */
    @Volatile private var limitedUntil = 0L

    suspend fun fetchSpots(center: LatLng): List<Spot> {
        if (!enabled || System.currentTimeMillis() < limitedUntil) return emptyList()
        return coroutineScope {
            // Each request has its own time limit: a slow answer must not hold the hunt.
            GooglePlacesConfig.GROUPS.map { group ->
                async { kotlinx.coroutines.withTimeoutOrNull(REQUEST_BUDGET_MS) { fetchGroup(center, group) }.orEmpty() }
            }.awaitAll().flatten()
        }
    }

    private suspend fun fetchGroup(center: LatLng, group: List<String>): List<Spot> = try {
        val body = GooglePlacesConfig.requestBody(center.lat, center.lng, group)
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(GooglePlacesConfig.url)
            .header("X-Goog-Api-Key", apiKey)
            .header("X-Goog-FieldMask", GooglePlacesConfig.fieldMask)
            .header("X-Android-Package", packageName)
            .apply { certSha1?.let { header("X-Android-Cert", it) } }
            .post(body)
            .build()
        http.newCall(request).await().use { res ->
            val text = res.body?.string() ?: throw IOException("Places: empty body")
            if (res.code == 429) limitedUntil = System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS
            if (!res.isSuccessful) throw IOException("Places HTTP ${res.code}")
            GooglePlacesParse.nearby(text).mapNotNull(GooglePlacesConvert::toSpot)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Never log the key or request; the HTTP status is enough to debug restrictions.
        Log.w(TAG, "Places group failed: ${e.message}")
        emptyList()
    }

    companion object {
        private const val TAG = "GooglePlacesClient"

        /** SHA-1 of the APK signing certificate, upper-case hex without colons. */
        @SuppressLint("PackageManagerGetSignatures")
        @Suppress("DEPRECATION")
        fun signingSha1(context: Context): String? = try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            signatures?.firstOrNull()?.toByteArray()?.let { bytes ->
                MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
            }
        } catch (_: Exception) {
            null
        }
    }
}

private const val RATE_LIMIT_BACKOFF_MS = 5 * 60_000L
/** One Places request may take this long before the hunt goes on without it. */
private const val REQUEST_BUDGET_MS = 8_000L
