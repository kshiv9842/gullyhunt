package com.gullyhunt.play

import com.gullyhunt.engine.FilterOptions
import com.gullyhunt.engine.Hazard
import com.gullyhunt.engine.Point
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.filterSpots
import com.gullyhunt.engine.haversine
import kotlin.random.Random

/**
 * "Mera Rajya" (Empire): raise your flag (dhwaj) on safe places near you, keep it for the day,
 * climb from Baaghi to Maharaja. Everything here is pure so it can be tested; firestore.rules
 * repeat the parts that matter (4 h shield, private owner tag, one record per claim).
 */
object EmpireRules {
    const val shieldHours = 4
    /** The Empire day starts at 06:00 local, when outdoor play opens again. */
    const val dayStartHour = 6
    /** Still yours at 19:00 (outdoor play ends) = "whole day". */
    const val dayEndHour = 19
    /** India-only app: rules compute the same day in IST. */
    const val tzOffsetMinutes = 330
    const val nayakExtraLands = 2

    /** Never a flag here (shown locked): sacred places, schools, drinking water, open water. */
    val CLOSED_TYPES: Set<SpotType> = setOf(
        SpotType.TEMPLE, SpotType.MOSQUE, SpotType.CHURCH, SpotType.GURUDWARA,
        SpotType.SCHOOL, SpotType.HAND_PUMP, SpotType.WELL, SpotType.POND,
    )

    /** Kingdom colours; the same list is in firestore.rules. */
    val COLORS = listOf("#8B1A1A", "#1E3A8A", "#047857", "#7C3AED", "#B45309", "#BE185D", "#0E7490", "#4D7C0F")
}

data class EmpireLand(val spot: Spot, val landId: String, val closed: Boolean, val meters: Int)

/** Firestore-safe id for a spot's land (the same place always has the same land). */
fun landIdFor(spot: Spot): String = "L_" + spot.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(120)

/** Lands around `start`: the engine's safe places, nearest first, one per name. */
fun empireLands(spots: List<Spot>, hazards: List<Hazard>, start: Point, difficulty: EmpireDifficulty = EmpireDifficulty.EASY): List<EmpireLand> =
    filterSpots(spots, FilterOptions(start, difficulty.radiusMeters, hazards, emptySet(), allowVisited = true))
        .usable
        .sortedBy { haversine(start, it) }
        .distinctBy { it.name.trim().lowercase().ifBlank { it.id } }
        .take(difficulty.maxLands)
        .map { EmpireLand(it, landIdFor(it), it.isReligious || it.type in EmpireRules.CLOSED_TYPES, haversine(start, it).toInt()) }

// ---- Days -----------------------------------------------------------------------------------

private const val DAY_MS = 86_400_000L
private const val HOUR_MS = 3_600_000L

/** "YYYY-MM-DD" of the Empire day (starts 06:00 local) that `nowMillis` falls in. */
fun empireDayKey(nowMillis: Long, tzOffsetMinutes: Int = EmpireRules.tzOffsetMinutes): String {
    val local = nowMillis + tzOffsetMinutes * 60_000L - EmpireRules.dayStartHour * HOUR_MS
    val (y, m, d) = civilFromDays(Math.floorDiv(local, DAY_MS))
    return "%04d-%02d-%02d".format(y, m, d)
}

/** 19:00 local on `dayKey`, in epoch millis. */
fun empireDayEndMillis(dayKey: String, tzOffsetMinutes: Int = EmpireRules.tzOffsetMinutes): Long {
    val (y, m, d) = dayKey.split("-").map { it.toInt() }
    return daysFromCivil(y, m, d) * DAY_MS + EmpireRules.dayEndHour * HOUR_MS - tzOffsetMinutes * 60_000L
}

// Howard Hinnant's civil calendar algorithms (no java.time: the app supports API 24).
private fun civilFromDays(z0: Long): Triple<Int, Int, Int> {
    val z = z0 + 719468
    val era = Math.floorDiv(z, 146097L)
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    return Triple(y, m, d)
}

private fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
    val y = (if (m <= 2) y0 - 1 else y0).toLong()
    val era = Math.floorDiv(y, 400L)
    val yoe = y - era * 400
    val mp = (if (m > 2) m - 3 else m + 9).toLong()
    val doy = (153 * mp + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097 + doe - 719468
}

