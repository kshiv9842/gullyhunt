import { haversine, type Hazard, type LatLng, type Spot } from "@gullyhunt/hunt-engine";
import { classifyHazard, classifySpot, isPrivateAccess } from "./classify.js";
import { OSM } from "./config.js";
import type { OsmElement, OsmPoint } from "./types.js";

const isNum = (x: unknown): x is number => typeof x === "number" && Number.isFinite(x);

function toLatLng(p: OsmPoint | null | undefined): LatLng | null {
  return p && isNum(p.lat) && isNum(p.lon) ? { lat: p.lat, lng: p.lon } : null;
}

/** Node position, or the centre Overpass computes for ways/relations (`out center`). */
export function elementPosition(el: OsmElement): LatLng | null {
  if (el.type === "node") return isNum(el.lat) && isNum(el.lon) ? { lat: el.lat, lng: el.lon } : null;
  return toLatLng(el.center);
}

export const osmId = (el: Pick<OsmElement, "type" | "id">) => `osm:${el.type}/${el.id}`;

/**
 * OSM element → engine Spot, or null when it is not a hunt spot.
 *
 * status = "verified": OSM features are public, mapped places. Players can still
 * report them ("spot nahi hai"), and 2+ reports hide them.
 * Religious places always start unapproved (manual approval, PRODUCT.md).
 */
export function elementToSpot(el: OsmElement): Spot | null {
  const tags = el.tags ?? {};
  const cls = classifySpot(tags);
  if (!cls) return null;
  const pos = elementPosition(el);
  if (!pos) return null;
  return {
    id: osmId(el),
    name: tags["name:hi"] ?? tags.name ?? tags["name:en"] ?? "",
    type: cls.type,
    source: "osm",
    status: "verified",
    isPrivate: isPrivateAccess(tags),
    isReligious: cls.isReligious,
    religiousApproved: false,
    ...pos,
  };
}

function toPath(geometry: Array<OsmPoint | null> | undefined): LatLng[] {
  return (geometry ?? []).map(toLatLng).filter((p): p is LatLng => p !== null);
}

/** OSM way/relation → hazards (a relation gives one hazard per member line). */
export function elementToHazards(el: OsmElement): Hazard[] {
  const kind = classifyHazard(el.tags ?? {});
  if (!kind) return [];
  if (el.type === "way") {
    const path = toPath(el.geometry);
    return path.length > 0 ? [{ id: osmId(el), kind, path }] : [];
  }
  if (el.type === "relation") {
    return (el.members ?? []).flatMap((m, i) => {
      const path = toPath(m.geometry);
      return path.length > 0 ? [{ id: `${osmId(el)}#${i}`, kind, path }] : [];
    });
  }
  const p = elementPosition(el);
  return p ? [{ id: osmId(el), kind, path: [p] }] : [];
}

/** Named spots first, then nodes (exact position) over way/relation centres. */
function rank(s: Spot): number {
  return (s.name ? 0 : 2) + (s.id.startsWith("osm:node/") ? 0 : 1);
}

/**
 * The same place is often mapped twice (a temple node + its building outline).
 * Keeps one spot per type within `meters` when names match or one is unnamed.
 * Two differently named shops next to each other both stay.
 */
export function dedupeSpots(spots: readonly Spot[], meters: number = OSM.dedupeMeters): Spot[] {
  const sorted = spots
    .map((s, i) => ({ s, i }))
    .sort((a, b) => rank(a.s) - rank(b.s) || a.i - b.i)
    .map((x) => x.s);
  const kept: Spot[] = [];
  for (const s of sorted) {
    const dup = kept.some(
      (k) => k.type === s.type && (!k.name || !s.name || k.name === s.name) && haversine(k, s) < meters,
    );
    if (!dup) kept.push(s);
  }
  return kept;
}
