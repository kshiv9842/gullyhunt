package com.gullyhunt.play

import com.gullyhunt.engine.FilterOptions
import com.gullyhunt.engine.Hazard
import com.gullyhunt.engine.Point
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.filterSpots
import com.gullyhunt.engine.haversine

/**
 * "Make a hunt for a friend". The player chooses the stops, but only from places the Hunt
 * Engine's safety filter already accepted (verified, public, away from highways, water and
 * rail, not private homes) near them. The player writes the riddles; a riddle that names the
 * place is refused. The creator never earns points from a hunt they made.
 */
object FriendRules {
    const val radiusMeters = 1500.0
    const val minStops = 3
    const val maxStops = 5
    const val maxCandidates = 12
    const val riddleMaxChars = 200
    const val titleMaxChars = 40
}

/** Safe places near `start` the player may pick from, nearest first, one per name. */
fun friendCandidates(spots: List<Spot>, hazards: List<Hazard>, start: Point): List<Spot> =
    filterSpots(spots, FilterOptions(start, FriendRules.radiusMeters, hazards, emptySet(), allowVisited = true))
        .usable
        .sortedBy { haversine(start, it) }
        .distinctBy { it.name.trim().lowercase().ifBlank { it.id } }
        .take(FriendRules.maxCandidates)

enum class FriendRiddleProblem { EMPTY, TOO_LONG, NAMES_PLACE }

/** Why a player's riddle can't be used, or null when it's fine. */
fun friendRiddleProblem(riddle: String, placeName: String): FriendRiddleProblem? {
    val t = riddle.trim()
    return when {
        t.isEmpty() -> FriendRiddleProblem.EMPTY
        t.length > FriendRules.riddleMaxChars -> FriendRiddleProblem.TOO_LONG
        revealsName(t, placeName) -> FriendRiddleProblem.NAMES_PLACE
        else -> null
    }
}
