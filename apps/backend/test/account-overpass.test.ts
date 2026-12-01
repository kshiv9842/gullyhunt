import { describe, expect, it } from 'vitest';
import { deleteAccount } from '../src/llm-gateway/account.ts';
import type { FsDoc, Store } from '../src/llm-gateway/firestore.ts';
import { checkQuery, OverpassCache } from '../src/llm-gateway/overpass.ts';
import { hazardQuery as hazardsQuery, spotQuery as spotsQuery } from '../src/osm/overpass.ts';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

/** In-memory Firestore stand-in: docs by path, simple equality / array-contains filters. */
class FakeStore implements Store {
  docs = new Map<string, Record<string, unknown>>();
  writes: unknown[] = [];
  name(path: string) { return `projects/p/databases/(default)/documents/${path}`; }
  private val(v: unknown): unknown { const o = v as Record<string, unknown>; return o.stringValue ?? o; }
  async query(parent: string, col: string, where?: unknown): Promise<FsDoc[]> {
    const prefix = parent ? `${parent}/${col}/` : `${col}/`;
    const f = (where as { fieldFilter?: { field: { fieldPath: string }; op: string; value: unknown } } | undefined)?.fieldFilter;
    return [...this.docs.entries()].filter(([p, d]) => {
      if (!p.startsWith(prefix) || p.slice(prefix.length).includes('/')) return false;
      if (!f) return true;
      const x = d[f.field.fieldPath];
      return f.op === 'ARRAY_CONTAINS' ? Array.isArray(x) && x.includes(this.val(f.value)) : x === this.val(f.value);
    }).map(([p, d]) => ({ name: this.name(p), fields: Object.fromEntries(Object.entries(d).map(([k, v]) => [k, { stringValue: String(v) }])) }));
  }
  async get() { return null; }
  async commit(writes: unknown[]) {
    for (const w of writes as { delete?: string }[]) {
      this.writes.push(w);
      if (w.delete) this.docs.delete(w.delete.replace(this.name(''), ''));
    }
  }
}

describe('account deletion', () => {
  it('deletes everything of the player and takes them off others\' hunts and crews', async () => {
    const s = new FakeStore();
    const me = 'alice1';
    s.docs.set(`users/${me}`, {}); s.docs.set(`users/${me}/ledger/stop_x_0`, {}); s.docs.set(`users/${me}/history/places`, {});
    s.docs.set(`users/${me}/empire/me`, {}); s.docs.set(`users/${me}/flags/l1_1`, {});
    s.docs.set(`leaderboard/${me}`, {}); s.docs.set('leaderboard/bob', {});
    s.docs.set('posts/p1', { authorUid: me }); s.docs.set('posts/p1/image/data', {}); s.docs.set('posts/p1/likes/bob', {});
    s.docs.set('posts/p2', { authorUid: 'bob' });
    s.docs.set('hunts/h1', { creatorUid: me, memberUids: [me] });
    s.docs.set('hunts/h2', { creatorUid: 'bob', memberUids: ['bob', me] });
    s.docs.set('crews/c1', { leaderUid: me, memberUids: [me, 'bob'] });
    s.docs.set('crews/c2', { leaderUid: 'bob', memberUids: ['bob', me] });
    s.docs.set('feedback/f1', { uid: me }); s.docs.set('feedback/f2', { uid: 'bob' });
    s.docs.set('civicReports/h_0_alice1', { uid: me });

    const out = await deleteAccount(s, me);
    const left = [...s.docs.keys()].sort();
    // Bob's things stay; nothing of Alice's is left (h2 / c2 are updated, not deleted).
    expect(left).toEqual(['crews/c2', 'feedback/f2', 'hunts/h2', 'leaderboard/bob', 'posts/p2'].sort());
    expect(out.huntsLeft).toBe(1);
    expect(out.crewsLeft).toBe(1);
    const updates = (s.writes as { update?: { name: string }; updateTransforms?: { removeAllFromArray: { values: { stringValue: string }[] } }[] }[])
      .filter((w) => w.update);
    expect(updates.map((u) => u.update!.name.split('/').slice(-2).join('/')).sort()).toEqual(['crews/c2', 'hunts/h2']);
    expect(updates.every((u) => u.updateTransforms![0]!.removeAllFromArray.values[0]!.stringValue === me)).toBe(true);
  });

  it('refuses a strange uid', async () => {
    await expect(deleteAccount(new FakeStore(), '../x')).rejects.toThrow();
  });
});

describe('overpass cache: query check', () => {
  const c = { lat: 28.53, lng: 77.39 };
  it('accepts the app\'s own spot and hazard queries', () => {
    expect(checkQuery(spotsQuery(c, 6800))).toBe('spots');
    expect(checkQuery(hazardsQuery(c, 7000))).toBe('hazards');
  });
  it('refuses anything else', () => {
    expect(checkQuery('[out:json][timeout:25];(nwr["amenity"="school"](around:20000,28.53,77.39););out center tags;')).toBeNull(); // radius
    expect(checkQuery('[out:json][timeout:25];(nwr["amenity"="school"](around:500,28.53,77.39);nwr["shop"](around:500,1,2););out center tags;')).toBeNull(); // two points
    expect(checkQuery('[out:json][timeout:25];(nwr["amenity"="school"](around:500,28.53,77.39););out body;')).toBeNull();
    expect(checkQuery('[out:json];node(1);out;')).toBeNull();
    expect(checkQuery('[out:json][timeout:25];(nwr["a"="b"](around:500,28.53,77.39);foo);out geom;')).toBeNull();
  });
  it('serves the second ask from the cache and falls through busy servers', async () => {
    let calls = 0;
    const fake = (async (url: string) => {
      calls++;
      if (String(url).includes('overpass-api.de')) return new Response('busy', { status: 504 });
      return new Response('{"elements":[]}', { status: 200 });
    }) as unknown as typeof fetch;
    const cache = new OverpassCache(mkdtempSync(join(tmpdir(), 'ovp-')), fake);
    const q = spotsQuery(c, 6800);
    expect(await cache.get(q, 'spots')).toEqual({ body: '{"elements":[]}', cached: false });
    expect(calls).toBe(2);
    expect(await cache.get(q, 'spots')).toEqual({ body: '{"elements":[]}', cached: true });
    expect(calls).toBe(2);
  });
});
