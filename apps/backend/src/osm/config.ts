/** OSM import settings. Change rules here, not inline. */
export const OSM = {
  overpassEndpoint: "https://overpass-api.de/api/interpreter",
  /** Tried in turn when the main server is busy or down. */
  overpassFallbackEndpoints: ["https://overpass.private.coffee/api/interpreter"],
  /** Extra tries per query after the first one, on 429/5xx or network errors. */
  overpassRetries: 3,
  /** Wait before retry n is n × this (1 s, 2 s, 3 s…). */
  overpassRetryDelayMs: 1000,
  /** Generic client name only; never put personal details here. */
  userAgent: "GullyHunt-osm-import/0.1",
  /** Overpass server-side timeout, seconds. */
  timeoutSeconds: 90,
  /**
   * Default fetch radius around the player. Covers the engine's largest
   * fallback radius (5 km) plus margin.
   */
  defaultRadiusMeters: 6000,
  /** Refuse bigger areas: keeps queries polite and fast. */
  maxRadiusMeters: 10000,
  /** Hazards are fetched this much further out than spots (≥ engine hazard buffer). */
  hazardExtraMeters: 200,
  /** Same type + same (or missing) name within this distance = one place. */
  dedupeMeters: 30,
  /** Road classes treated as dangerous traffic. Secondary included: often state highways in UP. */
  hazardHighways: ["motorway", "trunk", "primary", "secondary"],
  hazardRailways: ["rail", "light_rail", "narrow_gauge"],
  /** Flowing water treated as a hazard (plus every natural=water area: ponds, lakes, rivers). */
  hazardWaterways: ["river", "canal"],
} as const;
