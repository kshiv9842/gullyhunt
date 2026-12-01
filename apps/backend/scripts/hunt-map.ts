/**
 * Dev tool: draw a generated hunt on a map (HTML + Leaflet) to check it by eye.
 *
 *   npm run hunt:map -- --lat 26.45 --lng 80.33                 # fetch OSM live
 *   npm run hunt:map -- --from area.json                         # reuse `osm:fetch --out` data
 *   npm run hunt:map -- --lat 26.45 --lng 80.33 --difficulty medium --seed 7 --now 2026-11-17T04:30:00Z
 *
 * Writes apps/backend/out/hunt-map.html (or --out). Developer-only page, not shipped to players.
 */
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { dirname, resolve } from "node:path";
import { parseArgs } from "node:util";
import {
  DIFFICULTY,
  ENGINE,
  filterSpots,
  generateHunt,
  type Difficulty,
  type FilterStats,
  type Hazard,
  type LatLng,
  type Spot,
} from "@gullyhunt/hunt-engine";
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
    from: { type: "string" },
    radius: { type: "string", default: String(OSM.defaultRadiusMeters) },
    difficulty: { type: "string", default: "easy" },
    seed: { type: "string", default: "map" },
    now: { type: "string" },
    out: { type: "string", default: resolve(import.meta.dirname, "../out/hunt-map.html") },
  },
});

const difficulty = values.difficulty as Difficulty;
if (!DIFFICULTIES.includes(difficulty)) fail(`--difficulty must be one of ${DIFFICULTIES.join(", ")}`);
const now = values.now ? new Date(values.now) : new Date();
if (Number.isNaN(now.getTime())) fail("--now must be an ISO date, e.g. 2026-11-17T04:30:00Z");

let origin: LatLng;
let spots: Spot[];
let hazards: Hazard[];
if (values.from) {
  const saved = JSON.parse(await readFile(values.from, "utf8")) as { origin: LatLng; spots: Spot[]; hazards: Hazard[] };
  ({ origin, spots, hazards } = saved);
} else {
  const lat = Number(values.lat);
  const lng = Number(values.lng);
  if (values.lat === undefined || values.lng === undefined || !Number.isFinite(lat) || !Number.isFinite(lng)) {
    fail("Usage: npm run hunt:map -- (--lat <lat> --lng <lng> | --from area.json) [--difficulty] [--seed] [--now ISO] [--out file.html]");
  }
  origin = { lat, lng };
  console.log(`Fetching OSM data within ${values.radius} m of ${lat}, ${lng}…`);
  ({ spots, hazards } = await fetchArea(origin, Number(values.radius)));
}

const hunt = generateHunt({ origin, difficulty, mode: "solo", spots, hazards, now, seed: values.seed });

// Why each spot was left out: run the engine's own filter on it alone and see which counter moved.
const REASONS: Array<keyof FilterStats> = ["notVerified", "private", "religiousUnapproved", "reported", "outOfRadius", "nearHazard", "visited"];
function reasonFor(s: Spot): string | null {
  const { stats } = filterSpots([s], {
    start: hunt.start, radiusMeters: hunt.radiusUsedMeters, hazards, visited: new Set(), allowVisited: true,
  });
  return REASONS.find((k) => stats[k] > 0) ?? null;
}

const inHunt = new Map<string, number>();
for (const s of hunt.stops) if (s.kind === "spot") inHunt.set(s.spot.id, s.order);

const data = {
  origin,
  start: hunt.start,
  difficulty,
  now: now.toISOString(),
  hunt: {
    ok: hunt.ok, reason: hunt.reason ?? null, totalMeters: hunt.totalMeters, estimatedMinutes: hunt.estimatedMinutes,
    radiusUsedMeters: hunt.radiusUsedMeters, relaxations: hunt.relaxations, filterStats: hunt.filterStats,
    stops: hunt.stops.map((s) =>
      s.kind === "spot"
        ? { order: s.order, kind: s.kind, name: s.spot.name, type: s.spot.type, lat: s.spot.lat, lng: s.spot.lng, legMeters: s.legMeters }
        : { order: s.order, kind: s.kind, name: s.challenge.en, hi: s.challenge.hi },
    ),
  },
  defaultRadius: DIFFICULTY[difficulty].radiusMeters,
  maxLoopMeters: DIFFICULTY[difficulty].maxLoopMeters,
  hazardBuffer: ENGINE.hazardBufferMeters,
  spots: spots.map((s) => ({
    name: s.name, type: s.type, lat: s.lat, lng: s.lng,
    order: inHunt.get(s.id) ?? null, reason: inHunt.has(s.id) ? null : reasonFor(s),
  })),
  hazards: hazards.map((h) => ({ kind: h.kind, path: h.path.map((p) => [p.lat, p.lng]) })),
};

