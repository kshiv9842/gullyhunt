/**
 * Dev tool: how many public places does Mappls (MapmyIndia) know around a point,
 * per GullyHunt spot type? Used to see what OSM is missing.
 *
 *   npm run mappls:compare -- --lat 27.4519 --lng 77.7005 [--radius 3000] [--pages 3]
 *
 * Needs MAPPLS_API_KEY in apps/backend/.env. Review only: prints to the terminal
 * and stores nothing (Mappls data terms on storage are unverified).
 */
import { resolve } from "node:path";
import { parseArgs } from "node:util";

try {
  process.loadEnvFile(resolve(import.meta.dirname, "../.env"));
} catch {
  // no .env: fall through to the check below
}
const KEY = process.env.MAPPLS_API_KEY;
if (!KEY) {
  console.error("MAPPLS_API_KEY missing (put it in apps/backend/.env)");
  process.exit(1);
}

const { values } = parseArgs({
  options: {
    lat: { type: "string" },
    lng: { type: "string" },
    radius: { type: "string", default: "3000" },
    pages: { type: "string", default: "3" },
  },
});
const lat = Number(values.lat);
const lng = Number(values.lng);
const radius = Math.min(10000, Math.max(500, Number(values.radius)));
const maxPages = Math.max(1, Math.min(10, Number(values.pages)));
if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
  console.error("Usage: npm run mappls:compare -- --lat <lat> --lng <lng> [--radius 500..10000] [--pages 1..10]");
  process.exit(1);
}

/** GullyHunt spot type → Mappls search keywords (";" = OR). */
const QUERIES: Array<{ type: string; keywords: string }> = [
  { type: "temple", keywords: "temple;mandir" },
  { type: "mosque", keywords: "mosque;masjid" },
  { type: "church", keywords: "church" },
  { type: "gurudwara", keywords: "gurudwara" },
  { type: "school", keywords: "school" },
  { type: "park / playground", keywords: "park;playground" },
  { type: "hand_pump / well", keywords: "hand pump;well" },
  { type: "water_tank", keywords: "water tank" },
  { type: "panchayat_bhawan", keywords: "panchayat" },
  { type: "bus_stop", keywords: "bus stop" },
  { type: "statue", keywords: "statue" },
  { type: "shop", keywords: "kirana;general store" },
  { type: "(not used) hospital", keywords: "hospital;clinic" },
];

interface MapplsPlace {
  placeName: string;
  placeAddress: string;
  distance: number;
  eLoc: string;
  type?: string;
  keywords?: string[];
}
interface MapplsPage {
  suggestedLocations?: MapplsPlace[];
  pageInfo?: { totalHits?: number; totalPages?: number };
}

let requests = 0;
async function search(keywords: string, page: number): Promise<MapplsPage> {
  const url = new URL("https://search.mappls.com/search/places/nearby/json");
  url.searchParams.set("keywords", keywords);
  url.searchParams.set("refLocation", `${lat},${lng}`);
  url.searchParams.set("radius", String(radius));
  url.searchParams.set("page", String(page));
  url.searchParams.set("access_token", KEY!);
  requests++;
  const res = await fetch(url, { signal: AbortSignal.timeout(20_000) });
  if (res.status === 204) return {};
  if (!res.ok) throw new Error(`Mappls HTTP ${res.status} for "${keywords}" page ${page}`); // never print the URL (has the key)
  return (await res.json()) as MapplsPage;
}

const all = new Map<string, MapplsPlace & { gType: string }>();
const summary: Array<{ type: string; totalHits: number; fetched: number }> = [];
for (const q of QUERIES) {
  let totalHits = 0;
  let fetched = 0;
  for (let page = 1; page <= maxPages; page++) {
    const r = await search(q.keywords, page);
    const items = (r.suggestedLocations ?? []).filter((p) => p.type === undefined || p.type === "POI");
    if (page === 1) totalHits = r.pageInfo?.totalHits ?? items.length;
    for (const p of items) if (!all.has(p.eLoc)) all.set(p.eLoc, { ...p, gType: q.type });
    fetched += items.length;
    if (page >= (r.pageInfo?.totalPages ?? 1)) break;
  }
  summary.push({ type: q.type, totalHits, fetched });
}

console.log(`Mappls within ${radius} m of ${lat}, ${lng}  (${requests} requests)\n`);
console.log("type".padEnd(22) + "total hits".padStart(11) + "  fetched");
for (const s of summary) console.log(s.type.padEnd(22) + String(s.totalHits).padStart(11) + String(s.fetched).padStart(9));

console.log(`\nunique places fetched: ${all.size}`);
const named = [...all.values()].filter((p) => !/^(temple|mosque|school|park|shop)$/i.test(p.placeName.trim()));
console.log(`with a real name (not just "Temple"/"School"…): ${named.length}\n`);
for (const p of [...all.values()].sort((a, b) => a.distance - b.distance)) {
  console.log(`${String(p.distance).padStart(5)} m  ${p.gType.padEnd(20)} ${p.placeName}  — ${p.placeAddress}`);
}
