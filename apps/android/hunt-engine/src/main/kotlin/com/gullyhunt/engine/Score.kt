package com.gullyhunt.engine

import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min

private const val DAY_MS = 86_400_000.0

/**
 * Base attractiveness of a spot, independent of the route.
 * Route-dependent terms (type variety, loop shape) are added in Route.kt.
 */
fun baseScore(spot: Spot, nowMillis: Long, visited: Set<String>, crowd: Int = 0): Double {
    var score = 1.0
    // Crowd: spread players out; soft, so a thin village still gets its only spots.
    score -= min(Engine.crowdPenaltyMax, max(0, crowd) * Engine.crowdPenaltyPerPlayer)
    // Novelty: a spot this player has never done is worth more.
    if (spot.id in visited) score -= 0.8
    // Freshness: recently confirmed spots are reliable; stale ones may be gone.
    spot.lastCheckinAtMillis?.let {
        val ageDays = (nowMillis - it) / DAY_MS
        if (ageDays <= Engine.freshWithinDays) score += 0.3
        else if (ageDays >= Engine.staleAfterDays) score -= 0.4
    }
    // Popularity: small, capped bonus so new spots still get picked.
    score += min(0.3, ln1p(spot.checkinCount.toDouble()) * 0.08)
    // One open report is a warning sign (two hide the spot entirely).
    if (spot.openReports == 1) score -= 0.3
    return max(0.05, score)
}
