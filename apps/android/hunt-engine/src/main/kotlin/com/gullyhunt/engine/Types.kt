package com.gullyhunt.engine

/** Anything with a WGS84 position in decimal degrees. */
interface Point {
    val lat: Double
    val lng: Double
}

data class LatLng(override val lat: Double, override val lng: Double) : Point

/** `wire` is the value stored in the database and shared with the TypeScript engine. */
enum class SpotType(val wire: String) {
    TEMPLE("temple"),
    MOSQUE("mosque"),
    CHURCH("church"),
    GURUDWARA("gurudwara"),
    SCHOOL("school"),
    HAND_PUMP("hand_pump"),
    WELL("well"),
    POND("pond"),
    SHOP("shop"),
    PANCHAYAT_BHAWAN("panchayat_bhawan"),
    TREE("tree"),
    STATUE("statue"),
    PLAYGROUND("playground"),
    WATER_TANK("water_tank"),
    BUS_STOP("bus_stop"),
    OTHER("other");

    val isReligious: Boolean get() = this == TEMPLE || this == MOSQUE || this == CHURCH || this == GURUDWARA

    companion object {
        fun fromWire(raw: String): SpotType = entries.firstOrNull { it.wire == raw } ?: OTHER
    }
}

/** Where a spot came from. */
enum class SpotSource { OSM, MAPPLS, GOOGLE, SPOT_BANK, CROWD }

/**
 * CANDIDATE = created from crowd photos, not yet confirmed (never used in hunts)
 * VERIFIED  = safe to use in hunts
 * REMOVED   = taken down (reports, admin)
 */
enum class SpotStatus { CANDIDATE, VERIFIED, REMOVED }

data class Spot(
    val id: String,
    val name: String,
    val type: SpotType,
    val source: SpotSource,
    val status: SpotStatus,
    override val lat: Double,
    override val lng: Double,
    /** Private home, courtyard, farm field etc. Never used in hunts. */
    val isPrivate: Boolean = false,
    /** Temples, mosques, churches, gurudwaras. See [Engine.requireReligiousApproval]. */
    val isReligious: Boolean = type.isReligious,
    val religiousApproved: Boolean = false,
    /** Number of open "unsafe" / "spot nahi hai" reports. */
    val openReports: Int = 0,
    /** Epoch millis of the last successful check-in by any player. */
    val lastCheckinAtMillis: Long? = null,
    /** Total successful check-ins by any player. */
    val checkinCount: Int = 0,
) : Point

enum class HazardKind { HIGHWAY, RAILWAY, WATER, OTHER }

/** A hazard the route must keep away from (highway, railway line, river bank…). */
data class Hazard(
    val id: String,
    val kind: HazardKind,
    /** Polyline (2+ points). A single point is treated as a point hazard. */
    val path: List<LatLng>,
)

enum class Difficulty { EASY, MEDIUM, HARD, EXPAND }
enum class HuntMode { SOLO, TEAM, DAILY }
enum class Language { HI, EN }

data class HuntRequest(
    /** Player (or team leader) location. Ignored for the grid origin in daily mode. */
    val origin: LatLng,
    val difficulty: Difficulty,
    val mode: HuntMode,
    /** Candidate spots near the player (the caller pre-fetches them). */
    val spots: List<Spot>,
    val hazards: List<Hazard> = emptyList(),
    /** Spot ids this player/team already completed. Avoided unless nothing else is left. */
    val visitedSpotIds: Set<String> = emptySet(),
    /** Challenge ids this player/team already did. Avoided unless nothing else is left. */
    val doneChallengeIds: Set<String> = emptySet(),
    /**
     * Regional challenge pack (written by admins only, never by players), added to the
     * built-in challenges. Must follow the same safety rules (public, outside, no animals).
     */
    val extraChallenges: List<GenericChallenge> = emptyList(),
    /**
     * Players sent to / checked in at each spot in the last [Engine.crowdWindowMinutes]
     * (keyed by spot id). Busy spots are picked less. Ignored in daily mode.
     */
    val crowdBySpot: Map<String, Int> = emptyMap(),
    /** Current time, epoch millis. Inject it: the engine never reads the clock itself. */
    val nowMillis: Long,
    /** Offset of the player's local time from UTC, in minutes. Defaults to IST (+330). */
    val tzOffsetMinutes: Int = Engine.defaultTzOffsetMinutes,
    /** Same seed + same input = same hunt. Ignored in daily mode. Defaults to [nowMillis]. */
    val seed: String? = null,
    val language: Language = Language.HI,
    /**
     * Curfew rule (no hunts 19:00–06:00, nor ones ending after 19:00). Only test builds may
     * pass false (owner's call, 17 Nov 2026: testers play at any hour before launch).
     */
    val enforceCurfew: Boolean = true,
)

data class GenericChallenge(
    val id: String,
    val hi: String,
    val en: String,
    /** Label the photo-verification model must detect, e.g. "blue_door". */
    val verifyLabel: String,
    /** Same thing as this spot type: skipped when the hunt already has such a spot. */
    val sameAsSpotType: SpotType? = null,
)

sealed interface HuntStop {
    val order: Int

    data class SpotStop(
        override val order: Int,
        val spot: Spot,
        /** Straight-line distance from the previous stop or origin. */
        val legMeters: Int,
    ) : HuntStop

    data class ChallengeStop(
        override val order: Int,
        val challenge: GenericChallenge,
    ) : HuntStop
}

enum class Relaxation { EXPANDED_RADIUS, ALLOWED_VISITED_SPOTS, RELAXED_MIN_LEG, FILLED_WITH_CHALLENGES }

data class FilterStats(
    val total: Int = 0,
    val notVerified: Int = 0,
    val private: Int = 0,
    val religiousUnapproved: Int = 0,
    val reported: Int = 0,
    val outOfRadius: Int = 0,
    val nearHazard: Int = 0,
    val visited: Int = 0,
    val usable: Int = 0,
)

enum class FailReason {
    CURFEW,
    /** The hunt would not finish before curfew; `estimatedMinutes` is still filled. */
    ENDS_AFTER_CURFEW,
    NO_LOCATION,
}

data class HuntResult(
    val ok: Boolean,
    /** Set when ok = false. */
    val reason: FailReason? = null,
    /** The point the loop starts and ends at (grid-cell centre in daily mode). */
    val start: LatLng,
    val stops: List<HuntStop> = emptyList(),
    /** Straight-line loop length: start → spots → start. Challenges add 0. */
    val totalMeters: Int = 0,
    /** Rough walking time including time spent at each stop. */
    val estimatedMinutes: Int = 0,
    val radiusUsedMeters: Int,
    val relaxations: List<Relaxation> = emptyList(),
    val filterStats: FilterStats,
    /** Seed actually used (useful for logs and replaying a hunt). */
    val seedUsed: String,
) {
    val spots: List<Spot> get() = stops.filterIsInstance<HuntStop.SpotStop>().map { it.spot }
}
