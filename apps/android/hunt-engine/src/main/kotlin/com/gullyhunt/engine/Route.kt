package com.gullyhunt.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Distance rules for one route. */
data class RouteLimits(
    /** Between two consecutive spots. */
    val minLeg: Double,
    val maxLeg: Double,
    /** Start → first spot. */
    val firstLegMin: Double,
    val firstLegMax: Double,
    /** Last spot → start. */
    val maxReturn: Double,
    /** Whole loop start → spots → start. */
    val maxLoop: Double,
)

/**
 * Limits for a given radius; the first leg and the return stretch in thin, wide areas,
 * but the whole loop never exceeds `maxLoopMeters` (difficulty cap).
 */
fun limitsFor(radiusMeters: Double, minLegMeters: Double, maxLoopMeters: Double = Double.POSITIVE_INFINITY): RouteLimits {
    val far = radiusMeters * Engine.farLegFactor
    return RouteLimits(
        minLeg = minLegMeters,
        maxLeg = Engine.maxLegMeters,
        firstLegMin = Engine.firstLegMinMeters,
        firstLegMax = max(Engine.maxLegMeters, far),
        maxReturn = max(Engine.maxReturnMeters, far),
        maxLoop = maxLoopMeters,
    )
}

data class RouteOptions(
    val start: Point,
    val candidates: List<Spot>,
    /** Base score per spot id (from Score.kt). */
    val scores: Map<String, Double>,
    val stops: Int,
    val radiusMeters: Double,
    val limits: RouteLimits,
    val rng: Rng,
)

data class Route(val spots: List<Spot>, val fitness: Double)

/** Checks the hard distance rules for an ordered list of spots. */
fun isValidRoute(start: Point, spots: List<Spot>, limits: RouteLimits): Boolean {
    if (spots.isEmpty()) return true
    var prev: Point = start
    for ((i, s) in spots.withIndex()) {
        val d = haversine(prev, s)
        val min = if (i == 0) limits.firstLegMin else limits.minLeg
        val maxD = if (i == 0) limits.firstLegMax else limits.maxLeg
        if (d < min || d > maxD) return false
        prev = s
    }
    return haversine(prev, start) <= limits.maxReturn && loopLength(start, spots) <= limits.maxLoop
}

/** Where stop i should sit, as a distance from the start: out, peak, back → a loop, not a line. */
private fun targetDistance(i: Int, stops: Int, radius: Double): Double =
    radius * 0.55 * sin(PI * (i + 1) / (stops + 1))

private fun fitness(route: List<Spot>, opts: RouteOptions): Double {
    if (route.isEmpty()) return Double.NEGATIVE_INFINITY
    val scoreSum = route.sumOf { opts.scores[it.id] ?: 0.0 }
    val typeVariety = route.map { it.type }.toSet().size.toDouble() / route.size
    val length = loopLength(opts.start, route)
    val lengthBudget = (opts.stops + 1) * opts.limits.maxLeg
    val returnMeters = haversine(route.last(), opts.start)
    return route.size * 10 + // completeness dominates everything
        scoreSum +
        typeVariety * 1.5 -
        (length / lengthBudget) * 1.0 -
        (if (returnMeters > opts.limits.maxReturn) 5 else 0)
}

/** One randomized greedy walk from the start. */
private fun buildOnce(opts: RouteOptions): List<Spot> {
    val limits = opts.limits
    val route = ArrayList<Spot>()
    val used = HashSet<String>()
    val typeCount = HashMap<SpotType, Int>()
    var current: Point = opts.start
    var walked = 0.0

    for (i in 0 until opts.stops) {
        val isFirst = i == 0
        val isLast = i == opts.stops - 1
        val minLeg = if (isFirst) limits.firstLegMin else limits.minLeg
        val maxLeg = if (isFirst) limits.firstLegMax else limits.maxLeg
        val target = targetDistance(i, opts.stops, opts.radiusMeters)

        val options = ArrayList<Spot>()
        val weights = ArrayList<Double>()
        for (c in opts.candidates) {
            if (c.id in used) continue
            val leg = haversine(current, c)
            if (leg < minLeg || leg > maxLeg) continue
            val fromStart = haversine(opts.start, c)
            if (isLast && fromStart > limits.maxReturn) continue
            // Going there and straight home must still fit the difficulty's loop cap.
            if (walked + leg + fromStart > limits.maxLoop) continue

            val base = opts.scores[c.id] ?: 0.5
            val shape = -(abs(fromStart - target) / opts.radiusMeters) * 1.5
            val typePenalty = 0.6 * (typeCount[c.type] ?: 0)
            options.add(c)
            weights.add(exp(2 * (base + shape - typePenalty)))
        }
        if (options.isEmpty()) break

        val pick = options[weightedPick(weights, opts.rng)]
        route.add(pick)
        used.add(pick.id)
        typeCount[pick.type] = (typeCount[pick.type] ?: 0) + 1
        walked += haversine(current, pick)
        current = pick
    }
    // A route that ran out of candidates early never got the "last stop" check.
    // Drop trailing spots until the walk home is short enough; challenges fill the gap.
    while (route.isNotEmpty() && haversine(route.last(), opts.start) > limits.maxReturn) route.removeAt(route.lastIndex)
    return route
}

/** 2-opt: reverse sub-sequences while that shortens the loop and keeps every rule. */
private fun twoOpt(start: Point, route: List<Spot>, limits: RouteLimits): List<Spot> {
    var best = route
    var bestLen = loopLength(start, best)
    var improved = true
    while (improved) {
        improved = false
        for (i in 0 until best.size - 1) {
            for (j in i + 1 until best.size) {
                val next = best.subList(0, i) + best.subList(i, j + 1).reversed() + best.subList(j + 1, best.size)
                val len = loopLength(start, next)
                if (len + 1 < bestLen && isValidRoute(start, next, limits)) {
                    best = next
                    bestLen = len
                    improved = true
                }
            }
        }
    }
    return best
}

/**
 * Step C. Runs many randomized greedy walks, keeps the best, tidies its order with 2-opt.
 * May return fewer stops than asked; the caller then applies fallbacks.
 */
fun buildRoute(opts: RouteOptions): Route {
    var best = Route(emptyList(), Double.NEGATIVE_INFINITY)
    repeat(Engine.attempts) {
        val spots = buildOnce(opts)
        val f = fitness(spots, opts)
        if (f > best.fitness) best = Route(spots, f)
    }
    if (best.spots.size > 1 && isValidRoute(opts.start, best.spots, opts.limits)) {
        val tidied = twoOpt(opts.start, best.spots, opts.limits)
        best = Route(tidied, fitness(tidied, opts))
    }
    return best
}