// ---- Lands ----------------------------------------------------------------------------------

/** What the database says about a land (no names: only a private tag and a colour). */
data class LandState(val ownerTag: String, val color: String, val claimedAtMs: Long, val shieldUntilMs: Long, val dayKey: String)

enum class LandStatus { CLOSED, FREE, MINE, RIVAL }

fun landStatus(land: EmpireLand, state: LandState?, myTag: String): LandStatus = when {
    land.closed -> LandStatus.CLOSED
    state == null -> LandStatus.FREE
    state.ownerTag == myTag -> LandStatus.MINE
    else -> LandStatus.RIVAL
}

fun shieldLeftMinutes(state: LandState?, nowMillis: Long): Int =
    if (state == null) 0 else ((state.shieldUntilMs - nowMillis + 59_999) / 60_000).toInt().coerceAtLeast(0)

enum class ClaimBlock { CLOSED, NIGHT, ALREADY_YOURS, SHIELDED }

/** Why the flag can't go up here now (location is checked separately with [checkinBlock]). */
fun claimBlock(land: EmpireLand, state: LandState?, myTag: String, nowMillis: Long, curfew: Boolean): ClaimBlock? = when {
    land.closed -> ClaimBlock.CLOSED
    curfew -> ClaimBlock.NIGHT
    state != null && state.ownerTag == myTag -> ClaimBlock.ALREADY_YOURS
    state != null && state.shieldUntilMs > nowMillis -> ClaimBlock.SHIELDED
    else -> null
}

fun shieldUntilMillis(claimedAtMs: Long): Long = claimedAtMs + EmpireRules.shieldHours * HOUR_MS

/** A random private tag; others only ever see the colour made from it. */
fun newOwnerTag(rng: Random): String = (1..16).joinToString("") { "0123456789abcdef"[rng.nextInt(16)].toString() }

fun colorForTag(tag: String): String {
    val h = tag.fold(0) { a, c -> (a * 31 + c.code) and 0x7fffffff }
    return EmpireRules.COLORS[h % EmpireRules.COLORS.size]
}

/** The "royal challenge" for a land: an offline riddle, new every day. */
fun royalChallenge(land: EmpireLand, dayKey: String): Clue = templateClue(land.spot.type, land.spot.name, land.landId + "|" + dayKey)

// ---- Saga (ranks) ---------------------------------------------------------------------------

enum class EmpireRank(val hi: String, val en: String) {
    BAAGHI("बाग़ी", "Baaghi"),
    STRUGGLER("संघर्षी", "Struggler"),
    MALIK("मालिक", "Malik"),
    NAYAK("नायक", "Nayak"),
    RAJA("राजा / रानी", "Raja / Rani"),
    MAHARAJA("महाराजा", "Maharaja"),
    SAMRAT("सम्राट", "Samrat"),
}

/**
 * How far the player plays. A land keeps the difficulty it was won in; a capital plus 2 more
 * lands of the same difficulty, held at once, gives that difficulty's crown. Expand = Hard + 3 km.
 */
enum class EmpireDifficulty(val radiusMeters: Double, val maxLands: Int, val crown: EmpireRank) {
    EASY(500.0, 12, EmpireRank.NAYAK),
    MEDIUM(1000.0, 16, EmpireRank.RAJA),
    HARD(2000.0, 20, EmpireRank.MAHARAJA),
    EXPAND(5000.0, 24, EmpireRank.SAMRAT);

    companion object {
        fun fromWire(s: String?): EmpireDifficulty = entries.firstOrNull { it.name == s } ?: EASY
    }
}

/** One flag the player raised (private history). Old records have no difficulty: Easy. */
data class FlagRecord(
    val dayKey: String,
    val landId: String,
    val claimedAtMs: Long,
    val took: Boolean,
    val wholeDay: Boolean,
    val difficulty: EmpireDifficulty = EmpireDifficulty.EASY,
    val id: String = dayKey,
)

/** Firestore id of a claim: unique per change of hands, so the same land can be won again. */
fun flagIdFor(landId: String, claims: Long): String = landId + "_" + claims

