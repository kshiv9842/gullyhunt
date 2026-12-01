package com.gullyhunt.play

import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.HuntResult
import com.gullyhunt.engine.HuntStop
import com.gullyhunt.engine.Point
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.haversine
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Rules for playing a hunt (points, hints, proximity, check-in). Change them here, never inline.
 * Points are game points only: they never convert to money, coins or anything redeemable.
 */
object PlayRules {
    /** Hunts without a difficulty (before 20 Nov 2026), friend hunts. */
    const val spotPoints = 100L
    const val challengePoints = 50L
    /** Extra per stop in the Daily Challenge. */
    const val dailyBonus = 25L
    /** Added once, when every stop is done. */
    const val completionBonus = 100L
    /** Cost of hint level 1, 2, 3. Level 3 shows the spot on the map. */
    val hintCosts = listOf(25L, 25L, 50L)
    const val maxHintLevel = 3
    /** A stop is never worth less than this, however many hints were used. */
    const val minStopPoints = 25L
}

/** Owner, 20 Nov 2026: a real place is worth more the farther the hunt goes; same for both routes. */
fun spotPointsFor(d: Difficulty?): Long = when (d) {
    Difficulty.EASY -> 50L
    Difficulty.MEDIUM -> 75L
    Difficulty.HARD -> 100L
    Difficulty.EXPAND -> 150L
    null -> PlayRules.spotPoints
}

fun basePoints(kind: StopKind, d: Difficulty? = null): Long =
    if (kind == StopKind.SPOT) spotPointsFor(d) else PlayRules.challengePoints

/** Points a stop is worth after `hintLevel` hints (0..3). */
fun pointsAfterHints(base: Long, hintLevel: Int): Long {
    val spent = PlayRules.hintCosts.take(hintLevel.coerceIn(0, PlayRules.maxHintLevel)).sum()
    return (base - spent).coerceAtLeast(PlayRules.minStopPoints)
}

/** Garam-thanda meter: distance bands only, never the exact distance or spot. */
enum class Warmth(val maxMeters: Double, val hi: String, val en: String) {
    ON_FIRE(Engine.checkinRadiusMeters, "बस पहुँच गए! बिल्कुल पास हो", "You're right there!"),
    HOT(250.0, "बहुत पास हो", "Very close"),
    WARM(500.0, "सही रास्ते पर हो", "You're on the right track"),
    COOL(1000.0, "अभी दूर हो", "Still far"),
    COLD(Double.POSITIVE_INFINITY, "बहुत दूर हो", "Very far");

    companion object {
        fun of(distanceMeters: Double): Warmth = entries.first { distanceMeters <= it.maxMeters }
    }
}

/**
 * Rough distance shown with hints and when the camera is still locked, so a player standing at
 * a look-alike place (same kind, same first letter) sees at once that the real one is far.
 */
enum class DistanceBand(val maxMeters: Double, val hi: String, val en: String) {
    UNDER_100(100.0, "100 मीटर से कम", "under 100 m"),
    UNDER_250(250.0, "100–250 मीटर", "100–250 m"),
    UNDER_500(500.0, "250–500 मीटर", "250–500 m"),
    UNDER_1K(1000.0, "500 मीटर–1 किमी", "500 m–1 km"),
    UNDER_2K(2000.0, "1–2 किमी", "1–2 km"),
    FAR(Double.POSITIVE_INFINITY, "2 किमी से ज़्यादा", "over 2 km");

    companion object {
        fun of(distanceMeters: Double): DistanceBand = entries.first { distanceMeters <= it.maxMeters }
    }
}

enum class Direction(val hi: String, val en: String) {
    N("उत्तर", "north"), NE("उत्तर-पूर्व", "north-east"), E("पूर्व", "east"), SE("दक्षिण-पूर्व", "south-east"),
    S("दक्षिण", "south"), SW("दक्षिण-पश्चिम", "south-west"), W("पश्चिम", "west"), NW("उत्तर-पश्चिम", "north-west");

    companion object {
        /** Compass direction from `from` to `to` (8 sectors). */
        fun between(from: Point, to: Point): Direction {
            val lat1 = Math.toRadians(from.lat)
            val lat2 = Math.toRadians(to.lat)
            val dLng = Math.toRadians(to.lng - from.lng)
            val y = sin(dLng) * cos(lat2)
            val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
            val bearing = (Math.toDegrees(atan2(y, x)) + 360) % 360
            return entries[floor((bearing + 22.5) / 45).toInt() % 8]
        }
    }
}

/** MOCK_LOCATION: the fix came from a fake-GPS app (adversarial play needs this blocked). */
enum class CheckinBlock { NO_FIX, GPS_INACCURATE, TOO_FAR, CURFEW, MOCK_LOCATION }

/**
 * Whether the camera may open for a spot stop. Location-free challenge stops pass `target = null`.
 * Returns null when allowed, else why not.
 */
fun checkinBlock(player: Point?, accuracyMeters: Double?, target: Point?, curfew: Boolean, mockLocation: Boolean = false): CheckinBlock? {
    if (curfew) return CheckinBlock.CURFEW
    if (target == null) return null
    if (player == null || accuracyMeters == null) return CheckinBlock.NO_FIX
    if (mockLocation) return CheckinBlock.MOCK_LOCATION
    if (accuracyMeters > Engine.checkinMaxAccuracyMeters) return CheckinBlock.GPS_INACCURATE
    if (haversine(player, target) > Engine.checkinRadiusMeters) return CheckinBlock.TOO_FAR
    return null
}

enum class StopKind { SPOT, CHALLENGE }

/** One stop as the app stores it (no Firebase types here, so it stays testable). */
data class PlannedStop(
    val order: Int,
    val kind: StopKind,
    /** Spot id (e.g. "osm:node/123") or challenge id. */
    val sourceId: String,
    val name: String,
    val type: SpotType?,
    /** 0.0 for challenges (location-free). */
    val lat: Double,
    val lng: Double,
    /** What the photo model must see. */
    val verifyLabel: String,
    val points: Long,
)

/** Engine result → stops to store. */
fun planStops(result: HuntResult, difficulty: Difficulty? = null): List<PlannedStop> = result.stops.map { stop ->
    when (stop) {
        is HuntStop.SpotStop -> PlannedStop(
            order = stop.order, kind = StopKind.SPOT, sourceId = stop.spot.id, name = stop.spot.name,
            type = stop.spot.type, lat = stop.spot.lat, lng = stop.spot.lng,
            verifyLabel = stop.spot.type.wire, points = spotPointsFor(difficulty),
        )
        is HuntStop.ChallengeStop -> PlannedStop(
            order = stop.order, kind = StopKind.CHALLENGE, sourceId = stop.challenge.id, name = stop.challenge.en,
            type = null, lat = 0.0, lng = 0.0, verifyLabel = stop.challenge.verifyLabel, points = PlayRules.challengePoints,
        )
    }
}