// JSON inside <script>: escape "<" so a place name can never close the tag.
const json = JSON.stringify(data).replace(/</g, "\\u003c");

const html = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Hunt Map Preview</title>
<link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css">
<style>
  :root { --bg:#fff; --fg:#1a1a1a; --muted:#666; --line:#e3e3e3; --panel:#fafafa; }
  @media (prefers-color-scheme: dark) { :root { --bg:#151515; --fg:#eee; --muted:#9a9a9a; --line:#2c2c2c; --panel:#1c1c1c; } }
  * { box-sizing: border-box; }
  body { margin:0; font: 14px/1.45 system-ui, -apple-system, "Segoe UI", sans-serif; background:var(--bg); color:var(--fg);
         display:grid; grid-template-columns: 340px 1fr; height:100vh; }
  #panel { overflow:auto; padding:16px; border-right:1px solid var(--line); background:var(--panel); }
  #map { height:100vh; }
  h1 { font-size:18px; margin:0 0 4px; }
  h2 { font-size:13px; text-transform:uppercase; letter-spacing:.04em; color:var(--muted); margin:18px 0 6px; }
  .big { font-size:22px; font-weight:600; }
  .muted { color:var(--muted); }
  .bad { color:#c0392b; font-weight:600; }
  ol { padding-left:20px; margin:0; } li { margin:4px 0; }
  .chip { display:inline-block; padding:1px 7px; border-radius:10px; background:var(--line); font-size:12px; margin:2px 2px 0 0; }
  .legend div { display:flex; align-items:center; gap:8px; margin:3px 0; }
  .sw { width:14px; height:14px; border-radius:50%; flex:none; }
  .ln { width:18px; height:4px; flex:none; }
  table { border-collapse:collapse; width:100%; } td { padding:2px 0; } td:last-child { text-align:right; }
  .num { background:#1e6fd9; color:#fff; border-radius:50%; width:26px; height:26px; display:flex; align-items:center;
         justify-content:center; font-weight:700; border:2px solid #fff; box-shadow:0 1px 4px rgba(0,0,0,.4); }
  .home { background:#111; color:#fff; border-radius:6px; padding:2px 6px; font-weight:700; border:2px solid #fff; white-space:nowrap; }
  @media (max-width: 760px) { body { grid-template-columns:1fr; grid-template-rows: auto 70vh; height:auto; }
    #panel { border-right:none; border-bottom:1px solid var(--line); } #map { height:70vh; } }
</style>
</head>
<body>
<div id="panel"></div>
<div id="map"></div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js"></script>
<script>
const D = ${json};
const REASON = { notVerified:"not verified", private:"private", religiousUnapproved:"religious, not approved",
  reported:"reported", outOfRadius:"outside radius", nearHazard:"near hazard (<" + D.hazardBuffer + " m)", visited:"visited" };
const REASON_COLOR = { notVerified:"#999", private:"#8e44ad", religiousUnapproved:"#e67e22", reported:"#c0392b",
  outOfRadius:"#bbb", nearHazard:"#e74c3c", visited:"#7f8c8d" };
const HAZ_COLOR = { highway:"#d35400", railway:"#2c3e50", water:"#2e86de", other:"#7f8c8d" };
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;" }[c]));
const km = (m) => (m / 1000).toFixed(1) + " km";

// Panel
const h = D.hunt, p = document.getElementById("panel");
const local = new Date(new Date(D.now).getTime() + 330 * 60000).toISOString().slice(11, 16);
let html = "<h1>Hunt preview</h1><div class='muted'>" + D.difficulty + " · " + local + " IST · dev tool</div>";
if (!h.ok) html += "<p class='bad'>No hunt: " + esc(h.reason) + "</p>";
else {
  html += "<h2>Hunt</h2><div class='big'>" + km(h.totalMeters) + " · ~" + h.estimatedMinutes + " min</div>";
  html += "<div class='muted'>cap " + km(D.maxLoopMeters) + " · radius used " + km(h.radiusUsedMeters) + " (default " + km(D.defaultRadius) + ")</div>";
  html += "<div>" + (h.relaxations.length ? h.relaxations.map((r) => "<span class='chip'>" + esc(r) + "</span>").join("") : "<span class='chip'>no relaxations</span>") + "</div>";
  html += "<h2>Stops</h2><ol>" + h.stops.map((s) => s.kind === "spot"
    ? "<li><b>" + esc(s.name || "(no name)") + "</b> <span class='muted'>" + esc(s.type) + " · +" + s.legMeters + " m</span></li>"
    : "<li>📷 " + esc(s.name) + " <span class='muted'>(" + esc(s.hi) + ")</span></li>").join("") + "</ol>";
}
const fs = h.filterStats;
html += "<h2>Spots</h2><table>" + [["total", fs.total], ["usable", fs.usable]].concat(
  Object.keys(REASON).filter((k) => fs[k] > 0).map((k) => [REASON[k], fs[k]])).map((r) => "<tr><td>" + r[0] + "</td><td>" + r[1] + "</td></tr>").join("") + "</table>";
html += "<h2>Legend</h2><div class='legend'>"
  + "<div><span class='num' style='width:16px;height:16px;font-size:10px'>1</span>hunt stop</div>"
  + "<div><span class='sw' style='background:#27ae60'></span>usable, not picked</div>"
  + Object.keys(REASON).filter((k) => fs[k] > 0).map((k) => "<div><span class='sw' style='background:" + REASON_COLOR[k] + "'></span>" + REASON[k] + "</div>").join("")
  + Object.keys(HAZ_COLOR).filter((k) => D.hazards.some((x) => x.kind === k)).map((k) => "<div><span class='ln' style='background:" + HAZ_COLOR[k] + "'></span>" + k + "</div>").join("")
  + "</div>";
p.innerHTML = html;

// Map
const map = L.map("map");
L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", { maxZoom: 19,
  attribution: "&copy; <a href='https://www.openstreetmap.org/copyright'>OpenStreetMap</a> contributors" }).addTo(map);
const start = [D.start.lat, D.start.lng];
L.circle(start, { radius: D.defaultRadius, color: "#1e6fd9", weight: 1, fill: false, dashArray: "4 6" }).addTo(map);
if (h.radiusUsedMeters !== D.defaultRadius) L.circle(start, { radius: h.radiusUsedMeters, color: "#888", weight: 1, fill: false, dashArray: "2 8" }).addTo(map);
for (const z of D.hazards) {
  const pts = z.path;
  if (pts.length === 1) L.circleMarker(pts[0], { radius: 4, color: HAZ_COLOR[z.kind] }).addTo(map);
  else L.polyline(pts, { color: HAZ_COLOR[z.kind], weight: z.kind === "railway" ? 3 : 2.5, opacity: .7, dashArray: z.kind === "railway" ? "6 4" : null }).addTo(map);
}
for (const s of D.spots) {
  if (s.order) continue;
  const c = s.reason ? REASON_COLOR[s.reason] : "#27ae60";
  L.circleMarker([s.lat, s.lng], { radius: s.reason === "outOfRadius" ? 3 : 5, color: "#fff", weight: 1, fillColor: c, fillOpacity: .9 })
    .bindTooltip(esc(s.name || "(no name)") + " · " + esc(s.type) + (s.reason ? " — " + REASON[s.reason] : " — usable")).addTo(map);
}
const route = [start];
for (const s of h.stops) if (s.kind === "spot") route.push([s.lat, s.lng]);
route.push(start);
if (route.length > 2) L.polyline(route, { color: "#1e6fd9", weight: 4, opacity: .85 }).addTo(map);
for (const s of h.stops) if (s.kind === "spot") L.marker([s.lat, s.lng], { icon: L.divIcon({ className: "", html: "<div class='num'>" + s.order + "</div>", iconSize: [26, 26], iconAnchor: [13, 13] }) })
  .bindTooltip("<b>" + s.order + ". " + esc(s.name || "(no name)") + "</b><br>" + esc(s.type) + " · +" + s.legMeters + " m").addTo(map);
L.marker(start, { icon: L.divIcon({ className: "", html: "<div class='home'>🏠 Start</div>", iconSize: [70, 24], iconAnchor: [35, 12] }) }).addTo(map);
map.fitBounds(route.length > 2 ? L.latLngBounds(route).pad(0.35) : L.latLng(start).toBounds(D.defaultRadius * 2.2));
</script>
</body>
</html>
`;

await mkdir(dirname(values.out), { recursive: true });
await writeFile(values.out, html);
console.log(`hunt ok=${hunt.ok}${hunt.reason ? ` (${hunt.reason})` : ""}, ${hunt.totalMeters} m, ~${hunt.estimatedMinutes} min`);
console.log(`map → ${values.out}`);
