/**
 * Dev tool: list EVERY public place OSM has around a point, with no hazard or
 * religious filtering, for a human to review. Each row says whether the import
 * would keep it as a spot (and why not), plus distance to the nearest hazard.
 *
 *   npm run osm:review -- --lat 27.4519 --lng 77.7005 --radius 3000
 *
 * Writes apps/backend/out/review.csv and review.html (or --out <basename>).
 */
import { mkdir, writeFile } from "node:fs/promises";
import { dirname, resolve } from "node:path";
import { parseArgs } from "node:util";
import { distanceToPath, ENGINE, haversine, type Hazard, type LatLng } from "@gullyhunt/hunt-engine";
import {
  classifySpot,
  elementPosition,
  elementToHazards,
  hazardQuery,
  isGone,
  isPrivateAccess,
  OSM,
  osmId,
  runOverpass,
  type OsmElement,
} from "../src/osm/index.js";

const { values } = parseArgs({
  options: {
    lat: { type: "string" },
    lng: { type: "string" },
    radius: { type: "string", default: "3000" },
    out: { type: "string", default: resolve(import.meta.dirname, "../out/review") },
  },
});
const lat = Number(values.lat);
const lng = Number(values.lng);
const radius = Number(values.radius);
if (!Number.isFinite(lat) || !Number.isFinite(lng) || !(radius > 0 && radius <= OSM.maxRadiusMeters)) {
  console.error(`Usage: npm run osm:review -- --lat <lat> --lng <lng> [--radius m ≤ ${OSM.maxRadiusMeters}] [--out basename]`);
  process.exit(1);
}
const center: LatLng = { lat, lng };

/** Broader than the import: also unnamed schools/tanks/shops, ponds, drinking water. */
const REVIEW_SELECTORS = [
  'nwr["amenity"~"^(place_of_worship|school|college|townhall|bus_station|drinking_water|community_centre|library|post_office|hospital|clinic|marketplace)$"]',
  'node["historic"="wayside_shrine"]',
  'nwr["man_made"~"^(water_well|water_tower|storage_tank)$"]',
  'nwr["shop"]',
  'node["natural"="tree"]["name"]',
  'node["natural"="tree"]["denotation"~"^(landmark|natural_monument)$"]',
  'nwr["historic"~"^(monument|memorial)$"]',
  'nwr["tourism"="artwork"]',
  'nwr["leisure"~"^(playground|park|garden|pitch|sports_centre)$"]',
  'node["highway"="bus_stop"]',
  'nwr["natural"="water"]',
];
const around = (s: string) => `${s}(around:${radius},${lat},${lng});`;
const query = `[out:json][timeout:${OSM.timeoutSeconds}];(${REVIEW_SELECTORS.map(around).join("")});out center tags;`;

console.log(`Fetching every public place within ${radius} m of ${lat}, ${lng}…`);
const els = await runOverpass(query);
const hazards: Hazard[] = (await runOverpass(hazardQuery(center, radius + OSM.hazardExtraMeters))).flatMap(elementToHazards);

interface Row {
  id: string;
  name: string;
  osmTag: string;
  spotType: string;
  status: string;
  religious: string;
  privateAccess: string;
  distanceM: number;
  nearestHazard: string;
  nearestHazardM: number | null;
  lat: number;
  lng: number;
}

const MAIN_KEYS = ["amenity", "shop", "man_made", "historic", "tourism", "leisure", "natural", "highway"];
function mainTag(t: Readonly<Record<string, string>>): string {
  const k = MAIN_KEYS.find((key) => t[key]);
  return k ? `${k}=${t[k]}${t.religion ? ` (${t.religion})` : ""}` : "?";
}

function statusOf(t: Readonly<Record<string, string>>): string {
  if (isGone(t)) return "dropped: disused / gone";
  if (classifySpot(t)) return "spot";
  if (t.natural === "water") return "dropped: water (hazard, not a spot)";
  if (!t.name && classifySpot({ ...t, name: "x" })) return "dropped: no name";
  return "dropped: type not used yet";
}

