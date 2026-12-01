package com.gullyhunt.engine

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_M = 6_371_000.0
private fun toRad(d: Double) = d * Math.PI / 180.0

/** Great-circle distance in meters. */
fun haversine(a: Point, b: Point): Double {
    val dLat = toRad(b.lat - a.lat)
    val dLng = toRad(b.lng - a.lng)
    val s1 = sin(dLat / 2)
    val s2 = sin(dLng / 2)
    val h = s1 * s1 + cos(toRad(a.lat)) * cos(toRad(b.lat)) * s2 * s2
    return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
}

/** Local flat plane (meters) around `ref`; fine for the few km a hunt covers. */
private fun toLocal(p: Point, ref: Point): Pair<Double, Double> {
    val x = toRad(p.lng - ref.lng) * EARTH_RADIUS_M * cos(toRad(ref.lat))
    val y = toRad(p.lat - ref.lat) * EARTH_RADIUS_M
    return x to y
}

/** Shortest distance in meters from `p` to segment `a`–`b`. */
fun distanceToSegment(p: Point, a: Point, b: Point): Double {
    val (px, py) = toLocal(p, a)
    val (bx, by) = toLocal(b, a)
    val len2 = bx * bx + by * by
    if (len2 == 0.0) return hypot(px, py)
    val t = max(0.0, min(1.0, (px * bx + py * by) / len2))
    return hypot(px - t * bx, py - t * by)
}

/** Shortest distance in meters from `p` to a polyline (or a single point). */
fun distanceToPath(p: Point, path: List<Point>): Double {
    if (path.isEmpty()) return Double.POSITIVE_INFINITY
    if (path.size == 1) return haversine(p, path[0])
    var best = Double.POSITIVE_INFINITY
    for (i in 0 until path.size - 1) best = min(best, distanceToSegment(p, path[i], path[i + 1]))
    return best
}

/** Total length of start → points… → start. */
fun loopLength(start: Point, points: List<Point>): Double {
    if (points.isEmpty()) return 0.0
    var total = haversine(start, points[0])
    for (i in 1 until points.size) total += haversine(points[i - 1], points[i])
    return total + haversine(points.last(), start)
}