data class EmpireProgress(
    /** Highest rank now: the chapters stay; a crown only while its capital + lands are held. */
    val rank: EmpireRank?,
    val done: Set<EmpireRank>,
    val capitalLandId: String?,
    /** Lands of the chosen difficulty held besides its capital. */
    val extraLands: Int,
    val next: EmpireRank?,
)

/**
 * Baaghi: first flag. Struggler: won back a land you had held before. Malik: a flag still yours
 * at 19:00 (that land is a capital). Crown of a difficulty (Nayak / Raja / Maharaja / Samrat):
 * a capital of that difficulty plus 2 more lands of it, all held now.
 */
fun empireProgress(
    history: List<FlagRecord>,
    heldNow: Set<String>,
    chosen: EmpireDifficulty = EmpireDifficulty.EASY,
): EmpireProgress {
    val latest = history.groupBy { it.landId }.mapValues { (_, v) -> v.maxBy { it.claimedAtMs } }
    val held = heldNow.mapNotNull { latest[it] }
    fun capitalOf(d: EmpireDifficulty) =
        held.filter { it.difficulty == d && it.wholeDay }.maxByOrNull { it.claimedAtMs }?.landId
    fun extraOf(d: EmpireDifficulty) =
        if (capitalOf(d) == null) 0 else held.count { it.difficulty == d } - 1
    val done = buildSet {
        if (history.isNotEmpty()) add(EmpireRank.BAAGHI)
        if (history.groupingBy { it.landId }.eachCount().values.any { it >= 2 }) add(EmpireRank.STRUGGLER)
        if (history.any { it.wholeDay }) add(EmpireRank.MALIK)
        EmpireDifficulty.entries.forEach { d -> if (extraOf(d) >= EmpireRules.nayakExtraLands) add(d.crown) }
    }
    val next = listOf(EmpireRank.BAAGHI, EmpireRank.STRUGGLER, EmpireRank.MALIK, chosen.crown).firstOrNull { it !in done }
    return EmpireProgress(
        rank = done.maxByOrNull { it.ordinal },
        done = done,
        capitalLandId = capitalOf(chosen) ?: held.filter { it.wholeDay }.maxByOrNull { it.claimedAtMs }?.landId,
        extraLands = extraOf(chosen),
        next = next,
    )
}

/** The rank that `after` reached and `before` didn't (for the Raj Tilak moment), or null. */
fun rankUp(before: EmpireProgress, after: EmpireProgress): EmpireRank? =
    (after.done - before.done).maxByOrNull { it.ordinal }

/** May this record be marked "whole day" now? Same claim still standing at/after 19:00. */
fun canMarkWholeDay(record: FlagRecord, state: LandState?, myTag: String, nowMillis: Long): Boolean =
    !record.wholeDay && state != null && state.ownerTag == myTag && state.claimedAtMs == record.claimedAtMs &&
        nowMillis >= empireDayEndMillis(record.dayKey)

/**
 * The place's name stays hidden until your flag is on it: the riddle is the game. Closed
 * places (no flags, no riddle) may show their name.
 */
fun landNameVisible(status: LandStatus): Boolean = status == LandStatus.MINE || status == LandStatus.CLOSED

// ---- Hunts build the empire (owner, 20 Nov 2026) --------------------------------------------

/** A Location-route check-in at a real, open place also raises the player's flag there. */
fun huntCheckinRaisesFlag(type: SpotType?, isChallenge: Boolean, route: HuntRoute): Boolean =
    route == HuntRoute.LOCATION && !isChallenge && type != null && !type.isReligious && type !in EmpireRules.CLOSED_TYPES

/** The land keeps the hunt's difficulty (old hunts without one count as Easy). */
fun empireDifficultyOf(d: com.gullyhunt.engine.Difficulty?): EmpireDifficulty = when (d) {
    com.gullyhunt.engine.Difficulty.MEDIUM -> EmpireDifficulty.MEDIUM
    com.gullyhunt.engine.Difficulty.HARD -> EmpireDifficulty.HARD
    com.gullyhunt.engine.Difficulty.EXPAND -> EmpireDifficulty.EXPAND
    else -> EmpireDifficulty.EASY
}
