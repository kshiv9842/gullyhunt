import type { Hazard, SpotType } from "@gullyhunt/hunt-engine";
import { OSM } from "./config.js";
import type { OsmTags } from "./types.js";

export interface SpotClass {
  type: SpotType;
  isReligious: boolean;
}

const RELIGION_TYPE: Readonly<Record<string, SpotType>> = {
  hindu: "temple",
  muslim: "mosque",
  christian: "church",
  sikh: "gurudwara",
};

/** Feature no longer exists or is not in use. */
export function isGone(t: OsmTags): boolean {
  return t.disused === "yes" || t.abandoned === "yes" || t.demolished === "yes" || t.ruins === "yes";
}

/** Tagged as not open to the public. Imported with isPrivate so the engine never uses it. */
export function isPrivateAccess(t: OsmTags): boolean {
  return t.access === "private" || t.access === "no";
}

/**
 * Maps OSM tags to a GullyHunt spot type, or null when the feature is not a hunt spot.
 *
 * Deliberately NOT imported as spots:
 * - ponds / lakes (natural=water): open water is a hazard, not a place to walk up to;
 * - unnamed shops, trees, schools and water tanks: a clue cannot point at "some shop".
 */
export function classifySpot(t: OsmTags): SpotClass | null {
  if (isGone(t)) return null;

  if (t.amenity === "place_of_worship") {
    return { type: RELIGION_TYPE[t.religion ?? ""] ?? "other", isReligious: true };
  }
  if (t.historic === "wayside_shrine") {
    return { type: RELIGION_TYPE[t.religion ?? ""] ?? "other", isReligious: true };
  }
  if (t.amenity === "school" && t.name) return { type: "school", isReligious: false };
  if (t.man_made === "water_well") {
    return { type: t.pump === "manual" ? "hand_pump" : "well", isReligious: false };
  }
  if (t.amenity === "townhall") return { type: "panchayat_bhawan", isReligious: false };
  if (t.shop && t.shop !== "vacant" && t.name) return { type: "shop", isReligious: false };
  if (t.natural === "tree" && (t.name || t.denotation === "landmark" || t.denotation === "natural_monument")) {
    return { type: "tree", isReligious: false };
  }
  if (
    t.historic === "monument" ||
    (t.historic === "memorial" && t.memorial === "statue") ||
    (t.tourism === "artwork" && t.artwork_type === "statue")
  ) {
    return { type: "statue", isReligious: false };
  }
  if (t.leisure === "playground") return { type: "playground", isReligious: false };
  if (t.name && (t.man_made === "water_tower" || (t.man_made === "storage_tank" && t.content === "water"))) {
    return { type: "water_tank", isReligious: false };
  }
  if (t.highway === "bus_stop" || t.amenity === "bus_station") return { type: "bus_stop", isReligious: false };

  return null;
}

/** Overpass selectors matching everything classifySpot can accept. Keep in sync with it. */
export const SPOT_SELECTORS: readonly string[] = [
  'nwr["amenity"="place_of_worship"]',
  'node["historic"="wayside_shrine"]',
  'nwr["amenity"="school"]["name"]',
  'node["man_made"="water_well"]',
  'nwr["amenity"="townhall"]',
  'nwr["shop"]["name"]',
  'node["natural"="tree"]["name"]',
  'node["natural"="tree"]["denotation"~"^(landmark|natural_monument)$"]',
  'nwr["historic"~"^(monument|memorial)$"]',
  'nwr["tourism"="artwork"]["artwork_type"="statue"]',
  'nwr["leisure"="playground"]',
  'nwr["man_made"~"^(water_tower|storage_tank)$"]["name"]',
  'node["highway"="bus_stop"]',
  'nwr["amenity"="bus_station"]',
];

const anyOf = (xs: readonly string[]) => `^(${xs.join("|")})(_link)?$`;

/** Maps OSM tags to a hazard kind, or null when the feature is not a hazard. */
export function classifyHazard(t: OsmTags): Hazard["kind"] | null {
  if (t.highway && (OSM.hazardHighways as readonly string[]).some((h) => t.highway === h || t.highway === `${h}_link`)) {
    return "highway";
  }
  if (t.railway && (OSM.hazardRailways as readonly string[]).includes(t.railway)) return "railway";
  if (t.natural === "water") return "water";
  if (t.waterway && (OSM.hazardWaterways as readonly string[]).includes(t.waterway)) return "water";
  return null;
}

/** Overpass selectors matching everything classifyHazard can accept. */
export const HAZARD_SELECTORS: readonly string[] = [
  `way["highway"~"${anyOf(OSM.hazardHighways)}"]`,
  `way["railway"~"^(${OSM.hazardRailways.join("|")})$"]`,
  'way["natural"="water"]',
  'relation["natural"="water"]',
  `way["waterway"~"^(${OSM.hazardWaterways.join("|")})$"]`,
];
