import { pickChallenges } from "./challenges.js";
import { DIFFICULTY, ENGINE } from "./config.js";
import { filterSpots } from "./filter.js";
import { haversine, loopLength } from "./geo.js";
import { createRng } from "./random.js";
import { buildRoute, limitsFor, type Route } from "./route.js";
import { baseScore } from "./score.js";
import type { FilterStats, HuntRequest, HuntResult, HuntStop, LatLng, Relaxation, Spot } from "./types.js";

/** Local wall-clock time for a UTC instant and offset. */
function localParts(now: Date, tzOffsetMinutes: number): { hour: number; minuteOfDay: number; date: string } {
  const local = new Date(now.getTime() + tzOffsetMinutes * 60_000);
  return {
    hour: local.getUTCHours(),
    minuteOfDay: local.getUTCHours() * 60 + local.getUTCMinutes(),
    date: local.toISOString().slice(0, 10),
  };
}

/**
 * True when a hunt started at `now` and lasting `minutes` would not end
 * `curfewBufferMinutes` before curfew. Assumes `now` is outside curfew.
 */
export function endsAfterCurfew(now: Date, minutes: number, tzOffsetMinutes = ENGINE.defaultTzOffsetMinutes): boolean {
  const { minuteOfDay } = localParts(now, tzOffsetMinutes);
  return minuteOfDay + minutes + ENGINE.curfewBufferMinutes > ENGINE.curfewStartHour * 60;
}

export function isCurfew(now: Date, tzOffsetMinutes = ENGINE.defaultTzOffsetMinutes): boolean {
  const { hour } = localParts(now, tzOffsetMinutes);
  return hour >= ENGINE.curfewStartHour || hour < ENGINE.curfewEndHour;
}

/** Daily Challenge: everyone in the same grid cell gets the same start and seed. */
export function dailyCell(p: LatLng): { id: string; center: LatLng } {
  const size = ENGINE.dailyCellDegrees;
  const i = Math.floor(p.lat / size);
  const j = Math.floor(p.lng / size);
  return { id: `${i}_${j}`, center: { lat: (i + 0.5) * size, lng: (j + 0.5) * size } };
}

interface Attempt {
  route: Route;
  stats: FilterStats;
  radius: number;
  minLeg: number;
  relaxations: Relaxation[];
}

/**
 * Generates a hunt: filter → score → route → fallbacks.
 * Pure function: no network, no clock unless `now` is omitted.
 * See docs/HUNT_ENGINE.md for the full algorithm.
 */
