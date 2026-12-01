import type { Difficulty } from "./types.js";

export interface DifficultyPreset {
  /** Max straight-line distance of any spot from the start. */
  radiusMeters: number;
  /** Number of stops in the hunt. */
  stops: number;
  /** Radii tried in order when not enough spots are found. */
  radiusSteps: number[];
  /**
   * Hard cap on the walking loop (start → spots → start), never relaxed by any
   * fallback. If real spots don't fit, photo challenges fill the hunt instead,
   * so an "easy" hunt stays easy in thin areas.
   */
  maxLoopMeters: number;
}

export const DIFFICULTY: Record<Difficulty, DifficultyPreset> = {
  easy: { radiusMeters: 2000, stops: 4, radiusSteps: [2000, 3000, 5000], maxLoopMeters: 5000 },
  medium: { radiusMeters: 3500, stops: 6, radiusSteps: [3500, 5000], maxLoopMeters: 8000 },
  hard: { radiusMeters: 5000, stops: 8, radiusSteps: [5000], maxLoopMeters: 11000 },
  // Owner, 20 Nov 2026: Expand = Hard + 3 km. 10 stops is the most a hunt document allows.
  expand: { radiusMeters: 8000, stops: 10, radiusSteps: [8000], maxLoopMeters: 14000 },
};

export const ENGINE = {
  /** Distance between two consecutive spots. */
  minLegMeters: 300,
  maxLegMeters: 1000,
  /** Used only after the "relaxed_min_leg" fallback. */
  relaxedMinLegMeters: 150,
  /** First spot should not be on the player's doorstep. */
  firstLegMinMeters: 100,
  /** Last spot must be this close to the start so the loop ends near home. */
  maxReturnMeters: 1500,
  /**
   * In thin areas the nearest spot can be far. The first leg and the walk back
   * may stretch to this fraction of the radius (never below the limits above).
   */
  farLegFactor: 0.6,
  /**
   * TEMPORARY (owner's call, 17 Nov 2026): religious places are used in hunts
   * without manual approval, because no admin approval screen exists yet and in
   * many villages temples are most of the spots. PRODUCT.md still requires manual
   * approval: set this back to `true` before public launch / once the admin
   * moderation screen ships. The app should ask for photos from outside only.
   */
  requireReligiousApproval: false,
  /** Keep spots at least this far from highways, railway lines, water edges. */
  hazardBufferMeters: 60,
  /** Open reports at or above this hide the spot from hunts. */
  reportThreshold: 2,
  /** No hunts generated from this local hour… */
  curfewStartHour: 19,
  /** …until this local hour. */
  curfewEndHour: 6,
  /**
   * A hunt must be expected to finish this many minutes before curfew starts
   * (slow walkers, getting lost, the walk home).
   */
  curfewBufferMinutes: 15,
  /** Default time zone: India (UTC+05:30). */
  defaultTzOffsetMinutes: 330,
  /** Walking speed for the time estimate (4.5 km/h). */
  walkingMetersPerMinute: 75,
  /** Time spent at each stop (reading clue, photo, verify). */
  minutesPerStop: 5,
  /** Number of randomized route attempts; best one wins. */
  attempts: 60,
  /**
   * Owner's call (18 Nov 2026): the Daily Challenge is object-based (photo challenges only,
   * same set for the whole cell); Solo and Team hunts are spot-based.
   */
  dailyObjectsOnly: true,
  /** Daily challenge grid cell size in degrees (~5.5 km). */
  dailyCellDegrees: 0.05,
  /** Crowd window the caller should count `crowdBySpot` over. */
  crowdWindowMinutes: 30,
  /** Score penalty per player recently sent to a spot… */
  crowdPenaltyPerPlayer: 0.08,
  /** …capped here, so a busy spot is still used when it is the only one left. */
  crowdPenaltyMax: 0.8,
  /** Spot is "stale" (needs re-verification) after this many days without check-in. */
  staleAfterDays: 180,
  freshWithinDays: 90,
};
