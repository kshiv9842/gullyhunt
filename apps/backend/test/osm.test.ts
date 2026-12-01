// All OSM elements here are synthetic (made-up ids, names and coordinates).
import { describe, expect, it } from "vitest";
import { generateHunt, haversine, type LatLng } from "@gullyhunt/hunt-engine";
import {
  classifyHazard,
  classifySpot,
  dedupeSpots,
  elementToHazards,
  elementToSpot,
  fetchArea,
  runOverpass,
  spotQuery,
  type FetchLike,
  type OsmElement,
} from "../src/osm/index.js";

const ORIGIN: LatLng = { lat: 26.45, lng: 80.33 };
const MORNING = new Date("2026-11-17T04:30:00Z"); // 10:00 IST

function offset(p: LatLng, dx: number, dy: number): LatLng {
  return { lat: p.lat + dy / 111_320, lng: p.lng + dx / (111_320 * Math.cos((p.lat * Math.PI) / 180)) };
}
const node = (id: number, p: LatLng, tags: Record<string, string>): OsmElement => ({
  type: "node", id, lat: p.lat, lon: p.lng, tags,
});

describe("classifySpot", () => {
  it("maps places of worship by religion and marks them religious", () => {
    expect(classifySpot({ amenity: "place_of_worship", religion: "hindu" })).toEqual({ type: "temple", isReligious: true });
    expect(classifySpot({ amenity: "place_of_worship", religion: "muslim" })?.type).toBe("mosque");
    expect(classifySpot({ amenity: "place_of_worship", religion: "sikh" })?.type).toBe("gurudwara");
    expect(classifySpot({ amenity: "place_of_worship" })).toEqual({ type: "other", isReligious: true });
  });

  it("tells hand pumps from wells", () => {
    expect(classifySpot({ man_made: "water_well", pump: "manual" })?.type).toBe("hand_pump");
    expect(classifySpot({ man_made: "water_well" })?.type).toBe("well");
  });

  it("maps village landmarks", () => {
    expect(classifySpot({ amenity: "school", name: "Test Vidyalaya" })?.type).toBe("school");
    expect(classifySpot({ amenity: "townhall" })?.type).toBe("panchayat_bhawan");
    expect(classifySpot({ highway: "bus_stop" })?.type).toBe("bus_stop");
    expect(classifySpot({ man_made: "water_tower", name: "Test Tanki" })?.type).toBe("water_tank");
    expect(classifySpot({ leisure: "playground" })?.type).toBe("playground");
    expect(classifySpot({ historic: "memorial", memorial: "statue" })?.type).toBe("statue");
  });

  it("skips things a clue cannot point at, or that are gone", () => {
    expect(classifySpot({ shop: "general" })).toBeNull(); // unnamed shop
    expect(classifySpot({ shop: "general", name: "Test Kirana" })?.type).toBe("shop");
    expect(classifySpot({ natural: "tree" })).toBeNull(); // unnamed tree
    expect(classifySpot({ natural: "tree", name: "Test Bargad" })?.type).toBe("tree");
    expect(classifySpot({ natural: "water", water: "pond" })).toBeNull(); // water = hazard
    expect(classifySpot({ amenity: "school" })).toBeNull(); // unnamed school
    expect(classifySpot({ man_made: "water_tower" })).toBeNull(); // unnamed tank
    expect(classifySpot({ amenity: "school", name: "Old School", disused: "yes" })).toBeNull();
    expect(classifySpot({ highway: "residential" })).toBeNull();
  });
});

