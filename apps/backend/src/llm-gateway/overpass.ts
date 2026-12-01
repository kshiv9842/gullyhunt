/**
 * Shared OpenStreetMap cache (owner, 2 Dec 2026). The public Overpass servers are often down,
 * and hazards (big roads, railways, water) are safety data for walking hunts. Phones ask us;
 * we answer from a cache shared by every player in the same ~1 km cell (the app snaps its
 * query centre to a grid), and otherwise try the public servers in turn, the one that worked
 * last time first. Only our own two query shapes are accepted (tag filters around one point,
 * radius ≤ 10 km), so this can't be used as a general Overpass proxy.
 */
import { createHash } from 'node:crypto';
import { mkdirSync, readFileSync, readdirSync, statSync, unlinkSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

export const ENDPOINTS = [
  'https://overpass-api.de/api/interpreter',
  'https://maps.mail.ru/osm/tools/overpass/api/interpreter',
  'https://overpass.kumi.systems/api/interpreter',
  'https://overpass.private.coffee/api/interpreter',
];
const USER_AGENT = 'GullyHunt-server/0.1';
const TRY_MS = 15_000;
const TOTAL_MS = 40_000;
export const MAX_QUERY_CHARS = 6000;
const MAX_PARTS = 40;
const MAX_RADIUS = 10_000;
/** Spots change now and then; hazards (roads, rivers) rarely. */
export const SPOTS_TTL_MS = 3 * 86_400_000;
export const HAZARDS_TTL_MS = 30 * 86_400_000;
const MAX_CACHE_FILES = 3000;

export type QueryKind = 'spots' | 'hazards';

/**
 * Our query shape only: `[out:json][timeout:N];(` + parts + `);out center tags;` (spots) or
 * `);out geom;` (hazards); each part `nwr|node|way|relation` + one or more `["key"…]` filters
 * + `(around:R,LAT,LNG);`, the same point and radius in every part. Returns the kind or null.
 */
export function checkQuery(q: string): QueryKind | null {
  if (q.length > MAX_QUERY_CHARS) return null;
  const m = /^\[out:json\]\[timeout:(\d{1,2})\];\((.+)\);out (center tags|geom);$/.exec(q);
  if (!m) return null;
  const body = m[2] ?? '';
  const part = /(nwr|node|way|relation)((?:\["[a-z_:]+"(?:(?:=|~)"[^"\\\]\[;]{1,200}")?\])+)\(around:(\d{1,5}),(-?\d{1,2}(?:\.\d{1,8})?),(-?\d{1,3}(?:\.\d{1,8})?)\);/gy;
  let count = 0;
  let around: string | null = null;
  let pos = 0;
  for (let p = part.exec(body); p; p = part.exec(body)) {
    const a = `${p[3]},${p[4]},${p[5]}`;
    if (around !== null && a !== around) return null; // one point, one radius
    around = a;
    if (Number(p[3]) > MAX_RADIUS || Number(p[3]) < 1) return null;
    pos = part.lastIndex;
    if (++count > MAX_PARTS) return null;
  }
  if (count === 0 || pos !== body.length) return null;
  return m[3] === 'geom' ? 'hazards' : 'spots';
}

export const cacheKey = (q: string) => createHash('sha256').update(q).digest('hex').slice(0, 40);

export class OverpassCache {
  private good = 0;
  private readonly memory = new Map<string, { at: number; body: string }>();
  private readonly dir: string;
  private readonly fetchImpl: typeof fetch;

  constructor(dir: string, fetchImpl: typeof fetch = fetch) {
    this.dir = dir;
    this.fetchImpl = fetchImpl;
    try { mkdirSync(dir, { recursive: true }); } catch { /* read-only: memory cache only */ }
  }

  private read(key: string, ttl: number, now: number): string | null {
    const m = this.memory.get(key);
    if (m && now - m.at < ttl) return m.body;
    try {
      const f = join(this.dir, `${key}.json`);
      if (now - statSync(f).mtimeMs < ttl) return readFileSync(f, 'utf8');
    } catch { /* not cached */ }
    return null;
  }

  private write(key: string, body: string, now: number): void {
    this.memory.set(key, { at: now, body });
    if (this.memory.size > 50) this.memory.delete(this.memory.keys().next().value as string);
    try { writeFileSync(join(this.dir, `${key}.json`), body); } catch { /* memory only */ }
  }

  /** Drops expired files and keeps the newest [MAX_CACHE_FILES] (call now and then). */
  sweep(now: number): void {
    try {
      const files = readdirSync(this.dir).filter((f) => f.endsWith('.json'))
        .map((f) => ({ f, t: statSync(join(this.dir, f)).mtimeMs }))
        .sort((a, b) => b.t - a.t);
      files.forEach((x, i) => { if (i >= MAX_CACHE_FILES || now - x.t > HAZARDS_TTL_MS) unlinkSync(join(this.dir, x.f)); });
    } catch { /* nothing to sweep */ }
  }

  /** The Overpass JSON for a checked query: cache, or the public servers. Null if all fail. */
  async get(q: string, kind: QueryKind, now = Date.now()): Promise<{ body: string; cached: boolean } | null> {
    const key = cacheKey(q);
    const hit = this.read(key, kind === 'hazards' ? HAZARDS_TTL_MS : SPOTS_TTL_MS, now);
    if (hit) return { body: hit, cached: true };
    const deadline = now + TOTAL_MS;
    for (let i = 0; i < ENDPOINTS.length && Date.now() < deadline; i++) {
      const index = (this.good + i) % ENDPOINTS.length;
      try {
        const res = await this.fetchImpl(ENDPOINTS[index] ?? '', {
          method: 'POST',
          headers: { 'content-type': 'application/x-www-form-urlencoded', 'user-agent': USER_AGENT },
          body: new URLSearchParams({ data: q }),
          signal: AbortSignal.timeout(Math.min(TRY_MS, Math.max(1000, deadline - Date.now()))),
        });
        if (!res.ok) continue;
        const body = await res.text();
        // Overpass reports a server-side timeout as 200 with a "remark": don't cache that.
        if (!body.startsWith('{') || /"remark"\s*:\s*"[^"]*(timed out|runtime error)/i.test(body)) continue;
        this.good = index;
        this.write(key, body, Date.now());
        return { body, cached: false };
      } catch { /* next server */ }
    }
    return null;
  }
}
