import { ENGINE } from "./config.js";
import type { Spot } from "./types.js";

const DAY_MS = 86_400_000;

/**
 * Base attractiveness of a spot, independent of the route.
 * Route-dependent terms (type variety, loop shape) are added in route.ts.
 */
export function baseScore(spot: Spot, now: Date, visited: Set<string>, crowd = 0): number {
  let score = 1;

  // Crowd: spread players out; soft, so a thin village still gets its only spots.
  score -= Math.min(ENGINE.crowdPenaltyMax, Math.max(0, crowd) * ENGINE.crowdPenaltyPerPlayer);

  // Novelty: a spot this player has never done is worth more.
  if (visited.has(spot.id)) score -= 0.8;

  // Freshness: recently confirmed spots are reliable; stale ones may be gone.
  if (spot.lastCheckinAt) {
    const ageDays = (now.getTime() - Date.parse(spot.lastCheckinAt)) / DAY_MS;
    if (ageDays <= ENGINE.freshWithinDays) score += 0.3;
    else if (ageDays >= ENGINE.staleAfterDays) score -= 0.4;
  }

  // Popularity: small, capped bonus so new spots still get picked.
  score += Math.min(0.3, Math.log1p(spot.checkinCount ?? 0) * 0.08);

  // One open report is a warning sign (two hide the spot entirely).
  if ((spot.openReports ?? 0) === 1) score -= 0.3;

  return Math.max(0.05, score);
}
