package com.gullyhunt.play

import kotlin.math.max
import kotlin.math.min

/**
 * Photo check in layers (owner, 20 Nov 2026):
 *  1. on the phone (always, offline): blank/dark frames, a re-used photo, colour challenges,
 *     and on-device image labels;
 *  2. the AI (when reachable) makes the main decision;
 *  3. nothing is accepted blindly: when the AI is unavailable, only a clear on-phone match
 *     passes; anything unsure waits in the queue for the AI.
 * Pure functions: pixels come in as ARGB ints, labels as (text, confidence).
 */
object VerifyRules {
    const val minLabelConfidence = 0.6f
    /** Share of the centre of the photo that must be the asked colour for an on-phone pass. */
    const val minColorShare = 0.08
    const val minBrightness = 0.06
    const val maxBrightness = 0.97
    /** Two photos this close (bits of a 64-bit dHash) count as the same photo. */
    const val duplicateMaxBits = 6
    const val duplicateWindowDays = 7
}

enum class LocalVerdict { MATCH, MISMATCH, UNSURE, BAD_PHOTO }

enum class Decision { ACCEPT_AI, ACCEPT_LOCAL, REJECT, QUEUE }

enum class ColorTarget(val hueFrom: Float, val hueTo: Float) {
    RED(345f, 15f), YELLOW(45f, 65f), GREEN(70f, 170f), BLUE(195f, 250f),
}

/** Challenges that are about a colour: checked by counting pixels, not by labels. */
val COLOR_TARGETS: Map<String, ColorTarget> = mapOf(
    "red_object" to ColorTarget.RED, "post_box" to ColorTarget.RED,
    "yellow_object" to ColorTarget.YELLOW, "marigold" to ColorTarget.YELLOW,
    "green_object" to ColorTarget.GREEN, "green_window" to ColorTarget.GREEN,
    "blue_object" to ColorTarget.BLUE, "blue_door" to ColorTarget.BLUE,
)

/**
 * On-device labels (lower case) that confirm a verifyLabel. Unknown labels never reject on
 * their own: the on-device model knows only a few hundred words, so "no match" means
 * "ask the AI", not "wrong".
 */
val LABEL_MATCHES: Map<String, Set<String>> = mapOf(
    // Outdoor place types (the GPS geofence already proves the place).
    "temple" to setOf("temple", "shrine", "building", "tower"),
    "mosque" to setOf("mosque", "building", "tower"),
    "church" to setOf("church", "building"),
    "gurudwara" to setOf("temple", "building"),
    "school" to setOf("building", "school", "house", "window", "fence"),
    "hand_pump" to setOf("pipe", "metal", "water"),
    "well" to setOf("well", "water", "brick"),
    "shop" to setOf("shop", "building", "store", "market", "signage", "awning"),
    "panchayat_bhawan" to setOf("building", "house"),
    "tree" to setOf("tree", "plant", "branch", "leaf", "trunk"),
    "statue" to setOf("statue", "sculpture", "monument"),
    "playground" to setOf("playground", "swing", "slide", "park"),
    "water_tank" to setOf("tower", "tank", "building"),
    "bus_stop" to setOf("bus", "building", "bench", "road"),
    "pond" to setOf("lake", "pond", "water", "river"),
    // Challenges.
    "bicycle" to setOf("bicycle", "bicycle wheel", "wheel"),
    "tractor" to setOf("tractor", "vehicle", "wheel", "tire"),
    "scooter" to setOf("scooter", "motorcycle", "vehicle"),
    "e_rickshaw" to setOf("vehicle", "rickshaw", "wheel"),
    "tyre" to setOf("tire", "wheel"),
    "street_light" to setOf("street light", "lamp", "pole"),
    "solar_panel" to setOf("solar panel", "roof"),
    "bench" to setOf("bench", "chair"),
    "flower_pot" to setOf("flowerpot", "plant", "flower"),
    "potted_plant" to setOf("flowerpot", "plant", "flower", "houseplant"),
    "banana_plant" to setOf("plant", "leaf", "banana"),
    "neem_tree" to setOf("tree", "plant", "leaf"),
    "clock" to setOf("clock", "watch", "wall clock"),
    "brick_stack" to setOf("brick", "wall"),
    "clay_pot" to setOf("pottery", "jar", "vase", "pot"),
    "iron_gate" to setOf("gate", "fence", "metal"),
    "carved_door" to setOf("door", "wood"),
    "indian_flag" to setOf("flag"),
    // Ghar Mode.
    "steel_glass" to setOf("cup", "glass", "tableware", "metal"),
    "wall_calendar" to setOf("calendar", "paper", "poster"),
    "coin" to setOf("coin", "money", "currency", "metal"),
    "broom" to setOf("broom"),
    "bucket" to setOf("bucket", "pail"),
    "book" to setOf("book", "paper", "publication"),
    "pillow" to setOf("pillow", "cushion", "bed"),
    "slippers" to setOf("shoe", "footwear", "sandal", "slipper"),
    "umbrella" to setOf("umbrella"),
    "comb" to setOf("comb", "hair"),
    "spoon" to setOf("spoon", "cutlery", "tableware"),
    "toy" to setOf("toy", "doll", "teddy bear", "ball"),
    "picture_frame" to setOf("picture frame", "frame", "painting", "mirror"),
)

