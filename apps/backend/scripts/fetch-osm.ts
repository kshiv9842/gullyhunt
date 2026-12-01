/**
 * Fetch real spots + hazards around a location from OpenStreetMap and try a hunt on them.
 *
 *   npm run osm:fetch -- --lat 26.45 --lng 80.33
 *   npm run osm:fetch -- --lat 26.45 --lng 80.33 --radius 6000 --difficulty medium --out area.json
 *   npm run osm:fetch -- --lat 26.45 --lng 80.33 --now 2026-11-17T04:30:00Z   # pretend it is 10:00 IST
 *
 * Writing to Supabase comes later (needs `supabase start`); `--out` saves JSON for now.
 */
import { writeFile } from "node:fs/promises";
import { parseArgs } from "node:util";
import { generateHunt, type Difficulty } from "@gullyhunt/hunt-engine";
import { fetchArea, OSM } from "../src/osm/index.js";

const DIFFICULTIES: readonly Difficulty[] = ["easy", "medium", "hard"];

function fail(msg: string): never {
  console.error(msg);
  process.exit(1);
}

const { values } = parseArgs({
  options: {
    lat: { type: "string" },
    lng: { type: "string" },
    radius: { type: "string", default: String(OSM.defaultRadiusMeters) },
    difficulty: { type: "string", default: "easy" },
    out: { type: "string" },
    now: { type: "string" },
  },
});

const lat = Number(values.lat);
const lng = Number(values.lng);
const radius = Number(values.radius);
if (values.lat === undefined || values.lng === undefined || !Number.isFinite(lat) || !Number.isFinite(lng)) {
  fail("Usage: npm run osm:fetch -- --lat <lat> --lng <lng> [--radius m] [--difficulty easy|medium|hard] [--out file.json] [--now ISO]");
}
const difficulty = values.difficulty as Difficulty;
if (!DIFFICULTIES.includes(difficulty)) fail(`--difficulty must be one of ${DIFFICULTIES.join(", ")}`);
const now = values.now ? new Date(values.now) : new Date();
if (Number.isNaN(now.getTime())) fail("--now must be an ISO date, e.g. 2026-11-17T04:30:00Z");

const origin = { lat, lng };
console.log(`Fetching OSM data within ${radius} m of ${lat}, ${lng}…`);
const area = await fetchArea(origin, radius);

const count = <T>(xs: T[], key: (x: T) => string) =>
  xs.reduce<Record<string, number>>((acc, x) => ((acc[key(x)] = (acc[key(x)] ?? 0) + 1), acc), {});

console.log(`OSM elements ${area.stats.osmElements} → mapped ${area.stats.mapped} → spots ${area.stats.spots} (after de-dupe)`);
console.log("spots by type:", count(area.spots, (s) => s.type));
console.log(
  `religious (need approval): ${area.spots.filter((s) => s.isReligious).length}, private: ${area.spots.filter((s) => s.isPrivate).length}`,
);
console.log(`hazards ${area.stats.hazards}:`, count(area.hazards, (h) => h.kind));

if (values.out) {
  await writeFile(values.out, JSON.stringify({ origin, radius, fetchedAt: new Date().toISOString(), ...area }, null, 2));
  console.log(`saved → ${values.out}`);
}

const hunt = generateHunt({ origin, difficulty, mode: "solo", spots: area.spots, hazards: area.hazards, now, seed: "osm-fetch" });
console.log(`\nhunt (${difficulty}): ok=${hunt.ok}${hunt.reason ? ` reason=${hunt.reason}` : ""}`);
if (hunt.ok) {
  console.log(`loop ${hunt.totalMeters} m, ~${hunt.estimatedMinutes} min, radius ${hunt.radiusUsedMeters} m`);
  console.log(`relaxations: ${hunt.relaxations.join(", ") || "none"}`);
  for (const s of hunt.stops) {
    if (s.kind === "spot") console.log(`${s.order}. [spot] ${s.spot.name || "(no name)"} (${s.spot.type})  +${s.legMeters} m`);
    else console.log(`${s.order}. [challenge] ${s.challenge.en}`);
  }
}
console.log("filter:", hunt.filterStats);
