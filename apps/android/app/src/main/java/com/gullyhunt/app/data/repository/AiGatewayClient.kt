package com.gullyhunt.app.data.repository

import android.util.Base64
import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Our AI server (apps/backend/src/llm-gateway): riddles, quizzes, translations and photo checks.
 *
 * **No key is inside the APK.** Every request carries the player's Firebase ID token and an App
 * Check token; the server checks both, rate-limits each player, and holds the AI keys itself.
 * Text goes to the FreeLLMAPI router there (Gemini if that fails); photos go to Gemini only.
 *
 * Address: AI_GATEWAY_URL (apps/android/.env; not a secret). Blank = off, and the app uses
 * Firebase AI Logic instead (release builds today).
 */
class AiGatewayClient(
    private val http: OkHttpClient,
    private val baseUrl: String = BuildConfig.AI_GATEWAY_URL,
) {
    val enabled: Boolean get() = baseUrl.isNotBlank()

    /** The model's JSON text for `prompt` (+ optional JPEG), shaped by [schema]. */
    suspend fun generateJson(prompt: String, schema: JSONObject, temperature: Double, jpeg: ByteArray? = null, quality: Boolean = false): String =
        generateJson(prompt, schema, temperature, listOfNotNull(jpeg), quality)

    /**
     * Same, with any number of JPEG images (e.g. a reference photo and an attempt).
     * [quality] = skip the free router and use the server's best model (Gemini): for a second
     * try after an answer failed our checks.
     */
    suspend fun generateJson(prompt: String, schema: JSONObject, temperature: Double, jpegs: List<ByteArray>, quality: Boolean = false): String {
        val wait = if (jpegs.isEmpty()) TEXT_MS else PHOTO_MS
        return kotlinx.coroutines.withTimeoutOrNull(wait) {
            val body = requestBody(prompt, schema, temperature, jpegs)
            try {
                call(body, refresh = false, quality)
            } catch (e: Unauthorized) {
                // Tokens last an hour; one fresh pair, then give up.
                call(body, refresh = true, quality)
            }
        } ?: throw IOException("AI server: no answer in ${wait / 1000} s")
    }

    private class Unauthorized : IOException("AI server: not signed in / app not verified")

    private suspend fun call(body: String, refresh: Boolean, quality: Boolean): String {
        val user = FirebaseAuth.getInstance().currentUser ?: throw IOException("AI server: not signed in")
        val idToken = user.getIdToken(refresh).await().token ?: throw IOException("AI server: no ID token")
        val appCheck = FirebaseAppCheck.getInstance().getAppCheckToken(refresh).await().token
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer $idToken")
            .header("X-Firebase-AppCheck", appCheck)
            .apply { if (quality) header("X-AI-Tier", "quality") }
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).await().use { res ->
            val text = res.body?.string().orEmpty()
            if (res.code == 401) throw Unauthorized()
            if (!res.isSuccessful) {
                // Status + the server's short message only; never the request (it carries tokens).
                val msg = runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrNull()
                throw IOException("AI server HTTP ${res.code}: ${msg?.take(120)}")
            }
            val root = JSONObject(text)
            // Which model answered (the server's route): logged so a bad riddle can be traced.
            Log.i(TAG, "answered by ${root.optString("model").take(60)}")
            val answer = root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content")
            return extractJson(answer) ?: throw IOException("AI server: no JSON in the answer")
        }
    }

    private fun requestBody(prompt: String, schema: JSONObject, temperature: Double, jpegs: List<ByteArray>): String {
        val content = JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
        for (jpeg in jpegs) {
            content.put(
                JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)),
                ),
            )
        }
        val system = "Reply with one JSON object only (no markdown, no extra text) that matches this " +
            "schema. Use exactly these field names. Schema: " + toJsonSchema(schema)
        return JSONObject()
            .put("model", "auto")
            .put("temperature", temperature)
            .put("response_format", JSONObject().put("type", "json_object"))
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", content)),
            )
            .toString()
    }

    companion object {
        private const val TAG = "AiGatewayClient"

        /** Longest wait (the server tries the router, then Gemini, within this). */
        const val TEXT_MS = 30_000L
        const val PHOTO_MS = 40_000L

        /** The first JSON object in a model answer (models sometimes wrap it in ``` fences or prose). */
        fun extractJson(answer: String): String? {
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val candidate = answer.substring(start, end + 1)
            return runCatching { JSONObject(candidate); candidate }.getOrElse {
                Log.w(TAG, "Answer was not valid JSON")
                null
            }
        }

        /** Gemini's OpenAPI subset (type: "OBJECT"…) as a plain JSON-Schema string for the prompt. */
        fun toJsonSchema(schema: JSONObject): String = convert(schema).toString()

        private fun convert(s: JSONObject): JSONObject {
            val out = JSONObject()
            s.optString("type").takeIf { it.isNotBlank() }?.let { out.put("type", it.lowercase()) }
            s.optString("description").takeIf { it.isNotBlank() }?.let { out.put("description", it) }
            s.optJSONObject("properties")?.let { props ->
                val p = JSONObject()
                props.keys().forEach { k -> p.put(k, convert(props.getJSONObject(k))) }
                out.put("properties", p)
            }
            s.optJSONArray("required")?.let { out.put("required", it) }
            s.optJSONObject("items")?.let { out.put("items", convert(it)) }
            return out
        }

        /** Schema helpers (Gemini OpenAPI subset; turned into JSON Schema for the prompt). */
        fun obj(vararg props: Pair<String, JSONObject>): JSONObject = JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
            .put("required", JSONArray(props.map { it.first }))

        fun str(description: String) = JSONObject().put("type", "STRING").put("description", description)
        fun int(description: String) = JSONObject().put("type", "INTEGER").put("description", description)
        fun bool(description: String) = JSONObject().put("type", "BOOLEAN").put("description", description)
        fun arr(items: JSONObject) = JSONObject().put("type", "ARRAY").put("items", items)
    }
}
