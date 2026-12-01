import type { LatLng } from "./types.js";

const EARTH_RADIUS_M = 6_371_000;
const toRad = (d: number) => (d * Math.PI) / 180;

/** Great-circle distance in meters. */
export function haversine(a: LatLng, b: LatLng): number {
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2;
  return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
}

/**
 * Projects to a local flat plane (meters) around `ref`.
 * Accurate enough for the few-km distances a hunt covers.
 */
function toLocal(p: LatLng, ref: LatLng): { x: number; y: number } {
  const x = toRad(p.lng - ref.lng) * EARTH_RADIUS_M * Math.cos(toRad(ref.lat));
  const y = toRad(p.lat - ref.lat) * EARTH_RADIUS_M;
  return { x, y };
}

/** Shortest distance in meters from point `p` to segment `a`–`b`. */
export function distanceToSegment(p: LatLng, a: LatLng, b: LatLng): number {
  const P = toLocal(p, a);
  const B = toLocal(b, a);
  const len2 = B.x * B.x + B.y * B.y;
  if (len2 === 0) return Math.hypot(P.x, P.y);
  const t = Math.max(0, Math.min(1, (P.x * B.x + P.y * B.y) / len2));
  return Math.hypot(P.x - t * B.x, P.y - t * B.y);
}

/** Shortest distance in meters from `p` to a polyline (or a single point). */
export function distanceToPath(p: LatLng, path: LatLng[]): number {
  if (path.length === 0) return Infinity;
  if (path.length === 1) return haversine(p, path[0]!);
  let best = Infinity;
  for (let i = 0; i < path.length - 1; i++) {
    best = Math.min(best, distanceToSegment(p, path[i]!, path[i + 1]!));
  }
  return best;
}

/** Total length of start → points… → start. */
export function loopLength(start: LatLng, points: LatLng[]): number {
  if (points.length === 0) return 0;
  let total = haversine(start, points[0]!);
  for (let i = 1; i < points.length; i++) total += haversine(points[i - 1]!, points[i]!);
  return total + haversine(points[points.length - 1]!, start);
}
