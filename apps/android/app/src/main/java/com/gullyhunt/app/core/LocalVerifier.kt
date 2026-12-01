package com.gullyhunt.app.core

import android.content.Context
import android.graphics.Bitmap
import com.gullyhunt.play.LocalVerdict
import com.gullyhunt.play.VerifyRules
import com.gullyhunt.play.dHash
import com.gullyhunt.play.isDuplicate
import com.gullyhunt.play.localVerdict
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * First layer of the photo check, on the phone: on-device labels (ML Kit), brightness, colour
 * share of the centre, and a fingerprint (dHash) so the same photo can't be used twice.
 * Nothing leaves the phone here.
 */
class LocalVerifier(context: Context) {
    data class Result(val verdict: LocalVerdict, val duplicate: Boolean, val hash: Long, val labels: List<Pair<String, Float>>)

    private val prefs = context.applicationContext.getSharedPreferences("gullyhunt_photo_hashes", Context.MODE_PRIVATE)

    suspend fun check(bitmap: Bitmap, verifyLabel: String): Result = withContext(Dispatchers.Default) {
        val labels = runCatching {
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.4f).build())
            try {
                labeler.process(InputImage.fromBitmap(bitmap, 0)).await().map { it.text to it.confidence }
            } finally {
                labeler.close()
            }
        }.getOrDefault(emptyList())
        val hash = fingerprint(bitmap)
        Result(localVerdict(verifyLabel, centrePixels(bitmap), labels), isDuplicate(hash, recentHashes()), hash, labels)
    }

    /** Remember an accepted photo's fingerprint for [VerifyRules.duplicateWindowDays]. */
    fun remember(hash: Long, nowMillis: Long = System.currentTimeMillis()) {
        val keep = load().filter { nowMillis - it.second < VerifyRules.duplicateWindowDays * 86_400_000L } + (hash to nowMillis)
        val arr = JSONArray()
        keep.takeLast(200).forEach { arr.put(JSONArray().put(it.first.toString()).put(it.second)) }
        prefs.edit().putString("hashes", arr.toString()).apply()
    }

    private fun recentHashes(nowMillis: Long = System.currentTimeMillis()): List<Long> =
        load().filter { nowMillis - it.second < VerifyRules.duplicateWindowDays * 86_400_000L }.map { it.first }

    private fun load(): List<Pair<Long, Long>> = runCatching {
        val arr = JSONArray(prefs.getString("hashes", "[]"))
        (0 until arr.length()).map { arr.getJSONArray(it).let { e -> e.getString(0).toLong() to e.getLong(1) } }
    }.getOrDefault(emptyList())

    /** Middle 60% of the photo, scaled small (enough for colour and brightness). */
    private fun centrePixels(src: Bitmap): IntArray {
        val w = src.width; val h = src.height
        val crop = Bitmap.createBitmap(src, (w * 0.2).toInt(), (h * 0.2).toInt(), (w * 0.6).toInt().coerceAtLeast(1), (h * 0.6).toInt().coerceAtLeast(1))
        val small = Bitmap.createScaledBitmap(crop, 64, 64, true)
        return IntArray(64 * 64).also { small.getPixels(it, 0, 64, 0, 0, 64, 64) }
    }

    private fun fingerprint(src: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(src, 9, 8, true)
        val px = IntArray(72).also { small.getPixels(it, 0, 9, 0, 0, 9, 8) }
        return dHash(IntArray(72) { i ->
            val p = px[i]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        })
    }
}