describe("elementToSpot", () => {
  it("builds an engine Spot from a node", () => {
    const s = elementToSpot(node(101, ORIGIN, { man_made: "water_well", pump: "manual", name: "Test Nal" }));
    expect(s).toEqual({
      id: "osm:node/101", name: "Test Nal", type: "hand_pump", source: "osm", status: "verified",
      isPrivate: false, isReligious: false, religiousApproved: false, lat: ORIGIN.lat, lng: ORIGIN.lng,
    });
  });

  it("uses the way centre, prefers the Hindi name, never auto-approves religious places", () => {
    const s = elementToSpot({
      type: "way", id: 202, center: { lat: 26.46, lon: 80.34 },
      tags: { amenity: "place_of_worship", religion: "hindu", name: "Test Mandir", "name:hi": "टेस्ट मंदिर" },
    });
    expect(s?.id).toBe("osm:way/202");
    expect(s?.name).toBe("टेस्ट मंदिर");
    expect(s).toMatchObject({ lat: 26.46, lng: 80.34, isReligious: true, religiousApproved: false });
  });

  it("flags private access and drops elements without a position", () => {
    expect(elementToSpot(node(1, ORIGIN, { amenity: "school", name: "Test School", access: "private" }))?.isPrivate).toBe(true);
    expect(elementToSpot({ type: "way", id: 3, tags: { amenity: "school" } })).toBeNull();
  });
});

describe("hazards", () => {
  it("classifies dangerous roads, rail and water only", () => {
    expect(classifyHazard({ highway: "primary" })).toBe("highway");
    expect(classifyHazard({ highway: "trunk_link" })).toBe("highway");
    expect(classifyHazard({ highway: "residential" })).toBeNull();
    expect(classifyHazard({ railway: "rail" })).toBe("railway");
    expect(classifyHazard({ railway: "abandoned" })).toBeNull();
    expect(classifyHazard({ natural: "water", water: "pond" })).toBe("water");
    expect(classifyHazard({ waterway: "canal" })).toBe("water");
  });

  it("turns ways into one path and relations into one path per member", () => {
    const way = elementToHazards({
      type: "way", id: 5, tags: { highway: "primary" },
      geometry: [{ lat: 26.4, lon: 80.3 }, null, { lat: 26.41, lon: 80.3 }],
    });
    expect(way).toEqual([{ id: "osm:way/5", kind: "highway", path: [{ lat: 26.4, lng: 80.3 }, { lat: 26.41, lng: 80.3 }] }]);
    const rel = elementToHazards({
      type: "relation", id: 6, tags: { natural: "water" },
      members: [
        { type: "way", role: "outer", geometry: [{ lat: 26.4, lon: 80.3 }, { lat: 26.4, lon: 80.31 }] },
        { type: "way", role: "outer", geometry: [] },
        { type: "way", role: "inner", geometry: [{ lat: 26.401, lon: 80.301 }, { lat: 26.401, lon: 80.302 }] },
      ],
    });
    expect(rel.map((h) => h.id)).toEqual(["osm:relation/6#0", "osm:relation/6#2"]);
  });
});

describe("dedupeSpots", () => {
  it("merges a temple node and its building, keeps two different shops side by side", () => {
    const spots = [
      elementToSpot({ type: "way", id: 1, center: { lat: ORIGIN.lat, lon: ORIGIN.lng }, tags: { amenity: "place_of_worship", religion: "hindu" } })!,
      elementToSpot(node(2, offset(ORIGIN, 10, 0), { amenity: "place_of_worship", religion: "hindu", name: "Test Mandir" }))!,
      elementToSpot(node(3, offset(ORIGIN, 200, 0), { shop: "general", name: "Shop A" }))!,
      elementToSpot(node(4, offset(ORIGIN, 205, 0), { shop: "general", name: "Shop B" }))!,
    ];
    const out = dedupeSpots(spots);
    expect(out.map((s) => s.id).sort()).toEqual(["osm:node/2", "osm:node/3", "osm:node/4"]);
  });
});