export function generateHunt(req: HuntRequest): HuntResult {
  const now = req.now ?? new Date();
  const tz = req.tzOffsetMinutes ?? ENGINE.defaultTzOffsetMinutes;
  const preset = DIFFICULTY[req.difficulty];
  const hazards = req.hazards ?? [];

  // Daily mode: same start + seed for the whole cell and day; personal history ignored for fairness.
  const isDaily = req.mode === "daily";
  const cell = isDaily ? dailyCell(req.origin) : null;
  const start = cell ? cell.center : req.origin;
  const seedUsed = cell
    ? `daily:${cell.id}:${req.difficulty}:${localParts(now, tz).date}`
    : String(req.seed ?? now.getTime());
  const visited = isDaily ? new Set<string>() : new Set(req.visitedSpotIds ?? []);
  // Daily = objects only (config): no places, so every stop is a photo challenge.
  const candidates = isDaily && ENGINE.dailyObjectsOnly ? [] : req.spots;

  const emptyStats: FilterStats = {
    total: req.spots.length, notVerified: 0, private: 0, religiousUnapproved: 0,
    reported: 0, outOfRadius: 0, nearHazard: 0, visited: 0, usable: 0,
  };
  const base = {
    start, stops: [] as HuntStop[], totalMeters: 0, estimatedMinutes: 0,
    radiusUsedMeters: preset.radiusMeters, relaxations: [] as Relaxation[],
    filterStats: emptyStats, seedUsed,
  };

  if (!Number.isFinite(start.lat) || !Number.isFinite(start.lng)) {
    return { ...base, ok: false, reason: "no_location" };
  }
  const enforceCurfew = req.enforceCurfew ?? true;
  if (enforceCurfew && isCurfew(now, tz)) {
    return { ...base, ok: false, reason: "curfew" };
  }

  const rng = createRng(seedUsed);
  const scores = new Map<string, number>();
  // Daily mode: everyone must get the same hunt, so the crowd is ignored there.
  const crowd = isDaily ? {} : (req.crowdBySpot ?? {});
  for (const s of candidates) scores.set(s.id, baseScore(s, now, visited, crowd[s.id] ?? 0));

  const tryOnce = (radius: number, allowVisited: boolean, minLeg: number, relaxations: Relaxation[]): Attempt => {
    const { usable, stats } = filterSpots(candidates, { start, radiusMeters: radius, hazards, visited, allowVisited });
    const route = buildRoute({
      start, candidates: usable, scores, stops: preset.stops,
      radiusMeters: radius, limits: limitsFor(radius, minLeg, preset.maxLoopMeters), rng,
    });
    return { route, stats, radius, minLeg, relaxations };
  };

  // Fallback ladder (docs/HUNT_ENGINE.md, "Spot na milein to"). Stop at the first full route.
  const ladder: Array<() => Attempt> = [];
  preset.radiusSteps.forEach((r, idx) => {
    ladder.push(() => tryOnce(r, false, ENGINE.minLegMeters, idx === 0 ? [] : ["expanded_radius"]));
  });
  const maxR = preset.radiusSteps[preset.radiusSteps.length - 1]!;
  const widened: Relaxation[] = maxR > preset.radiusMeters ? ["expanded_radius"] : [];
  ladder.push(() => tryOnce(maxR, true, ENGINE.minLegMeters, [...widened, "allowed_visited_spots"]));
  ladder.push(() =>
    tryOnce(maxR, true, ENGINE.relaxedMinLegMeters, [...widened, "allowed_visited_spots", "relaxed_min_leg"]),
  );

  let best: Attempt | null = null;
  for (const step of ladder) {
    const attempt = step();
    if (!best || attempt.route.spots.length > best.route.spots.length) best = attempt;
    if (attempt.route.spots.length >= preset.stops) break;
  }
  const chosen = best!;
  const spots: Spot[] = chosen.route.spots;
  const relaxations = [...chosen.relaxations];

  // Step E: fill missing stops with location-free photo challenges.
  const missing = preset.stops - spots.length;
  const doneChallenges = new Set(isDaily ? [] : (req.doneChallengeIds ?? []));
  const challenges = pickChallenges(
    missing,
    rng,
    new Set(spots.map((s) => s.type)),
    doneChallenges,
    req.extraChallenges ?? [],
  );
  if (challenges.length > 0) relaxations.push("filled_with_challenges");

  const stops: HuntStop[] = [];
  let prev: LatLng = start;
  let c = 0;
  for (const spot of spots) {
    stops.push({ kind: "spot", order: 0, spot, legMeters: Math.round(haversine(prev, spot)) });
    prev = spot;
    // Interleave challenges between real spots so the hunt keeps moving.
    if (c < challenges.length) stops.push({ kind: "challenge", order: 0, challenge: challenges[c++]! });
  }
  while (c < challenges.length) stops.push({ kind: "challenge", order: 0, challenge: challenges[c++]! });
  stops.forEach((s, i) => (s.order = i + 1));

  const totalMeters = Math.round(loopLength(start, spots));
  const estimatedMinutes = Math.round(totalMeters / ENGINE.walkingMetersPerMinute + stops.length * ENGINE.minutesPerStop);

  if (enforceCurfew && endsAfterCurfew(now, estimatedMinutes, tz)) {
    return {
      ...base,
      ok: false,
      reason: "ends_after_curfew",
      estimatedMinutes,
      radiusUsedMeters: chosen.radius,
      filterStats: chosen.stats,
    };
  }

  return {
    ok: true,
    start,
    stops,
    totalMeters,
    estimatedMinutes,
    radiusUsedMeters: chosen.radius,
    relaxations: Array.from(new Set(relaxations)),
    filterStats: chosen.stats,
    seedUsed,
  };
}