const rows: Row[] = [];
const seen = new Set<string>();
for (const el of els as OsmElement[]) {
  const id = osmId(el);
  if (seen.has(id)) continue;
  seen.add(id);
  const pos = elementPosition(el);
  if (!pos) continue;
  const t = el.tags ?? {};
  const cls = classifySpot(t);
  let nearest: Hazard | null = null;
  let nearestM = Infinity;
  if (t.natural !== "water") {
    for (const h of hazards) {
      const d = distanceToPath(pos, h.path);
      if (d < nearestM) { nearestM = d; nearest = h; }
    }
  }
  rows.push({
    id,
    name: t["name:hi"] ?? t.name ?? t["name:en"] ?? "",
    osmTag: mainTag(t),
    spotType: cls?.type ?? "",
    status: statusOf(t),
    religious: cls?.isReligious || t.amenity === "place_of_worship" ? "yes" : "",
    privateAccess: isPrivateAccess(t) ? "yes" : "",
    distanceM: Math.round(haversine(center, pos)),
    nearestHazard: nearest ? nearest.kind : "",
    nearestHazardM: Number.isFinite(nearestM) ? Math.round(nearestM) : null,
    lat: pos.lat,
    lng: pos.lng,
  });
}
rows.sort((a, b) => a.distanceM - b.distanceM);

// CSV
const cols: Array<keyof Row> = ["name", "osmTag", "spotType", "status", "religious", "privateAccess", "distanceM", "nearestHazard", "nearestHazardM", "lat", "lng", "id"];
const cell = (v: unknown) => {
  const s = v === null || v === undefined ? "" : String(v);
  return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
};
const csv = "﻿" + [cols.join(","), ...rows.map((r) => cols.map((c) => cell(r[c])).join(","))].join("\n") + "\n";

// HTML (map + table)
const data = JSON.stringify({ center, radius, buffer: ENGINE.hazardBufferMeters, rows,
  hazards: hazards.map((h) => ({ kind: h.kind, path: h.path.map((p) => [p.lat, p.lng]) })) }).replace(/</g, "\\u003c");
