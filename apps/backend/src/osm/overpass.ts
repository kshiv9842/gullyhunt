import type { Hazard, LatLng, Spot } from "@gullyhunt/hunt-engine";
import { HAZARD_SELECTORS, SPOT_SELECTORS } from "./classify.js";
import { OSM } from "./config.js";
import { dedupeSpots, elementToHazards, elementToSpot } from "./convert.js";
import type { OsmElement } from "./types.js";

/** Just what we need from `fetch`, so tests can inject a fake. */
export type FetchLike = (
  url: string,
  init: { method: string; headers: Record<string, string>; body: string; signal?: AbortSignal },
) => Promise<{ ok: boolean; status: number; json(): Promise<unknown> }>;

export interface OverpassOptions {
  fetch?: FetchLike;
  /** Single endpoint to use (disables the fallback list). */
  endpoint?: string;
  retries?: number;
  /** Injected for tests; defaults to setTimeout. */
  sleep?: (ms: number) => Promise<void>;
}

/** Errors worth retrying: rate limit, gateway / server overload, timeouts. */
const RETRY_STATUS = new Set([429, 500, 502, 503, 504]);

class OverpassHttpError extends Error {
  constructor(readonly status: number) {
    super(`Overpass HTTP ${status}`);
  }
}

function around(selectors: readonly string[], c: LatLng, radiusMeters: number): string {
  const r = Math.round(radiusMeters);
  return selectors.map((s) => `${s}(around:${r},${c.lat},${c.lng});`).join("");
}

/** Overpass QL for every candidate spot within `radiusMeters` of `c`. */
export function spotQuery(c: LatLng, radiusMeters: number): string {
  return `[out:json][timeout:${OSM.timeoutSeconds}];(${around(SPOT_SELECTORS, c, radiusMeters)});out center tags;`;
}

/** Overpass QL for hazard lines/areas (with full geometry) within `radiusMeters` of `c`. */
export function hazardQuery(c: LatLng, radiusMeters: number): string {
  return `[out:json][timeout:${OSM.timeoutSeconds}];(${around(HAZARD_SELECTORS, c, radiusMeters)});out geom;`;
}

function hasElements(x: unknown): x is { elements: OsmElement[] } {
  return typeof x === "object" && x !== null && Array.isArray((x as { elements?: unknown }).elements);
}

async function runOnce(query: string, endpoint: string, doFetch: FetchLike): Promise<OsmElement[]> {
  const res = await doFetch(endpoint, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded", "User-Agent": OSM.userAgent },
    body: `data=${encodeURIComponent(query)}`,
    // Client-side cap a bit above the server timeout, so a stuck server can't hang us.
    signal: AbortSignal.timeout((OSM.timeoutSeconds + 15) * 1000),
  });
  if (!res.ok) throw new OverpassHttpError(res.status);
  const json: unknown = await res.json();
  if (!hasElements(json)) throw new Error("Overpass: response has no elements array");
  return json.elements;
}

/**
 * Runs one Overpass query and returns its elements. On 429/5xx or a network
 * error it waits and retries, rotating through the fallback servers.
 */
export async function runOverpass(query: string, opts: OverpassOptions = {}): Promise<OsmElement[]> {
  const doFetch: FetchLike = opts.fetch ?? fetch;
  const sleep = opts.sleep ?? ((ms: number) => new Promise<void>((r) => setTimeout(r, ms)));
  const endpoints = opts.endpoint ? [opts.endpoint] : [OSM.overpassEndpoint, ...OSM.overpassFallbackEndpoints];
  const retries = opts.retries ?? OSM.overpassRetries;

  let lastError: unknown;
  for (let attempt = 0; attempt <= retries; attempt++) {
    if (attempt > 0) await sleep(attempt * OSM.overpassRetryDelayMs);
    try {
      return await runOnce(query, endpoints[attempt % endpoints.length]!, doFetch);
    } catch (err) {
      lastError = err;
      // TypeError = network failure in fetch; TimeoutError = our AbortSignal fired.
      const retryable =
        err instanceof OverpassHttpError
          ? RETRY_STATUS.has(err.status)
          : err instanceof TypeError || (err instanceof Error && err.name === "TimeoutError");
      if (!retryable) throw err;
    }
  }
  throw lastError;
}

export interface AreaStats {
  /** Raw spot elements Overpass returned. */
  osmElements: number;
  /** Elements that mapped to a spot, before de-duplication. */
  mapped: number;
  spots: number;
  hazards: number;
}

export interface AreaData {
  spots: Spot[];
  hazards: Hazard[];
  stats: AreaStats;
}

/**
 * Fetches real spots and hazards around a player from OpenStreetMap,
 * in the Hunt Engine's shapes. Feed the result straight into `generateHunt`.
 */
export async function fetchArea(
  center: LatLng,
  radiusMeters: number = OSM.defaultRadiusMeters,
  opts: OverpassOptions = {},
): Promise<AreaData> {
  if (!Number.isFinite(center.lat) || !Number.isFinite(center.lng) || Math.abs(center.lat) > 90 || Math.abs(center.lng) > 180) {
    throw new Error("fetchArea: invalid location");
  }
  if (!(radiusMeters > 0 && radiusMeters <= OSM.maxRadiusMeters)) {
    throw new Error(`fetchArea: radius must be 1..${OSM.maxRadiusMeters} m`);
  }

  // Sequential, not parallel: public Overpass servers rate-limit per client.
  const spotEls = await runOverpass(spotQuery(center, radiusMeters), opts);
  const hazardEls = await runOverpass(hazardQuery(center, radiusMeters + OSM.hazardExtraMeters), opts);

  const mapped = spotEls.map(elementToSpot).filter((s): s is Spot => s !== null);
  const spots = dedupeSpots(mapped);
  const hazards = hazardEls.flatMap(elementToHazards);

  return {
    spots,
    hazards,
    stats: { osmElements: spotEls.length, mapped: mapped.length, spots: spots.length, hazards: hazards.length },
  };
}
