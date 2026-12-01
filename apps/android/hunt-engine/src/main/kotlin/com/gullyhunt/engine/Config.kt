package com.gullyhunt.engine

/** Change hunt rules here, never inline. Keep in sync with packages/hunt-engine/src/config.ts. */
data class DifficultyPreset(
    /** Max straight-line distance of any spot from the start. */
    val radiusMeters: Int,
    /** Number of stops in the hunt. */
    val stops: Int,
    /** Radii tried in order when not enough spots are found. */
    val radiusSteps: List<Int>,
    /**
     * Hard cap on the walking loop (start → spots → start), never relaxed by any
     * fallback. If real spots don't fit, photo challenges fill the hunt instead.
     */
    val maxLoopMeters: Int,
)

val DIFFICULTY: Map<Difficulty, DifficultyPreset> = mapOf(
    Difficulty.EASY to DifficultyPreset(2000, 4, listOf(2000, 3000, 5000), 5000),
    Difficulty.MEDIUM to DifficultyPreset(3500, 6, listOf(3500, 5000), 8000),
    Difficulty.HARD to DifficultyPreset(5000, 8, listOf(5000), 11000),
    // Owner, 20 Nov 2026: Expand = Hard + 3 km. 10 stops is the most a hunt document allows.
    Difficulty.EXPAND to DifficultyPreset(8000, 10, listOf(8000), 14000),
)

fun preset(d: Difficulty): DifficultyPreset = DIFFICULTY.getValue(d)

object Engine {
    /** Distance between two consecutive spots. */
    const val minLegMeters = 300.0
    const val maxLegMeters = 1000.0
    /** Used only after the RELAXED_MIN_LEG fallback. */
    const val relaxedMinLegMeters = 150.0
    /** First spot should not be on the player's doorstep. */
    const val firstLegMinMeters = 100.0
    /** Last spot must be this close to the start so the loop ends near home. */
    const val maxReturnMeters = 1500.0
    /** In thin areas the first leg and the walk back may stretch to this fraction of the radius. */
    const val farLegFactor = 0.6
    /**
     * TEMPORARY (owner's call, 17 Nov 2026): religious places are used without manual
     * approval because no admin approval screen exists yet. Set back to `true` before
     * public launch / once the admin moderation screen ships.
     */
    const val requireReligiousApproval = false
    /** Keep spots at least this far from highways, railway lines, water edges. */
    const val hazardBufferMeters = 60.0
    /** Open reports at or above this hide the spot from hunts. */
    const val reportThreshold = 2
    /** No hunts from this local hour… */
    const val curfewStartHour = 19
    /** …until this local hour. */
    const val curfewEndHour = 6
    /** A hunt must be expected to finish this many minutes before curfew starts. */
    const val curfewBufferMinutes = 15
    /** India (UTC+05:30). */
    const val defaultTzOffsetMinutes = 330
    /** Walking speed for the time estimate (4.5 km/h). */
    const val walkingMetersPerMinute = 75.0
    /** Time spent at each stop (reading clue, photo, verify). */
    const val minutesPerStop = 5
    /** Randomized route attempts; best one wins. */
    const val attempts = 60
    /**
     * Owner's call (18 Nov 2026): the Daily Challenge is object-based (photo challenges only,
     * same set for the whole cell); Solo and Team hunts are spot-based.
     */
    const val dailyObjectsOnly = true
    /** Daily challenge grid cell size in degrees (~5.5 km). */
    const val dailyCellDegrees = 0.05
    /** Window the caller should count `crowdBySpot` over. */
    const val crowdWindowMinutes = 30
    const val crowdPenaltyPerPlayer = 0.08
    const val crowdPenaltyMax = 0.8
    const val staleAfterDays = 180
    const val freshWithinDays = 90

    // --- Play rules (app side) ---
    /** Camera unlocks only this close to a spot. */
    const val checkinRadiusMeters = 100.0
    /** GPS fixes worse than this cannot unlock the camera. */
    const val checkinMaxAccuracyMeters = 50.0
}
