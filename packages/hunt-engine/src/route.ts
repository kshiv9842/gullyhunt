import { ENGINE } from "./config.js";
import { haversine, loopLength } from "./geo.js";
import { weightedPick } from "./random.js";
import type { LatLng, Spot } from "./types.js";

/** Distance rules for one route. */
export interface RouteLimits {
  /** Between two consecutive spots. */
  minLeg: number;
  maxLeg: number;
  /** Start → first spot. */
  firstLegMin: number;
  firstLegMax: number;
  /** Last spot → start. */
  maxReturn: number;
  /** Whole loop start → spots → start. */
  maxLoop: number;
}

/**
 * Limits for a given radius; the first leg and the return stretch in thin, wide areas,
 * but the whole loop never exceeds `maxLoopMeters` (difficulty cap).
 */
export function limitsFor(radiusMeters: number, minLegMeters: number, maxLoopMeters = Infinity): RouteLimits {
  const far = radiusMeters * ENGINE.farLegFactor;
  return {
    minLeg: minLegMeters,
    maxLeg: ENGINE.maxLegMeters,
    firstLegMin: ENGINE.firstLegMinMeters,
    firstLegMax: Math.max(ENGINE.maxLegMeters, far),
    maxReturn: Math.max(ENGINE.maxReturnMeters, far),
    maxLoop: maxLoopMeters,
  };
}

export interface RouteOptions {
  start: LatLng;
  candidates: Spot[];
  /** Base score per spot id (from score.ts). */
  scores: Map<string, number>;
  stops: number;
  radiusMeters: number;
  limits: RouteLimits;
  rng: () => number;
}

export interface Route {
  spots: Spot[];
  /** Higher is better; only meaningful when comparing routes for the same request. */
  fitness: number;
}

/** Checks the hard distance rules for an ordered list of spots. */
export function isValidRoute(start: LatLng, spots: Spot[], limits: RouteLimits): boolean {
  if (spots.length === 0) return true;
  let prev: LatLng = start;
  for (let i = 0; i < spots.length; i++) {
    const d = haversine(prev, spots[i]!);
    const min = i === 0 ? limits.firstLegMin : limits.minLeg;
    const max = i === 0 ? limits.firstLegMax : limits.maxLeg;
    if (d < min || d > max) return false;
    prev = spots[i]!;
  }
  return haversine(prev, start) <= limits.maxReturn && loopLength(start, spots) <= limits.maxLoop;
}

/**
 * Where we would like stop i to sit, as a distance from the start:
 * the route walks out, peaks in the middle and comes back → a loop, not a line.
 */
function targetDistance(i: number, stops: number, radius: number): number {
  return radius * 0.55 * Math.sin((Math.PI * (i + 1)) / (stops + 1));
}

function fitness(route: Spot[], opts: RouteOptions): number {
  if (route.length === 0) return -Infinity;
  const scoreSum = route.reduce((s, sp) => s + (opts.scores.get(sp.id) ?? 0), 0);
  const typeVariety = new Set(route.map((s) => s.type)).size / route.length;
  const length = loopLength(opts.start, route);
  const lengthBudget = (opts.stops + 1) * opts.limits.maxLeg;
  const returnMeters = haversine(route[route.length - 1]!, opts.start);
  return (
    route.length * 10 + // completeness dominates everything
    scoreSum +
    typeVariety * 1.5 -
    (length / lengthBudget) * 1.0 -
    (returnMeters > opts.limits.maxReturn ? 5 : 0)
  );
}

/** One randomized greedy walk from the start. */
function buildOnce(opts: RouteOptions): Spot[] {
  const { limits } = opts;
  const route: Spot[] = [];
  const used = new Set<string>();
  const typeCount = new Map<string, number>();
  let current: LatLng = opts.start;
  /** Meters walked so far (start → … → current). */
  let walked = 0;

  for (let i = 0; i < opts.stops; i++) {
    const isFirst = i === 0;
    const isLast = i === opts.stops - 1;
    const minLeg = isFirst ? limits.firstLegMin : limits.minLeg;
    const maxLeg = isFirst ? limits.firstLegMax : limits.maxLeg;
    const target = targetDistance(i, opts.stops, opts.radiusMeters);

    const options: Spot[] = [];
    const weights: number[] = [];
    for (const c of opts.candidates) {
      if (used.has(c.id)) continue;
      const leg = haversine(current, c);
      if (leg < minLeg || leg > maxLeg) continue;
      const fromStart = haversine(opts.start, c);
      if (isLast && fromStart > limits.maxReturn) continue;
      // Going there and straight home must still fit the difficulty's loop cap.
      if (walked + leg + fromStart > limits.maxLoop) continue;

      const base = opts.scores.get(c.id) ?? 0.5;
      const shape = -(Math.abs(fromStart - target) / opts.radiusMeters) * 1.5;
      const typePenalty = 0.6 * (typeCount.get(c.type) ?? 0);
      options.push(c);
      weights.push(Math.exp(2 * (base + shape - typePenalty)));
    }
    if (options.length === 0) break;

    const pick = options[weightedPick(weights, opts.rng)]!;
    route.push(pick);
    used.add(pick.id);
    typeCount.set(pick.type, (typeCount.get(pick.type) ?? 0) + 1);
    walked += haversine(current, pick);
    current = pick;
  }
  // A route that ran out of candidates early never got the "last stop" check.
  // Drop trailing spots until the walk home is short enough; challenges fill the gap.
  while (route.length > 0 && haversine(route[route.length - 1]!, opts.start) > limits.maxReturn) {
    route.pop();
  }
  return route;
}

/** 2-opt: reverse sub-sequences while that shortens the loop and keeps every rule. */
function twoOpt(start: LatLng, route: Spot[], limits: RouteLimits): Spot[] {
  let best = route.slice();
  let bestLen = loopLength(start, best);
  let improved = true;
  while (improved) {
    improved = false;
    for (let i = 0; i < best.length - 1; i++) {
      for (let j = i + 1; j < best.length; j++) {
        const next = best.slice(0, i).concat(best.slice(i, j + 1).reverse(), best.slice(j + 1));
        const len = loopLength(start, next);
        if (len + 1 < bestLen && isValidRoute(start, next, limits)) {
          best = next;
          bestLen = len;
          improved = true;
        }
      }
    }
  }
  return best;
}

/**
 * Step C of the Hunt Engine. Runs many randomized greedy walks, keeps the best,
 * then tidies its order with 2-opt. May return fewer stops than asked when the
 * area does not have enough spots; the caller then applies fallbacks.
 */
export function buildRoute(opts: RouteOptions): Route {
  let best: Route = { spots: [], fitness: -Infinity };
  for (let a = 0; a < ENGINE.attempts; a++) {
    const spots = buildOnce(opts);
    const f = fitness(spots, opts);
    if (f > best.fitness) best = { spots, fitness: f };
  }
  if (best.spots.length > 1 && isValidRoute(opts.start, best.spots, opts.limits)) {
    const tidied = twoOpt(opts.start, best.spots, opts.limits);
    best = { spots: tidied, fitness: fitness(tidied, opts) };
  }
  return best;
}
