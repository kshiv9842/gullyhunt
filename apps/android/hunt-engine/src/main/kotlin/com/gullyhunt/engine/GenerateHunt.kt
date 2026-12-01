package com.gullyhunt.engine

import kotlin.math.floor
import kotlin.math.roundToInt

private const val DAY_MS = 86_400_000L

internal data class LocalParts(val hour: Int, val minuteOfDay: Int, val date: String)

/** Local wall-clock time for a UTC instant and offset (no java.time: works on minSdk 24). */
internal fun localParts(nowMillis: Long, tzOffsetMinutes: Int): LocalParts {
    val local = nowMillis + tzOffsetMinutes * 60_000L
    val minuteOfDay = (Math.floorMod(local, DAY_MS) / 60_000L).toInt()
    return LocalParts(minuteOfDay / 60, minuteOfDay, civilDate(Math.floorDiv(local, DAY_MS)))
}

/** yyyy-MM-dd for days since 1970-01-01 (H. Hinnant's civil_from_days). */
private fun civilDate(daysSinceEpoch: Long): String {
    val z = daysSinceEpoch + 719_468
    val era = Math.floorDiv(z, 146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era * 400 + if (m <= 2) 1 else 0
    return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", y, m, d)
}

fun isCurfew(nowMillis: Long, tzOffsetMinutes: Int = Engine.defaultTzOffsetMinutes): Boolean {
    val hour = localParts(nowMillis, tzOffsetMinutes).hour
    return hour >= Engine.curfewStartHour || hour < Engine.curfewEndHour
}

/**
 * True when a hunt started at `now` and lasting `minutes` would not end
 * `curfewBufferMinutes` before curfew. Assumes `now` is outside curfew.
 */
fun endsAfterCurfew(nowMillis: Long, minutes: Int, tzOffsetMinutes: Int = Engine.defaultTzOffsetMinutes): Boolean {
    val minuteOfDay = localParts(nowMillis, tzOffsetMinutes).minuteOfDay
    return minuteOfDay + minutes + Engine.curfewBufferMinutes > Engine.curfewStartHour * 60
}

data class DailyCell(val id: String, val center: LatLng)

/** Daily Challenge: everyone in the same grid cell gets the same start and seed. */
fun dailyCell(p: Point): DailyCell {
    val size = Engine.dailyCellDegrees
    val i = floor(p.lat / size).toLong()
    val j = floor(p.lng / size).toLong()
    return DailyCell("${i}_$j", LatLng((i + 0.5) * size, (j + 0.5) * size))
}

private data class Attempt(
    val route: Route,
    val stats: FilterStats,
    val radius: Int,
    val relaxations: List<Relaxation>,
)

/**
 * Generates a hunt: filter → score → route → fallbacks → fill with challenges.
 * Pure function: no network, no clock. See docs/HUNT_ENGINE.md.
 */
fun generateHunt(req: HuntRequest): HuntResult {
    val now = req.nowMillis
    val tz = req.tzOffsetMinutes
    val preset = preset(req.difficulty)

    // Daily mode: same start + seed for the whole cell and day; personal history ignored.
    val isDaily = req.mode == HuntMode.DAILY
    val cell = if (isDaily) dailyCell(req.origin) else null
    val start = cell?.center ?: req.origin
    val seedUsed = if (cell != null) {
        "daily:${cell.id}:${req.difficulty.name.lowercase()}:${localParts(now, tz).date}"
    } else {
        req.seed ?: now.toString()
    }
    val visited = if (isDaily) emptySet() else req.visitedSpotIds
    // Daily = objects only (Config): no places, so every stop is a photo challenge.
    val candidates = if (isDaily && Engine.dailyObjectsOnly) emptyList() else req.spots

    val failed = { reason: FailReason ->
        HuntResult(
            ok = false, reason = reason, start = start, radiusUsedMeters = preset.radiusMeters,
            filterStats = FilterStats(total = req.spots.size), seedUsed = seedUsed,
        )
    }
    if (!start.lat.isFinite() || !start.lng.isFinite()) return failed(FailReason.NO_LOCATION)
    if (req.enforceCurfew && isCurfew(now, tz)) return failed(FailReason.CURFEW)

    val rng = createRng(seedUsed)
    // Daily mode: everyone must get the same hunt, so the crowd is ignored there.
    val crowd = if (isDaily) emptyMap() else req.crowdBySpot
    val scores = candidates.associate { it.id to baseScore(it, now, visited, crowd[it.id] ?: 0) }

    fun tryOnce(radius: Int, allowVisited: Boolean, minLeg: Double, relaxations: List<Relaxation>): Attempt {
        val (usable, stats) = filterSpots(
            candidates, FilterOptions(start, radius.toDouble(), req.hazards, visited, allowVisited),
        )
        val route = buildRoute(
            RouteOptions(
                start, usable, scores, preset.stops, radius.toDouble(),
                limitsFor(radius.toDouble(), minLeg, preset.maxLoopMeters.toDouble()), rng,
            ),
        )
        return Attempt(route, stats, radius, relaxations)
    }

    // Fallback ladder (docs/HUNT_ENGINE.md, "Spot na milein to"). Stop at the first full route.
    val ladder = ArrayList<() -> Attempt>()
    preset.radiusSteps.forEachIndexed { idx, r ->
        ladder.add { tryOnce(r, false, Engine.minLegMeters, if (idx == 0) emptyList() else listOf(Relaxation.EXPANDED_RADIUS)) }
    }
    val maxR = preset.radiusSteps.last()
    val widened = if (maxR > preset.radiusMeters) listOf(Relaxation.EXPANDED_RADIUS) else emptyList()
    ladder.add { tryOnce(maxR, true, Engine.minLegMeters, widened + Relaxation.ALLOWED_VISITED_SPOTS) }
    ladder.add {
        tryOnce(maxR, true, Engine.relaxedMinLegMeters, widened + Relaxation.ALLOWED_VISITED_SPOTS + Relaxation.RELAXED_MIN_LEG)
    }

    var best: Attempt? = null
    for (step in ladder) {
        val attempt = step()
        if (best == null || attempt.route.spots.size > best.route.spots.size) best = attempt
        if (attempt.route.spots.size >= preset.stops) break
    }
    val chosen = best!!
    val spots = chosen.route.spots
    val relaxations = chosen.relaxations.toMutableList()

    // Step E: fill missing stops with location-free photo challenges.
    val missing = preset.stops - spots.size
    val done = if (isDaily) emptySet() else req.doneChallengeIds
    val challenges = pickChallenges(missing, rng, spots.map { it.type }.toSet(), done, req.extraChallenges)
    if (challenges.isNotEmpty()) relaxations.add(Relaxation.FILLED_WITH_CHALLENGES)

    // Interleave challenges between real spots so the hunt keeps moving.
    val stops = ArrayList<HuntStop>()
    var prev: Point = start
    var c = 0
    for (spot in spots) {
        stops.add(HuntStop.SpotStop(stops.size + 1, spot, haversine(prev, spot).roundToInt()))
        prev = spot
        if (c < challenges.size) stops.add(HuntStop.ChallengeStop(stops.size + 1, challenges[c++]))
    }
    while (c < challenges.size) stops.add(HuntStop.ChallengeStop(stops.size + 1, challenges[c++]))

    val totalMeters = loopLength(start, spots).roundToInt()
    val estimatedMinutes = (totalMeters / Engine.walkingMetersPerMinute + stops.size * Engine.minutesPerStop).roundToInt()

    if (req.enforceCurfew && endsAfterCurfew(now, estimatedMinutes, tz)) {
        return failed(FailReason.ENDS_AFTER_CURFEW).copy(
            estimatedMinutes = estimatedMinutes, radiusUsedMeters = chosen.radius, filterStats = chosen.stats,
        )
    }
    return HuntResult(
        ok = true,
        start = start,
        stops = stops,
        totalMeters = totalMeters,
        estimatedMinutes = estimatedMinutes,
        radiusUsedMeters = chosen.radius,
        relaxations = relaxations.distinct(),
        filterStats = chosen.stats,
        seedUsed = seedUsed,
    )
}
