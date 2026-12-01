import { ENGINE } from "./config.js";
import { distanceToPath, haversine } from "./geo.js";
import type { FilterStats, Hazard, LatLng, Spot } from "./types.js";

export interface FilterOptions {
  start: LatLng;
  radiusMeters: number;
  hazards: Hazard[];
  visited: Set<string>;
  allowVisited: boolean;
  /** Defaults to ENGINE.requireReligiousApproval. */
  requireReligiousApproval?: boolean;
}

/**
 * Step B of the Hunt Engine: keeps only spots that are safe and allowed.
 * Every rejected spot is counted under the first rule it failed.
 */
export function filterSpots(spots: Spot[], opts: FilterOptions): { usable: Spot[]; stats: FilterStats } {
  const stats: FilterStats = {
    total: spots.length,
    notVerified: 0,
    private: 0,
    religiousUnapproved: 0,
    reported: 0,
    outOfRadius: 0,
    nearHazard: 0,
    visited: 0,
    usable: 0,
  };
  const usable: Spot[] = [];
  const needApproval = opts.requireReligiousApproval ?? ENGINE.requireReligiousApproval;

  for (const s of spots) {
    if (s.status !== "verified") { stats.notVerified++; continue; }
    if (s.isPrivate) { stats.private++; continue; }
    if (needApproval && s.isReligious && !s.religiousApproved) { stats.religiousUnapproved++; continue; }
    if ((s.openReports ?? 0) >= ENGINE.reportThreshold) { stats.reported++; continue; }
    if (haversine(opts.start, s) > opts.radiusMeters) { stats.outOfRadius++; continue; }
    if (opts.hazards.some((h) => distanceToPath(s, h.path) < ENGINE.hazardBufferMeters)) {
      stats.nearHazard++;
      continue;
    }
    if (!opts.allowVisited && opts.visited.has(s.id)) { stats.visited++; continue; }
    usable.push(s);
  }

  stats.usable = usable.length;
  return { usable, stats };
}
