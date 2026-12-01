package com.gullyhunt.app.data.repository

import android.graphics.Bitmap
import android.util.Base64
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.core.GatewayAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Server check-in at a real place (owner, 2 Dec 2026): the server checks the team, time, the
 * 19:00–06:00 rule, 100 m distance and the photo, then marks the stop done itself (apps/backend
 * llm-gateway checkin.ts). The phone's own checks (bad frame, re-used photo, fake GPS) still run
 * first. A failure to reach the server is an exception (the check-in then waits in the queue).
 */
class ServerCheckin(
    private val http: OkHttpClient = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(50, TimeUnit.SECONDS).build(),
    private val gatewayUrl: String = BuildConfig.AI_GATEWAY_URL,
) {
    data class Result(
        val verified: Boolean,
        val points: Long,
        val confidence: Int,
        val feedbackEn: String,
        val feedbackHi: String,
        /** Why it was refused (server reason code), or "" when verified. */
        val why: String,
    )

    val enabled: Boolean get() = gatewayUrl.isNotBlank()

    suspend fun check(
        huntId: String, spotIndex: Int, lat: Double, lng: Double, accuracy: Double, mock: Boolean,
        takenAt: Long, photo: Bitmap,
    ): Result = withContext(Dispatchers.IO) {
        val headers = GatewayAuth.headers() ?: throw IOException("not signed in")
        val jpeg = ByteArrayOutputStream().use { out ->
            val scaled = scale(photo)
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            if (scaled !== photo) scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        val body = JSONObject()
            .put("huntId", huntId).put("spotIndex", spotIndex).put("lat", lat).put("lng", lng)
            .put("accuracy", accuracy).put("mock", mock).put("takenAt", takenAt).put("jpeg", jpeg)
            .toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(gatewayUrl.trimEnd('/') + "/checkin").post(body)
            .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        http.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("check-in HTTP ${res.code}")
            val o = JSONObject(res.body?.string().orEmpty())
            Result(
                verified = o.optBoolean("verified", false),
                points = o.optLong("points", 0L),
                confidence = o.optInt("confidence", 0),
                feedbackEn = o.optString("feedbackEn").take(200),
                feedbackHi = o.optString("feedbackHi").take(200),
                why = o.optString("why"),
            )
        }
    }

    private fun scale(b: Bitmap): Bitmap {
        val max = maxOf(b.width, b.height)
        if (max <= 1024) return b
        val k = 1024f / max
        return Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true)
    }
}
