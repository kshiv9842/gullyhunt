package com.gullyhunt.play

import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.createRng
import com.gullyhunt.engine.haversine
import kotlin.math.abs
import kotlin.math.max

/**
 * "Aas Pass" route (owner, 20 Nov 2026): play the same hunt from home. Each stop becomes a
 * riddle with 4 choices; no GPS, camera or travel. Every wrong pick removes one wrong choice and
 * costs the same as a hint, so points still fall to [PlayRules.minStopPoints] at worst.
 * Never gives Empire land: a flag needs the player at the place.
 */
enum class HuntRoute { LOCATION, AAS_PASS;
    companion object {
        /** Old hunts and members who haven't chosen yet play the Location route. */
        fun fromWire(s: String?): HuntRoute = entries.firstOrNull { it.name == s } ?: LOCATION
    }
}

/**
 * NAME: pick the real place's name. TYPE: pick the kind of place.
 * Gaon Quiz (owner, 21 Nov 2026): NEAREST: which place is closest to a named one;
 * DIRECTION: which way one place lies from another ([Direction] names as options).
 * PAHELI: a riddle or an "about me" question; options "हिंदी|English" or the creator's own words.
 */
enum class AasPassKind { NAME, TYPE, NEAREST, DIRECTION, PAHELI;
    val isGaonQuiz: Boolean get() = this == NEAREST || this == DIRECTION
}

data class AasPassStage(
    val kind: AasPassKind,
    /** Place names (NAME) or [SpotType] names (TYPE), in display order. */
    val options: List<String>,
    val answer: String,
    /** Generic TYPE stages only; otherwise the stop's own riddle is used. */
    val riddleHi: String = "",
    val riddleEn: String = "",
    /** NAME stages: the kind of each option ([SpotType] name), shown under the name. */
    val optionKinds: List<String> = emptyList(),
    /** NAME stages where every choice is the same kind: show the answer's first letters. */
    val showShape: Boolean = false,
)

object AasPassRules {
    const val choices = 4
    /** Kinds for generic riddles: everyday public places. */
    val GENERIC_TYPES = listOf(
        SpotType.BUS_STOP, SpotType.SHOP, SpotType.PANCHAYAT_BHAWAN, SpotType.TREE,
        SpotType.PLAYGROUND, SpotType.WATER_TANK, SpotType.STATUE,
    )
}

private fun <T> List<T>.seededShuffle(seed: String): List<T> {
    val rng = createRng(seed)
    val out = toMutableList()
    for (i in out.indices.reversed()) {
        val j = (rng.next() * (i + 1)).toInt().coerceAtMost(i)
        val t = out[i]; out[i] = out[j]; out[j] = t
    }
    return out
}

private fun key(name: String) = name.trim().lowercase()

private fun openPlace(t: SpotType) = !t.isReligious && t !in EmpireRules.CLOSED_TYPES

/**
 * The Aas Pass version of a stop; the riddle always fits the answer (owner, 20 Nov 2026):
 * - Easy: "what kind of place is this?", the answer is the stop's own kind, with its own riddle.
 * - Medium and harder: "which nearby place is this?", each name shown with its kind. Decoys of
 *   the same kind first (then the first letters of the answer are shown); otherwise other kinds.
 * Sacred places, schools, water points and photo challenges are never a target from home
 * (handoff §10): they get a generic riddle instead.
 */
fun aasPassStage(stop: PlannedStop, pool: List<Spot>, seed: String, difficulty: Difficulty? = Difficulty.MEDIUM): AasPassStage {
    val type = stop.type
    if (stop.kind != StopKind.SPOT || type == null || !openPlace(type) || stop.name.isBlank()) return genericStage(seed)
    if (difficulty == Difficulty.EASY) return typeStage(type, seed)
    // Medium and harder mix in Gaon Quiz questions about the same stop (one in three each).
    val here = Spot(stop.sourceId, stop.name.trim(), type, com.gullyhunt.engine.SpotSource.OSM, com.gullyhunt.engine.SpotStatus.VERIFIED, stop.lat, stop.lng)
    when ((createRng("$seed|variant").next() * 3).toInt()) {
        1 -> nearestStage(here, pool, seed)?.let { return it }
        2 -> directionStage(here, pool, seed)?.let { return it }
    }
    val others = pool
        .filter { openPlace(it.type) && it.name.isNotBlank() && key(it.name) != key(stop.name) }
        .distinctBy { key(it.name) }
        .sortedBy { it.id }
        .seededShuffle("$seed|decoys")
    val same = others.filter { it.type == type }
    val need = AasPassRules.choices - 1
    val decoys = if (same.size >= need) same.take(need) else (same + others.filter { it.type != type }).take(need)
    if (decoys.size < need) return typeStage(type, seed)
    val answer = stop.name.trim()
    val choices = (decoys.map { it.name.trim() to it.type } + (answer to type)).seededShuffle("$seed|order")
    return AasPassStage(
        AasPassKind.NAME, choices.map { it.first }, answer,
        optionKinds = choices.map { it.second.name },
        showShape = choices.all { it.second == type },
    )
}

