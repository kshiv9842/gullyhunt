package com.gullyhunt.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Check-ins taken without internet. The geofence (100 m, good GPS) was already checked when
 * the photo was taken; the AI check runs once the phone is online again. The photo stays in
 * app-private storage only until then, and is deleted right after the check (or after
 * [MAX_AGE_MS], whichever comes first). Nothing here leaves the phone except to the AI check.
 */
class PendingCheckinStore(context: Context) {
    data class Pending(
        val huntId: String,
        val spotIndex: Int,
        val takenAtMillis: Long,
        val photo: File,
        /** Where the phone was when the photo was taken (server check-ins need it; null = old entry). */
        val lat: Double? = null,
        val lng: Double? = null,
        val accuracy: Double? = null,
        val mock: Boolean = false,
    ) {
        val key: String get() = keyOf(huntId, spotIndex)
    }

    private val dir = File(context.filesDir, "pending_checkins").apply { mkdirs() }
    private val _pending = MutableStateFlow(load())
    val pending: StateFlow<List<Pending>> = _pending.asStateFlow()

    suspend fun add(
        huntId: String, spotIndex: Int, bitmap: Bitmap, nowMillis: Long = System.currentTimeMillis(),
        lat: Double? = null, lng: Double? = null, accuracy: Double? = null, mock: Boolean = false,
    ) =
        withContext(Dispatchers.IO) {
            val key = keyOf(huntId, spotIndex)
            val photo = File(dir, "$key.jpg")
            photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            File(dir, "$key.json").writeText(
                JSONObject().put("huntId", huntId).put("spotIndex", spotIndex).put("takenAt", nowMillis)
                    .apply { if (lat != null && lng != null) { put("lat", lat); put("lng", lng); put("accuracy", accuracy ?: 999.0); put("mock", mock) } }
                    .toString()
            )
            _pending.value = load()
        }

    suspend fun decode(p: Pending): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { BitmapFactory.decodeFile(p.photo.absolutePath) }.getOrNull()
    }

    suspend fun remove(p: Pending) = withContext(Dispatchers.IO) {
        p.photo.delete()
        File(dir, "${p.key}.json").delete()
        _pending.value = load()
    }

    private fun load(nowMillis: Long = System.currentTimeMillis()): List<Pending> {
        val out = mutableListOf<Pending>()
        dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { meta ->
            val p = runCatching {
                val j = JSONObject(meta.readText())
                Pending(
                    j.getString("huntId"), j.getInt("spotIndex"), j.getLong("takenAt"), File(dir, meta.name.removeSuffix(".json") + ".jpg"),
                    lat = j.optDouble("lat").takeIf { !it.isNaN() }, lng = j.optDouble("lng").takeIf { !it.isNaN() },
                    accuracy = j.optDouble("accuracy").takeIf { !it.isNaN() }, mock = j.optBoolean("mock", false),
                )
            }.getOrNull()
            if (p == null || !p.photo.exists() || nowMillis - p.takenAtMillis > MAX_AGE_MS) {
                meta.delete()
                p?.photo?.delete()
            } else {
                out += p
            }
        }
        return out.sortedBy { it.takenAtMillis }
    }

    companion object {
        /** A queued photo older than this is dropped unchecked (privacy, and the hunt moved on). */
        const val MAX_AGE_MS = 48L * 60 * 60 * 1000
        fun keyOf(huntId: String, spotIndex: Int) = "${huntId}_$spotIndex"
    }
}
