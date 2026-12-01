package com.gullyhunt.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.gullyhunt.play.HomeRules
import com.gullyhunt.play.cleanFamilyHint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Family hunt kept ONLY on this phone (app-private files): one person hides things at home and
 * photographs each hiding spot, then passes the phone to the seekers. Nothing is uploaded
 * except the two photos sent to the AI for one comparison. Everything is deleted when the
 * hunt ends, or after [HomeRules.familyKeepDays]. No account is needed to play, so family
 * members (including children) never get accounts or stored data.
 */
class FamilyHuntStore(context: Context) {
    data class Stop(val hint: String, val photo: File)
    data class FamilyHunt(val title: String, val createdAt: Long, val stops: List<Stop>, val found: Int)

    private val dir = File(context.filesDir, "family_hunt").apply { mkdirs() }
    private val meta = File(dir, "hunt.json")

    suspend fun load(nowMillis: Long = System.currentTimeMillis()): FamilyHunt? = withContext(Dispatchers.IO) {
        val hunt = runCatching {
            val j = JSONObject(meta.readText())
            val arr = j.getJSONArray("stops")
            FamilyHunt(
                title = j.optString("title"),
                createdAt = j.getLong("createdAt"),
                stops = (0 until arr.length()).map { arr.getJSONObject(it).let { s -> Stop(s.getString("hint"), File(dir, s.getString("photo"))) } },
                found = j.optInt("found", 0),
            )
        }.getOrNull()
        if (hunt == null) return@withContext null
        val expired = nowMillis - hunt.createdAt > HomeRules.familyKeepDays * 86_400_000L
        if (expired || hunt.stops.any { !it.photo.exists() }) {
            clearNow()
            null
        } else hunt
    }

    /** Saves a new hunt (replacing any old one). Photos are re-encoded, so no EXIF/location. */
    suspend fun save(title: String, stops: List<Pair<Bitmap, String>>, nowMillis: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        clearNow()
        dir.mkdirs()
        val arr = JSONArray()
        stops.forEachIndexed { i, (bmp, hint) ->
            val name = "spot_$i.jpg"
            File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            arr.put(JSONObject().put("hint", cleanFamilyHint(hint)).put("photo", name))
        }
        meta.writeText(JSONObject().put("title", cleanFamilyHint(title)).put("createdAt", nowMillis).put("stops", arr).put("found", 0).toString())
    }

    suspend fun setFound(found: Int) = withContext(Dispatchers.IO) {
        runCatching { meta.writeText(JSONObject(meta.readText()).put("found", found).toString()) }
    }

    suspend fun decode(stop: Stop): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { BitmapFactory.decodeFile(stop.photo.absolutePath) }.getOrNull()
    }

    suspend fun clear() = withContext(Dispatchers.IO) { clearNow() }

    private fun clearNow() {
        dir.listFiles()?.forEach { it.delete() }
    }
}