describe("Overpass", () => {
  it("builds an around() query for the player's location", () => {
    const q = spotQuery(ORIGIN, 6000);
    expect(q).toContain("[out:json]");
    expect(q).toContain(`(around:6000,${ORIGIN.lat},${ORIGIN.lng})`);
    expect(q).toContain('"amenity"="school"');
    expect(q).toContain("out center tags;");
  });

  it("throws on HTTP errors once retries run out (e.g. rate limit)", async () => {
    let calls = 0;
    const fake: FetchLike = async () => { calls++; return { ok: false, status: 429, json: async () => ({}) }; };
    await expect(runOverpass("x", { fetch: fake, retries: 2, sleep: async () => {} })).rejects.toThrow("429");
    expect(calls).toBe(3);
  });

  it("retries a busy server on the fallback endpoint and succeeds", async () => {
    const urls: string[] = [];
    const fake: FetchLike = async (url) => {
      urls.push(url);
      return urls.length === 1
        ? { ok: false, status: 502, json: async () => ({}) }
        : { ok: true, status: 200, json: async () => ({ elements: [node(1, ORIGIN, { amenity: "school" })] }) };
    };
    const els = await runOverpass("x", { fetch: fake, sleep: async () => {} });
    expect(els).toHaveLength(1);
    expect(urls).toHaveLength(2);
    expect(urls[1]).not.toBe(urls[0]);
  });

  it("does not retry a bad query (400)", async () => {
    let calls = 0;
    const fake: FetchLike = async () => { calls++; return { ok: false, status: 400, json: async () => ({}) }; };
    await expect(runOverpass("x", { fetch: fake, sleep: async () => {} })).rejects.toThrow("400");
    expect(calls).toBe(1);
  });

  it("rejects bad locations and oversized areas before calling the network", async () => {
    let calls = 0;
    const fake: FetchLike = async () => { calls++; return { ok: true, status: 200, json: async () => ({ elements: [] }) }; };
    await expect(fetchArea({ lat: Number.NaN, lng: 80 }, 6000, { fetch: fake })).rejects.toThrow("location");
    await expect(fetchArea(ORIGIN, 50_000, { fetch: fake })).rejects.toThrow("radius");
    expect(calls).toBe(0);
  });

  it("end to end: fake Overpass → spots + hazards → a safe hunt", async () => {
    // A ring of synthetic village spots ~1 km out, plus one hand pump right next to a highway.
    const types: Array<Record<string, string>> = [
      { amenity: "school" }, { man_made: "water_well", pump: "manual" }, { man_made: "water_well" },
      { amenity: "townhall" }, { highway: "bus_stop" }, { leisure: "playground" },
    ];
    const spotEls: OsmElement[] = [];
    for (let i = 0; i < 24; i++) {
      const a = (i / 24) * 2 * Math.PI;
      const r = 600 + (i % 4) * 250;
      spotEls.push(node(1000 + i, offset(ORIGIN, r * Math.cos(a), r * Math.sin(a)), { ...types[i % types.length]!, name: `Test ${i}` }));
    }
    const nearRoad = offset(ORIGIN, 1500, 20);
    spotEls.push(node(9999, nearRoad, { man_made: "water_well", pump: "manual", name: "Road pump" }));
    const road = offset(ORIGIN, -3000, 0);
    const road2 = offset(ORIGIN, 3000, 0);
    const hazardEls: OsmElement[] = [
      { type: "way", id: 77, tags: { highway: "trunk" }, geometry: [
        { lat: nearRoad.lat + 0.0003, lon: road.lng }, { lat: nearRoad.lat + 0.0003, lon: road2.lng },
      ] },
    ];

    const queries: string[] = [];
    const fake: FetchLike = async (_url, init) => {
      queries.push(decodeURIComponent(init.body));
      const elements = queries.length === 1 ? spotEls : hazardEls;
      return { ok: true, status: 200, json: async () => ({ elements }) };
    };

    const area = await fetchArea(ORIGIN, 6000, { fetch: fake });
    expect(queries[0]).toContain("out center tags");
    expect(queries[1]).toContain("out geom");
    expect(area.spots).toHaveLength(25);
    expect(area.hazards).toHaveLength(1);

    const hunt = generateHunt({
      origin: ORIGIN, difficulty: "easy", mode: "solo", spots: area.spots, hazards: area.hazards,
      now: MORNING, seed: "osm-test",
    });
    expect(hunt.ok).toBe(true);
    const ids = hunt.stops.flatMap((s) => (s.kind === "spot" ? [s.spot.id] : []));
    expect(ids).toHaveLength(4);
    expect(ids).not.toContain("osm:node/9999");
    expect(hunt.filterStats.nearHazard).toBeGreaterThanOrEqual(1);
    for (const s of hunt.stops) if (s.kind === "spot") expect(haversine(ORIGIN, s.spot)).toBeLessThanOrEqual(2000);
  });
});