/** "What kind of place is this?" for a real stop: its own kind among 3 everyday others. */
private fun typeStage(type: SpotType, seed: String): AasPassStage {
    // "Other" has only a vague riddle ("a place everyone knows"): not a fair answer.
    if (type == SpotType.OTHER) return genericStage(seed)
    val others = AasPassRules.GENERIC_TYPES.filter { it != type }.seededShuffle("$seed|types").take(AasPassRules.choices - 1)
    return AasPassStage(AasPassKind.TYPE, (others + type).map { it.name }.seededShuffle("$seed|order"), type.name)
}

/** "What kind of place is this?" Used when there's no location, or the stop can't be a target. */
fun genericStage(seed: String): AasPassStage {
    val types = AasPassRules.GENERIC_TYPES.seededShuffle("$seed|types").take(AasPassRules.choices)
    val answer = types.first()
    val clue = templateClue(answer, "", seed)
    return AasPassStage(AasPassKind.TYPE, types.map { it.name }.seededShuffle("$seed|order"), answer.name, clue.riddleHi, clue.riddleEn)
}

/** Choices still shown after `wrongPicks` mistakes (one wrong choice goes per mistake). */
fun aasPassVisible(stage: AasPassStage, wrongPicks: Int): List<String> {
    val drop = stage.options.filter { it != stage.answer }.take(wrongPicks.coerceIn(0, AasPassRules.choices - 1)).toSet()
    return stage.options.filter { it !in drop }
}

fun aasPassCorrect(stage: AasPassStage, picked: String): Boolean = picked == stage.answer

// ---- Gaon Quiz: how real places sit around each other ---------------------------------------

object GaonQuizRules {
    /** Closer than this, "which way" or "which is nearer" isn't fair with phone-grade map data. */
    const val minMeters = 150.0
    /** A decoy must be at least this much farther than the right answer (and ×1.5). */
    const val nearestGapMeters = 150.0
}

private fun openOthers(anchor: Spot, pool: List<Spot>) = pool
    .filter { openPlace(it.type) && it.name.isNotBlank() && key(it.name) != key(anchor.name) }
    .distinctBy { key(it.name) }
    .sortedWith(compareBy({ haversine(anchor, it) }, { it.id }))

/** "Which of these is closest to X?" The decoys are clearly farther, so one answer is fair. */
fun nearestStage(anchor: Spot, pool: List<Spot>, seed: String): AasPassStage? {
    val others = openOthers(anchor, pool)
    val nearest = others.firstOrNull() ?: return null
    val d0 = haversine(anchor, nearest)
    val far = others.drop(1).filter { haversine(anchor, it) >= max(d0 * 1.5, d0 + GaonQuizRules.nearestGapMeters) }
    if (far.size < AasPassRules.choices - 1) return null
    val choices = (far.seededShuffle("$seed|far").take(AasPassRules.choices - 1) + nearest).seededShuffle("$seed|order")
    val a = anchor.name.trim()
    return AasPassStage(
        AasPassKind.NEAREST, choices.map { it.name.trim() }, nearest.name.trim(),
        riddleHi = "“$a” के सबसे पास इनमें से कौन सी जगह है?",
        riddleEn = "Which of these is closest to “$a”?",
        optionKinds = choices.map { it.type.name },
    )
}

private fun ringGap(a: Direction, b: Direction): Int = abs(a.ordinal - b.ordinal).let { minOf(it, 8 - it) }

/**
 * "Which way is X from Y?" Y is the nearest open place at least [GaonQuizRules.minMeters] away.
 * Wrong choices are 90° or more off, so a bearing near a sector edge can't make two answers right.
 */
fun directionStage(target: Spot, pool: List<Spot>, seed: String): AasPassStage? {
    val from = openOthers(target, pool).firstOrNull { haversine(target, it) >= GaonQuizRules.minMeters } ?: return null
    val answer = Direction.between(from, target)
    val decoys = Direction.entries.filter { ringGap(it, answer) >= 2 }.seededShuffle("$seed|dir").take(AasPassRules.choices - 1)
    val f = from.name.trim()
    val t = target.name.trim()
    return AasPassStage(
        AasPassKind.DIRECTION, (decoys + answer).map { it.name }.seededShuffle("$seed|order"), answer.name,
        riddleHi = "“$f” से “$t” किस दिशा में है?",
        riddleEn = "Which way is “$t” from “$f”?",
    )
}

/** Friend hunts played from home: a Gaon Quiz question for each picked place (else its name). */
fun gaonQuizStage(place: Spot, pool: List<Spot>, seed: String): AasPassStage {
    val first = (createRng("$seed|variant").next() * 2).toInt() == 0
    return (if (first) nearestStage(place, pool, seed) ?: directionStage(place, pool, seed)
    else directionStage(place, pool, seed) ?: nearestStage(place, pool, seed))
        ?: aasPassStage(
            PlannedStop(1, StopKind.SPOT, place.id, place.name, place.type, place.lat, place.lng, place.type.wire, PlayRules.spotPoints),
            pool, seed, Difficulty.HARD,
        )
}
