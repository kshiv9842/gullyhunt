package com.gullyhunt.app.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.gullyhunt.app.data.model.PhotoVerificationResult
import com.gullyhunt.engine.GENERIC_CHALLENGES
import com.gullyhunt.play.Clue
import com.gullyhunt.play.PlannedStop
import com.gullyhunt.play.Roman
import com.gullyhunt.play.StopKind
import com.gullyhunt.play.challengeClue
import com.gullyhunt.play.nameShape
import com.gullyhunt.play.revealsName
import com.gullyhunt.play.templateClue
import com.gullyhunt.play.typeNameEn
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Gemini (Firebase AI Logic) for two jobs only:
 * 1. writing riddles for spots the Hunt Engine already picked (AI never invents places or
 *    coordinates: it could put a "temple" on a highway or in someone's home);
 * 2. checking a check-in photo.
 *
 * TODO(server): photo checks must move server-side (Cloud Function) so a modified app cannot
 * fake a pass, and the server must blur faces and delete the photo. See docs/ROADMAP.md.
 */
class AiHuntRepository(
    /** Our AI server when AI_GATEWAY_URL is set (no key in the APK). Otherwise Firebase AI Logic. */
    private val rest: AiGatewayClient? = null,
) {
    private val useRest: Boolean get() = rest?.enabled == true

    private val restClueSchema = AiGatewayClient.arr(
        AiGatewayClient.obj(
            "order" to AiGatewayClient.int("Stop order number, copied from the input"),
            "riddleHi" to AiGatewayClient.str("Short riddle in simple Hindi (Devanagari), 1-2 lines"),
            "riddleEn" to AiGatewayClient.str("The same riddle in simple English"),
            "hintHi" to AiGatewayClient.str("An easier clue in Hindi (Devanagari)"),
            "hintEn" to AiGatewayClient.str("The same easier clue in English"),
        ),
    ).let { AiGatewayClient.obj("clues" to it) }

    private val restVerifySchema = AiGatewayClient.obj(
        "verified" to AiGatewayClient.bool("True only if the photo clearly shows the expected thing, taken outdoors"),
        "confidence" to AiGatewayClient.int("Confidence score 0 to 100"),
        "feedbackEn" to AiGatewayClient.str("Short encouraging English feedback"),
        "feedbackHi" to AiGatewayClient.str("Short encouraging Hindi (Devanagari) feedback"),
    )

    private val clueSchema = Schema.obj(
        properties = mapOf(
            "clues" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "order" to Schema.integer(description = "Stop order number, copied from the input"),
                        "riddleHi" to Schema.string(description = "Short riddle in simple Hindi (Devanagari), 1-2 lines"),
                        "riddleEn" to Schema.string(description = "The same riddle in simple English"),
                        "hintHi" to Schema.string(description = "An easier clue in Hindi (Devanagari)"),
                        "hintEn" to Schema.string(description = "The same easier clue in English"),
                    ),
                ),
            ),
        ),
    )

    private val photoVerifySchema = Schema.obj(
        properties = mapOf(
            "verified" to Schema.boolean(description = "True only if the photo clearly shows the expected thing, taken outdoors"),
            "confidence" to Schema.integer(description = "Confidence score 0 to 100"),
            "feedbackEn" to Schema.string(description = "Short encouraging English feedback"),
            "feedbackHi" to Schema.string(description = "Short encouraging Hindi (Devanagari) feedback"),
        ),
    )

    private val clueModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = clueSchema
                temperature = 0.9f
            },
        )
    }

    private val restTranslateSchema = AiGatewayClient.obj("items" to AiGatewayClient.arr(AiGatewayClient.str("One translated riddle, same order as the input")))

    private val translateModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = Schema.obj(mapOf("items" to Schema.array(items = Schema.string(description = "One translated riddle, same order as the input"))))
                temperature = 0.2f
            },
        )
    }

    private val visionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = photoVerifySchema
                temperature = 0.2f
            },
        )
    }

    /**
     * Clues for every stop, keyed by stop order. Never fails: any stop the AI skipped, or whose
     * riddle gives the name away, gets an offline template clue instead.
     */
    suspend fun writeClues(stops: List<PlannedStop>, seed: String): Map<Int, Clue> {
        val fallback = stops.associate { it.order to offlineClue(it, seed) }
        val spots = stops.filter { it.kind == StopKind.SPOT && it.type != null }
        if (spots.isEmpty()) return fallback

        // Only name + kind of place: no coordinates, no player data.
        val list = spots.joinToString("\n") { "${it.order}. \"${it.name.ifBlank { "(no name)" }}\" — ${typeNameEn(it.type!!)}" }
        val prompt = """
            Write treasure-hunt riddles for these real places in an Indian village or town.
            $list

            Rules:
            - The riddle must NOT contain the place's name or any word of it (the name is the answer).
            - Describe what the place looks like from the outside or what happens there.
            - Players stay outside: never ask them to go inside, touch water, climb, or approach animals.
            - Religious places: respectful, describe only the outside (flag, bell, dome, gate).
            - The hint is easier and may say the kind of place, still without the name.
            - Simple words a villager would use. Hindi in Devanagari script.
            - Return one entry per place with its order number.
        """.trimIndent()

        val stopByOrder = spots.associateBy { it.order }
        val byOrder = HashMap(fallback)
        val good = HashSet<Int>()
        /** Keeps the clues that pass our checks (a stop already good is not replaced). */
        fun accept(text: String?) {
            val arr = text?.let { runCatching { JSONObject(it).optJSONArray("clues") }.getOrNull() } ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val stop = stopByOrder[o.optInt("order", -1)] ?: continue
                if (stop.order in good) continue
                val clue = Clue(
                    riddleHi = o.optString("riddleHi").take(400),
                    riddleEn = o.optString("riddleEn").take(400),
                    hintHi = o.optString("hintHi").take(250),
                    hintEn = o.optString("hintEn").take(250),
                )
                val texts = listOf(clue.riddleHi, clue.riddleEn, clue.hintHi, clue.hintEn)
                if (texts.any { it.isBlank() || revealsName(it, stop.name) }) continue
                // The Hindi lines must really be Hindi (some models answer in English or Roman Hindi).
                if (!Roman.hasDevanagari(clue.riddleHi) || !Roman.hasDevanagari(clue.hintHi)) continue
                // Add the name's shape ("क… ज… स…") so look-alike places can be told apart.
                val shape = nameShape(stop.name)
                byOrder[stop.order] = if (shape.isEmpty()) clue else clue.copy(
                    hintHi = "${clue.hintHi} (नाम: $shape)",
                    hintEn = "${clue.hintEn} (Name: $shape)",
                )
                good += stop.order
            }
        }

        // The whole job has one time budget: a busy AI shouldn't hold the hunt, and whatever
        // passed the checks by then is kept (the rest stay offline riddles, which are good too).
        val started = System.currentTimeMillis()
        try {
            withTimeout(CLUE_WAIT_MS) {
                accept(if (useRest) rest!!.generateJson(prompt, restClueSchema, 0.9) else clueModel.generateContent(prompt).text)
                // Some stops failed our checks: one more try on the server's best model.
                val left = CLUE_WAIT_MS - (System.currentTimeMillis() - started)
                if (useRest && good.size < spots.size && left > RETRY_MIN_MS) {
                    Log.i(TAG, "Clues: ${spots.size - good.size} failed checks; asking the quality model")
                    accept(rest!!.generateJson(prompt, restClueSchema, 0.7, quality = true))
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Clue writing timed out; ${good.size}/${spots.size} AI clues kept")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Clue writing failed; ${good.size}/${spots.size} AI clues kept", e)
        }
        return byOrder
    }

    private fun offlineClue(stop: PlannedStop, seed: String): Clue =
        if (stop.kind == StopKind.CHALLENGE) {
            val c = GENERIC_CHALLENGES.firstOrNull { it.id == stop.sourceId }
            challengeClue(c?.hi ?: stop.name, c?.en ?: stop.name)
        } else {
            templateClue(stop.type!!, stop.name, seed)
        }

    /**
     * @param expected what must be in the photo: a spot ("temple", name) or a challenge label.
     */
    suspend fun verifyCheckInPhoto(bitmap: Bitmap, expected: String, isChallenge: Boolean, indoor: Boolean = false): Result<PhotoVerificationResult> {
        val scaled = scaleDownIfNeeded(bitmap, maxDimension = 1024)
        val prompt = if (indoor) """
            You check photos for GullyHunt's home mode: a player finds everyday things inside their own home.
            The player must photograph: $expected.
            - verified=true only if it is a real camera photo that clearly shows that thing. Indoors is expected.
            - Reject screenshots, photos of a screen or printout, dark or blank frames.
            - People in the photo are not what is checked; never describe or identify anyone.
            - Return verified=true only if confidence >= 60. Short, kind feedback in English and Hindi.
        """.trimIndent() else """
            You check photos for GullyHunt, an outdoor treasure hunt in India.
            ${if (isChallenge) "The player must photograph: $expected." else "The player must photograph this place from outside: $expected."}
            - verified=true only if it is a real outdoor camera photo that clearly shows that.
            - Reject screenshots, photos of a screen or printout, indoor photos, dark or blank frames.
            - Reject photos taken inside a home, courtyard or field.
            - People in the photo are not what is checked; never describe or identify anyone.
            - Return verified=true only if confidence >= 60. Short, kind feedback in English and Hindi.
        """.trimIndent()

        return try {
            val responseText = withTimeout(45_000L) {
                if (useRest) {
                    val jpeg = java.io.ByteArrayOutputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        out.toByteArray()
                    }
                    rest!!.generateJson(prompt, restVerifySchema, 0.2, jpeg)
                } else {
                    visionModel.generateContent(content { image(scaled); text(prompt) }).text
                }
            }
            val root = JSONObject(responseText ?: throw IllegalStateException("Empty AI response"))
            val confidence = root.optInt("confidence", 0).coerceIn(0, 100)
            // The app also enforces the threshold; the model's own "verified" is not enough.
            val verified = root.optBoolean("verified", false) && confidence >= MIN_CONFIDENCE
            Result.success(
                PhotoVerificationResult(
                    verified = verified,
                    confidence = confidence,
                    feedbackEn = root.optString("feedbackEn").take(200),
                    feedbackHi = root.optString("feedbackHi").take(200),
                ),
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Photo verification timed out", e)
            Result.failure(IllegalStateException("timeout"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Photo verification failed", e)
            Result.failure(e)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    /**
     * Family hunt: does `attempt` show the same hiding spot as `reference` (both taken in the
     * same home)? Both photos go only to the model for this one check and are not stored.
     */
    suspend fun compareSpotPhotos(reference: Bitmap, attempt: Bitmap): Result<PhotoVerificationResult> {
        val a = scaleDownIfNeeded(reference, maxDimension = 768)
        val b = scaleDownIfNeeded(attempt, maxDimension = 768)
        val prompt = """
            Family treasure hunt at home. Image 1 is the hiding spot chosen by the person who hid something.
            Image 2 was taken by the player who is searching.
            - verified=true only if image 2 clearly shows the same spot or object as image 1
              (angle, light and distance may differ; the hidden item may now be visible or picked up).
            - Reject screenshots, photos of a screen, dark or blank frames.
            - Never describe or identify people.
            - Return verified=true only if confidence >= 60. Short, playful feedback in English and Hindi.
        """.trimIndent()
        return try {
            val responseText = withTimeout(45_000L) {
                if (useRest) {
                    fun jpg(bm: Bitmap) = java.io.ByteArrayOutputStream().use { out -> bm.compress(Bitmap.CompressFormat.JPEG, 80, out); out.toByteArray() }
                    rest!!.generateJson(prompt, restVerifySchema, 0.2, listOf(jpg(a), jpg(b)))
                } else {
                    visionModel.generateContent(content { image(a); image(b); text(prompt) }).text
                }
            }
            val root = JSONObject(responseText ?: throw IllegalStateException("Empty AI response"))
            val confidence = root.optInt("confidence", 0).coerceIn(0, 100)
            Result.success(
                PhotoVerificationResult(
                    verified = root.optBoolean("verified", false) && confidence >= MIN_CONFIDENCE,
                    confidence = confidence,
                    feedbackEn = root.optString("feedbackEn").take(200),
                    feedbackHi = root.optString("feedbackHi").take(200),
                ),
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("timeout"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Photo compare failed", e)
            Result.failure(e)
        } finally {
            if (a !== reference) a.recycle()
            if (b !== attempt) b.recycle()
        }
    }

    /**
     * Translates a player's riddles (friend hunt) to the other app language, so the friend can
     * read them in theirs. Only the riddle texts are sent. Returns null on any failure (the
     * caller keeps the original text in both languages).
     */
    /**
     * Riddles about well-known places of a town (friend quiz), keyed by list index. Only what
     * each place is known for or its history; no recent news, people, religion or politics.
     * Returns only the riddles that came back clean; the caller fills the rest offline.
     */
    suspend fun writeFamousRiddles(places: List<com.gullyhunt.play.FamousPlace>, area: String): Map<Int, Clue> {
        if (places.isEmpty()) return emptyMap()
        // Each place carries its Wikipedia facts; the model may use only those (its own memory
        // can be wrong, more so for small free models).
        val list = places.mapIndexed { i, p ->
            "${i + 1}. \"${p.name}\" — ${p.kindEn}\n   Facts: ${p.facts.ifBlank { "(none: describe only this kind of place)" }}"
        }.joinToString("\n")
        val prompt = """
            Write fun quiz riddles about these well-known places in or near $area, India.
            $list

            Rules:
            - The riddle must NOT contain the place's name or any word of it (the name is the answer).
            - Use ONLY the facts given under each place: what it is, when and by whom it was built,
              what it looks like. Never add a date, number, name or story that is not in its facts.
            - A place with no facts: describe only what this kind of place looks like; no history.
            - Never mention recent news, accidents, crimes, riots, politics, religion, or living people.
            - Make the player think a little, with a light, playful tone. 1-2 short lines.
            - The hint is easier and may say the kind of place, still without the name.
            - Simple words. Hindi in Devanagari script.
            - Return one entry per place, "order" = its number in the list.
        """.trimIndent()
        val out = HashMap<Int, Clue>()
        fun accept(text: String?) {
            val arr = text?.let { runCatching { JSONObject(it).optJSONArray("clues") }.getOrNull() } ?: return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val idx = o.optInt("order", -1) - 1
                val place = places.getOrNull(idx) ?: continue
                if (idx in out) continue
                val clue = Clue(o.optString("riddleHi").take(400), o.optString("riddleEn").take(400), o.optString("hintHi").take(250), o.optString("hintEn").take(250))
                val texts = listOf(clue.riddleHi, clue.riddleEn, clue.hintHi, clue.hintEn)
                if (texts.any { it.isBlank() || com.gullyhunt.play.famousLeaks(it, place.name) }) continue
                // A year or number the facts don't have is most likely made up.
                if (texts.any { !com.gullyhunt.play.famousNumbersOk(it, place.facts) }) continue
                if (!Roman.hasDevanagari(clue.riddleHi)) continue
                out[idx] = clue
            }
        }
        val started = System.currentTimeMillis()
        try {
            withTimeout(FAMOUS_WAIT_MS) {
                accept(if (useRest) rest!!.generateJson(prompt, restClueSchema, 0.8) else clueModel.generateContent(prompt).text)
                val left = FAMOUS_WAIT_MS - (System.currentTimeMillis() - started)
                if (useRest && out.size < places.size && left > RETRY_MIN_MS) {
                    Log.i(TAG, "Famous riddles: ${places.size - out.size} failed checks; asking the quality model")
                    accept(rest!!.generateJson(prompt, restClueSchema, 0.6, quality = true))
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Famous riddles timed out; ${out.size}/${places.size} kept")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Famous riddles failed; ${out.size}/${places.size} kept", e)
        }
        return out
    }

    private val restPaheliSchema = AiGatewayClient.obj(
        "items" to AiGatewayClient.arr(
            AiGatewayClient.obj(
                "riddleHi" to AiGatewayClient.str("The riddle in simple Hindi (Devanagari), 1-2 lines"),
                "riddleEn" to AiGatewayClient.str("The same riddle in simple English"),
                "answerHi" to AiGatewayClient.str("The answer in Hindi, 1-3 words"),
                "answerEn" to AiGatewayClient.str("The answer in English, 1-3 words"),
                "wrongHi" to AiGatewayClient.arr(AiGatewayClient.str("A clearly wrong choice in Hindi")),
                "wrongEn" to AiGatewayClient.arr(AiGatewayClient.str("The same wrong choice in English, same order")),
            ),
        ),
    )

    /**
     * Brand-new riddles for a theme pack, so games don't repeat (owner, 21 Nov 2026). Only
     * well-formed ones are kept: an answer, 3 distinct wrong choices, the answer not in the
     * riddle. Empty when the AI is unavailable; callers fall back to the hand-written packs.
     */
    suspend fun writePaheliyan(pack: com.gullyhunt.play.PaheliPack, n: Int, avoidAnswers: List<String>): List<com.gullyhunt.play.Paheli> {
        if (!useRest) return emptyList()
        val theme = when (pack) {
            com.gullyhunt.play.PaheliPack.DESI -> "classic Indian village life (kitchen, farm, festivals, nature)"
            com.gullyhunt.play.PaheliPack.STUDENT -> "school and college student life"
            com.gullyhunt.play.PaheliPack.OFFICE -> "funny office and work life"
            com.gullyhunt.play.PaheliPack.GAMING -> "mobile and video games"
            com.gullyhunt.play.PaheliPack.MASTI -> "light, funny everyday habits (laughing at ourselves, never at a person or group)"
        }
        val prompt = """
            Write $n new, funny riddles (paheliyan) about $theme for Indian players.
            Rules:
            - Each answer is one everyday thing or idea, unambiguous; the riddle must not contain the answer.
            - Give exactly 3 wrong choices that are clearly wrong but from the same world.
            - Clean and kind: no insults, no body shaming, no caste, religion, politics, gender jokes, no real people or brands.
            - Do not reuse these answers: ${avoidAnswers.take(40).joinToString(", ")}.
            - Simple words. Hindi in Devanagari script.
        """.trimIndent()
        fun parse(text: String): List<com.gullyhunt.play.Paheli> {
            val arr = runCatching { JSONObject(text).optJSONArray("items") }.getOrNull() ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val hi = o.optString("riddleHi").trim().take(300)
                val en = o.optString("riddleEn").trim().take(300)
                val aHi = o.optString("answerHi").trim().take(40)
                val aEn = o.optString("answerEn").trim().take(40)
                val wHi = o.optJSONArray("wrongHi")?.let { w -> (0 until w.length()).map { w.optString(it).trim().take(40) } }.orEmpty()
                val wEn = o.optJSONArray("wrongEn")?.let { w -> (0 until w.length()).map { w.optString(it).trim().take(40) } }.orEmpty()
                val options = (wHi.zip(wEn).take(3).map { (h, e) -> "$h|$e" }) + "$aHi|$aEn"
                val ok = hi.isNotBlank() && en.isNotBlank() && aHi.isNotBlank() && aEn.isNotBlank() &&
                    wHi.size >= 3 && wEn.size >= 3 && options.toSet().size == 4 && options.none { it.startsWith("|") || it.endsWith("|") } &&
                    !hi.contains(aHi) && !en.lowercase().contains(aEn.lowercase()) &&
                    avoidAnswers.none { it.equals(aEn, ignoreCase = true) }
                if (ok) com.gullyhunt.play.Paheli(hi, en, "$aHi|$aEn", options.dropLast(1), pack) else null
            }
        }
        return try {
            withTimeout(30_000L) {
                val first = parse(rest!!.generateJson(prompt, restPaheliSchema, 1.0))
                // Too few passed our checks: one try on the server's best model.
                if (first.size >= n) first
                else (first + parse(rest!!.generateJson(prompt, restPaheliSchema, 0.9, quality = true)))
                    .distinctBy { it.answer.lowercase() }
            }
        } catch (e: TimeoutCancellationException) {
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Fresh paheliyan failed; using the packs", e)
            emptyList()
        }
    }

    suspend fun translateRiddles(texts: List<String>, toEnglish: Boolean): List<String>? {
        if (texts.isEmpty()) return emptyList()
        val target = if (toEnglish) "simple English" else "simple Hindi in Devanagari script"
        val numbered = texts.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n")
        val prompt = """
            Translate these short treasure-hunt riddles into $target. Keep the meaning and the playful tone.
            Do not add place names or anything that isn't in the original. Return one item per riddle, same order.
            $numbered
        """.trimIndent()
        return try {
            fun parse(text: String?): List<String>? {
                val arr = text?.let { runCatching { JSONObject(it).optJSONArray("items") }.getOrNull() } ?: return null
                val out = (0 until arr.length()).map { arr.optString(it).trim().take(400) }
                // Same count, none blank, and Hindi really in Devanagari.
                return if (out.size != texts.size || out.any { it.isBlank() } || (!toEnglish && out.any { !Roman.hasDevanagari(it) })) null else out
            }
            withTimeout(25_000L) {
                parse(if (useRest) rest!!.generateJson(prompt, restTranslateSchema, 0.2) else translateModel.generateContent(prompt).text)
                    ?: if (useRest) parse(rest!!.generateJson(prompt, restTranslateSchema, 0.2, quality = true)) else null
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) null else throw e
        } catch (e: Exception) {
            Log.w(TAG, "Riddle translation failed", e)
            null
        }
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDimension) return source
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    private companion object {
        const val TAG = "AiHuntRepository"
        const val MODEL = "gemini-3.8-flash"
        const val MIN_CONFIDENCE = 60
        /** How long a new hunt waits for AI riddles before using the offline ones. */
        /**
         * The whole clue job (first answer + one quality retry). Early on the server took
         * ~4-17 s and 12 s dropped many AI riddles; since the router allowlist (30 Nov 2026 logs)
         * text answers take ~1 s, at most ~10 s. 15 s keeps them and the build fast; whatever
         * isn't ready stays an offline riddle.
         */
        const val CLUE_WAIT_MS = 15_000L
        /** A second, quality try only when at least this much of the budget is left. */
        const val RETRY_MIN_MS = 6_000L
        /** Friend quiz about famous places (the creator waits on a loading screen). */
        const val FAMOUS_WAIT_MS = 45_000L
    }
}
