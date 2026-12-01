package com.gullyhunt.engine

data class FilterOptions(
    val start: Point,
    val radiusMeters: Double,
    val hazards: List<Hazard>,
    val visited: Set<String>,
    val allowVisited: Boolean,
    val requireReligiousApproval: Boolean = Engine.requireReligiousApproval,
)

data class FilterOutput(val usable: List<Spot>, val stats: FilterStats)

/**
 * Step B of the Hunt Engine: keeps only spots that are safe and allowed.
 * Every rejected spot is counted under the first rule it failed.
 */
fun filterSpots(spots: List<Spot>, opts: FilterOptions): FilterOutput {
    var notVerified = 0; var private = 0; var religious = 0; var reported = 0
    var outOfRadius = 0; var nearHazard = 0; var visited = 0
    val usable = ArrayList<Spot>()
    for (s in spots) {
        when {
            s.status != SpotStatus.VERIFIED -> notVerified++
            s.isPrivate -> private++
            opts.requireReligiousApproval && s.isReligious && !s.religiousApproved -> religious++
            s.openReports >= Engine.reportThreshold -> reported++
            haversine(opts.start, s) > opts.radiusMeters -> outOfRadius++
            opts.hazards.any { distanceToPath(s, it.path) < Engine.hazardBufferMeters } -> nearHazard++
            !opts.allowVisited && s.id in opts.visited -> visited++
            else -> usable.add(s)
        }
    }
    return FilterOutput(
        usable,
        FilterStats(spots.size, notVerified, private, religious, reported, outOfRadius, nearHazard, visited, usable.size),
    )
}