const html = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Spot Review</title>
<link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css">
<style>
  :root { --bg:#fff; --fg:#1a1a1a; --muted:#666; --line:#e3e3e3; --row:#f6f6f6; }
  @media (prefers-color-scheme: dark) { :root { --bg:#151515; --fg:#eee; --muted:#9a9a9a; --line:#2c2c2c; --row:#1d1d1d; } }
  body { margin:0; font:14px/1.4 system-ui, -apple-system, sans-serif; background:var(--bg); color:var(--fg); }
  header { padding:12px 16px; } h1 { font-size:18px; margin:0; } .muted { color:var(--muted); }
  #map { height:55vh; }
  .wrap { padding:8px 16px 32px; overflow-x:auto; }
  .filters { display:flex; gap:8px; flex-wrap:wrap; margin:8px 0; }
  .filters button { border:1px solid var(--line); background:var(--bg); color:var(--fg); border-radius:14px; padding:3px 10px; cursor:pointer; }
  .filters button.on { background:#1e6fd9; color:#fff; border-color:#1e6fd9; }
  table { border-collapse:collapse; width:100%; min-width:760px; }
  th, td { text-align:left; padding:5px 8px; border-bottom:1px solid var(--line); font-size:13px; }
  th { position:sticky; top:0; background:var(--bg); }
  tr:hover td { background:var(--row); cursor:pointer; }
  .dot { display:inline-block; width:10px; height:10px; border-radius:50%; margin-right:6px; vertical-align:middle; }
  .warn { color:#d35400; font-weight:600; }
</style></head><body>
<header><h1>Spot review</h1><div class="muted" id="sub"></div></header>
<div id="map"></div>
<div class="wrap"><div class="filters" id="filters"></div><table><thead><tr>
<th>#</th><th>Name</th><th>OSM tag</th><th>Spot type</th><th>Status</th><th>Religious</th><th>Distance</th><th>Nearest hazard</th>
</tr></thead><tbody id="rows"></tbody></table></div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js"></script>
<script>
const D = ${data};
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;" }[c]));
const color = (r) => r.status === "spot" ? (r.religious ? "#e67e22" : "#27ae60") : r.status.includes("water") ? "#2e86de" : "#999";
const HAZ = { highway:"#d35400", railway:"#2c3e50", water:"#2e86de", other:"#7f8c8d" };
const spots = D.rows.filter((r) => r.status === "spot");
document.getElementById("sub").textContent = D.rows.length + " places within " + (D.radius/1000) + " km · " + spots.length + " kept as spots · "
  + spots.filter((r) => r.nearestHazardM !== null && r.nearestHazardM < D.buffer).length + " of those within " + D.buffer + " m of a hazard (shown, not filtered)";
const map = L.map("map").setView([D.center.lat, D.center.lng], 14);
L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", { maxZoom: 19, attribution: "&copy; OpenStreetMap contributors" }).addTo(map);
L.circle([D.center.lat, D.center.lng], { radius: D.radius, color: "#1e6fd9", weight: 1, fill: false, dashArray: "4 6" }).addTo(map);
L.marker([D.center.lat, D.center.lng]).bindTooltip("You").addTo(map);
for (const z of D.hazards) if (z.path.length > 1) L.polyline(z.path, { color: HAZ[z.kind], weight: 2, opacity: .6 }).addTo(map);
const markers = D.rows.map((r, i) => L.circleMarker([r.lat, r.lng], { radius: r.status === "spot" ? 6 : 4, color: "#fff", weight: 1, fillColor: color(r), fillOpacity: .95 })
  .bindTooltip((i + 1) + ". " + esc(r.name || "(no name)") + "<br>" + esc(r.osmTag) + "<br>" + esc(r.status)).addTo(map));
const groups = ["all", "spot", "dropped: no name", "dropped: water (hazard, not a spot)", "dropped: type not used yet", "dropped: disused / gone"]
  .filter((g) => g === "all" || D.rows.some((r) => r.status === g));
let active = "all";
function render() {
  document.getElementById("filters").innerHTML = groups.map((g) => "<button class='" + (g === active ? "on" : "") + "' data-g='" + esc(g) + "'>"
    + esc(g) + " (" + (g === "all" ? D.rows.length : D.rows.filter((r) => r.status === g).length) + ")</button>").join("");
  document.getElementById("rows").innerHTML = D.rows.map((r, i) => (active !== "all" && r.status !== active) ? "" :
    "<tr data-i='" + i + "'><td>" + (i + 1) + "</td><td><span class='dot' style='background:" + color(r) + "'></span>" + esc(r.name || "(no name)")
    + "</td><td>" + esc(r.osmTag) + "</td><td>" + esc(r.spotType) + "</td><td>" + esc(r.status) + "</td><td>" + (r.religious ? "yes" : "")
    + "</td><td>" + r.distanceM + " m</td><td" + (r.nearestHazardM !== null && r.nearestHazardM < D.buffer ? " class='warn'" : "") + ">"
    + (r.nearestHazardM === null ? "" : esc(r.nearestHazard) + " " + r.nearestHazardM + " m") + "</td></tr>").join("");
  markers.forEach((m, i) => { const show = active === "all" || D.rows[i].status === active; if (show) m.addTo(map); else m.remove(); });
}
document.getElementById("filters").addEventListener("click", (e) => { const g = e.target.dataset && e.target.dataset.g; if (g) { active = g; render(); } });
document.getElementById("rows").addEventListener("click", (e) => { const tr = e.target.closest("tr"); if (!tr) return; const r = D.rows[+tr.dataset.i];
  map.setView([r.lat, r.lng], 17); markers[+tr.dataset.i].openTooltip(); window.scrollTo({ top: 0, behavior: "smooth" }); });
render();
</script></body></html>
`;

await mkdir(dirname(values.out), { recursive: true });
await writeFile(`${values.out}.csv`, csv);
await writeFile(`${values.out}.html`, html);

const by = <K extends keyof Row>(k: K) => rows.reduce<Record<string, number>>((a, r) => ((a[String(r[k])] = (a[String(r[k])] ?? 0) + 1), a), {});
console.log(`${rows.length} places within ${radius} m`);
console.log("by status:", by("status"));
console.log("spots by type:", spots(rows));
console.log(`spots within ${ENGINE.hazardBufferMeters} m of a hazard: ${rows.filter((r) => r.status === "spot" && r.nearestHazardM !== null && r.nearestHazardM < ENGINE.hazardBufferMeters).length}`);
console.log(`csv  → ${values.out}.csv`);
console.log(`html → ${values.out}.html`);

function spots(rs: Row[]) {
  return rs.filter((r) => r.status === "spot").reduce<Record<string, number>>((a, r) => ((a[r.spotType] = (a[r.spotType] ?? 0) + 1), a), {});
}
