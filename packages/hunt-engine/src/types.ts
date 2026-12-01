/** Latitude/longitude in decimal degrees (WGS84). */
export interface LatLng {
  lat: number;
  lng: number;
}

export type SpotType =
  | "temple"
  | "mosque"
  | "church"
  | "gurudwara"
  | "school"
  | "hand_pump"
  | "well"
  | "pond"
  | "shop"
  | "panchayat_bhawan"
  | "tree"
  | "statue"
  | "playground"
  | "water_tank"
  | "bus_stop"
  | "other";

/** Where a spot came from. */
export type SpotSource = "osm" | "spot_bank" | "crowd";

/**
 * candidate = created from crowd photos, not yet confirmed (never used in hunts)
 * verified  = safe to use in hunts
 * removed   = taken down (reports, admin)
 */
export type SpotStatus = "candidate" | "verified" | "removed";

export interface Spot extends LatLng {
  id: string;
  name: string;
  type: SpotType;
  source: SpotSource;
  status: SpotStatus;
  /** Private home, courtyard, farm field etc. Never used in hunts. */
  isPrivate?: boolean;
  /** Temples, mosques, churches, gurudwaras… need manual approval first. */
  isReligious?: boolean;
  religiousApproved?: boolean;
  /** Number of open "unsafe" / "spot nahi hai" reports. */
  openReports?: number;
  /** ISO timestamp of the last successful check-in by any player. */
  lastCheckinAt?: string;
  /** Total successful check-ins by any player. */
  checkinCount?: number;
}

/** A hazard the route must keep away from (highway, railway line, river bank…). */
export interface Hazard {
  id: string;
  kind: "highway" | "railway" | "water" | "other";
  /** Polyline (2+ points). A single point is treated as a point hazard. */
  path: LatLng[];
}

export type Difficulty = "easy" | "medium" | "hard" | "expand";
export type HuntMode = "solo" | "team" | "daily";
export type Language = "hi" | "en";

export interface HuntRequest {
  /** Player (or team leader) location. Ignored for the grid origin in daily mode. */
  origin: LatLng;
  difficulty: Difficulty;
  mode: HuntMode;
  /** Candidate spots near the player (the caller pre-fetches, e.g. a 6 km bbox query). */
  spots: Spot[];
  hazards?: Hazard[];
  /** Spot ids this player/team already completed. Avoided unless nothing else is left. */
  visitedSpotIds?: string[];
  /** Challenge ids this player/team already did. Avoided unless nothing else is left. */
  doneChallengeIds?: string[];
  /**
   * Regional challenge pack (written by admins only, never by players), added to the
   * built-in challenges. Must follow the same safety rules (public, outside, no animals).
   */
  extraChallenges?: GenericChallenge[];
  /**
   * Players sent to / checked in at each spot in the last `ENGINE.crowdWindowMinutes`
   * (caller computes, keyed by spot id). Busy spots are picked less, so 50 players
   * in one village don't all queue at the same temple. Ignored in daily mode.
   */
  crowdBySpot?: Record<string, number>;
  /** Current time. Defaults to `new Date()`. */
  now?: Date;
  /** Offset of the player's local time from UTC, in minutes. Defaults to IST (+330). */
  tzOffsetMinutes?: number;
  /** Any string/number. Same seed + same input = same hunt. Ignored in daily mode. */
  seed?: string | number;
  language?: Language;
  /**
   * Curfew rule (no hunts 19:00–06:00, nor ones ending after 19:00). Default true. Only test
   * builds may pass false (owner's call, 17 Nov 2026).
   */
  enforceCurfew?: boolean;
}

export interface GenericChallenge {
  id: string;
  hi: string;
  en: string;
  /** Label the photo-verification model must detect, e.g. "blue_door". */
  verifyLabel: string;
  /** Same thing as this spot type: skipped when the hunt already has such a spot. */
  sameAsSpotType?: SpotType;
}

export type HuntStop =
  | {
      kind: "spot";
      order: number;
      spot: Spot;
      /** Walking distance (straight line) from the previous stop or origin. */
      legMeters: number;
    }
  | {
      kind: "challenge";
      order: number;
      challenge: GenericChallenge;
    };

export type Relaxation =
  | "expanded_radius"
  | "allowed_visited_spots"
  | "relaxed_min_leg"
  | "filled_with_challenges";

export interface FilterStats {
  total: number;
  notVerified: number;
  private: number;
  religiousUnapproved: number;
  reported: number;
  outOfRadius: number;
  nearHazard: number;
  visited: number;
  usable: number;
}

export interface HuntResult {
  ok: boolean;
  /**
   * Set when ok = false.
   * ends_after_curfew: the hunt would not finish before curfew; `estimatedMinutes`
   * is still filled so the app can suggest an easier difficulty.
   */
  reason?: "curfew" | "ends_after_curfew" | "no_location";
  /** The point the loop starts and ends at (grid-cell centre in daily mode). */
  start: LatLng;
  stops: HuntStop[];
  /** Straight-line loop length: start → spots → start. Challenges add 0. */
  totalMeters: number;
  /** Rough walking time including time spent at each stop. */
  estimatedMinutes: number;
  radiusUsedMeters: number;
  relaxations: Relaxation[];
  filterStats: FilterStats;
  /** Seed actually used (useful for logs and replaying a hunt). */
  seedUsed: string;
}