/** Average brightness 0..1. */
fun brightness(argb: IntArray): Double {
    if (argb.isEmpty()) return 0.0
    var sum = 0.0
    for (p in argb) {
        val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
        sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    }
    return sum / argb.size
}

/** Hue 0..360 (or -1 for greys, too dark or too pale to have a colour). */
fun hueOf(argb: Int): Float {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
    val d = mx - mn
    // Dull and dark colours (olive, bottle green, faded paint) still count.
    if (mx < 0.15f || d < 0.10f || d / mx < 0.22f) return -1f
    val h = when (mx) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    return if (h < 0) h + 360f else h
}

/**
 * Share of pixels with the target colour, after a gray-world white balance: indoor bulbs make
 * everything yellow-orange, which pushed greens out of range before.
 */
fun colorShare(argb: IntArray, target: ColorTarget): Double {
    if (argb.isEmpty()) return 0.0
    var sr = 0.0; var sg = 0.0; var sb = 0.0
    for (p in argb) { sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF }
    val gray = (sr + sg + sb) / 3.0
    fun gain(sum: Double) = if (sum <= 0.0) 1.0 else (gray / sum).coerceIn(0.6, 1.6)
    val gr = gain(sr); val gg = gain(sg); val gb = gain(sb)
    var hit = 0
    for (p in argb) {
        val r = (((p shr 16) and 0xFF) * gr).toInt().coerceIn(0, 255)
        val g = (((p shr 8) and 0xFF) * gg).toInt().coerceIn(0, 255)
        val b = ((p and 0xFF) * gb).toInt().coerceIn(0, 255)
        val h = hueOf((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
        if (h < 0) continue
        val inRange = if (target.hueFrom <= target.hueTo) h in target.hueFrom..target.hueTo
        else h >= target.hueFrom || h <= target.hueTo
        if (inRange) hit++
    }
    return hit.toDouble() / argb.size
}

/** 64-bit difference hash from a 9×8 grid of grey values (row-major, 72 values). */
fun dHash(gray9x8: IntArray): Long {
    require(gray9x8.size == 72) { "need 9x8 values" }
    var h = 0L
    for (y in 0 until 8) for (x in 0 until 8) {
        h = h shl 1
        if (gray9x8[y * 9 + x] > gray9x8[y * 9 + x + 1]) h = h or 1L
    }
    return h
}

fun hammingBits(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

fun isDuplicate(hash: Long, recent: Collection<Long>): Boolean =
    recent.any { hammingBits(hash, it) <= VerifyRules.duplicateMaxBits }

/**
 * The on-phone verdict for one photo. `centre` = pixels of the middle of the photo,
 * `labels` = on-device labels with confidence.
 */
fun localVerdict(verifyLabel: String, centre: IntArray, labels: List<Pair<String, Float>>): LocalVerdict {
    val light = brightness(centre)
    if (light < VerifyRules.minBrightness || light > VerifyRules.maxBrightness) return LocalVerdict.BAD_PHOTO
    COLOR_TARGETS[verifyLabel]?.let { target ->
        // Plenty of the colour: pass on the phone. Otherwise the AI decides (a small object, odd
        // light or the colour off-centre is not proof of a wrong photo).
        return if (colorShare(centre, target) >= VerifyRules.minColorShare) LocalVerdict.MATCH else LocalVerdict.UNSURE
    }
    val wanted = LABEL_MATCHES[verifyLabel] ?: return LocalVerdict.UNSURE
    val hit = labels.any { (text, conf) -> conf >= VerifyRules.minLabelConfidence && text.lowercase() in wanted }
    return if (hit) LocalVerdict.MATCH else LocalVerdict.UNSURE
}

/**
 * Final decision. `aiVerified` = the AI's answer, or null when the AI was unreachable.
 * The AI decides when it answers; the phone can veto clear failures; without the AI only a
 * clear on-phone match passes, everything else waits for the AI.
 */
fun decide(local: LocalVerdict, aiVerified: Boolean?): Decision = when {
    local == LocalVerdict.BAD_PHOTO || local == LocalVerdict.MISMATCH -> Decision.REJECT
    aiVerified == true -> Decision.ACCEPT_AI
    aiVerified == false -> Decision.REJECT
    local == LocalVerdict.MATCH -> Decision.ACCEPT_LOCAL
    else -> Decision.QUEUE
}
