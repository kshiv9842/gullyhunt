/**
 * Hourly cleanup (owner, 30 Nov 2026): deletes every hunt whose game time is over
 * (`hunts.expiresAt` < now) from Firestore. Runs on the AI server VM from cron, because the
 * Firebase project has no billing (no Cloud Functions / Scheduler / TTL policy).
 *
 * No dependencies: a service-account JWT signed with node:crypto, then the Firestore REST API.
 * The key file stays on the VM (mode 600), never in the app. The service account needs only
 * "Cloud Datastore User" on the Firebase project. Logs counts only (no ids, no user data).
 *
 *   SA_KEY_FILE=/run/secrets/hunt-cleanup.json node expired-hunts.ts
 */
import { createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';

export interface ServiceAccount {
  client_email: string;
  private_key: string;
  project_id: string;
  token_uri?: string;
}

const SCOPE = 'https://www.googleapis.com/auth/datastore';
/** Firestore allows 500 writes per batchWrite. */
export const PAGE = 300;
/** Safety stop for one run (an hourly run never needs more). */
export const MAX_PAGES = 50;

const b64url = (b: Buffer | string) => Buffer.from(b).toString('base64url');

/** A signed JWT asking Google for a Firestore access token. */
export function serviceJwt(sa: ServiceAccount, nowSec: number): string {
  const header = b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: SCOPE,
    aud: sa.token_uri ?? 'https://oauth2.googleapis.com/token',
    iat: nowSec,
    exp: nowSec + 3600,
  }));
  const signer = createSign('RSA-SHA256');
  signer.update(`${header}.${claims}`);
  return `${header}.${claims}.${b64url(signer.sign(sa.private_key))}`;
}

/** The query: names of hunts that ended before `now` (no other fields are read). */
export function expiredQuery(nowIso: string, limit: number = PAGE): unknown {
  return {
    structuredQuery: {
      from: [{ collectionId: 'hunts' }],
      select: { fields: [{ fieldPath: '__name__' }] },
      where: {
        fieldFilter: { field: { fieldPath: 'expiresAt' }, op: 'LESS_THAN', value: { timestampValue: nowIso } },
      },
      orderBy: [{ field: { fieldPath: 'expiresAt' }, direction: 'ASCENDING' }],
      limit,
    },
  };
}

/**
 * Hunts from older apps have no `expiresAt`: they count as ended once older than the longest game
 * time of their kind (friend hunts 7 days, everything else 24 h; app core/HuntTtl.kt).
 */
export const LEGACY_MAX_MS = 24 * 3600_000;
export const LEGACY_FRIEND_MS = 7 * 24 * 3600_000;

/** Hunts created before `beforeIso` (oldest first), after an optional cursor; reads mode + expiresAt only. */
export function legacyQuery(beforeIso: string, afterIso?: string, limit: number = PAGE): unknown {
  return {
    structuredQuery: {
      from: [{ collectionId: 'hunts' }],
      select: { fields: [{ fieldPath: 'mode' }, { fieldPath: 'expiresAt' }, { fieldPath: 'createdAt' }] },
      where: {
        fieldFilter: { field: { fieldPath: 'createdAt' }, op: 'LESS_THAN', value: { timestampValue: beforeIso } },
      },
      orderBy: [{ field: { fieldPath: 'createdAt' }, direction: 'ASCENDING' }],
      ...(afterIso ? { startAt: { values: [{ timestampValue: afterIso }], before: false } } : {}),
      limit,
    },
  };
}

interface Row { document?: { name?: string; fields?: Record<string, { stringValue?: string; timestampValue?: string }> } }

/** From a legacyQuery page: names of hunts with no end time that are past their kind's longest game. */
export function legacyToDelete(rows: unknown, nowMs: number): { names: string[]; lastCreated?: string } {
  if (!Array.isArray(rows)) return { names: [] };
  const names: string[] = [];
  let lastCreated: string | undefined;
  for (const r of rows as Row[]) {
    const d = r.document;
    if (!d?.name || !/\/documents\/hunts\/[^/]+$/.test(d.name)) continue;
    const created = d.fields?.createdAt?.timestampValue;
    if (created) lastCreated = created;
    if (d.fields?.expiresAt) continue; // has an end time: the main pass handles it
    const age = created ? nowMs - Date.parse(created) : 0;
    const limit = d.fields?.mode?.stringValue === 'FRIEND' ? LEGACY_FRIEND_MS : LEGACY_MAX_MS;
    if (age > limit) names.push(d.name);
  }
  return { names, lastCreated };
}

/** Document names out of a runQuery answer (rows without a document are skipped). */
export function namesFrom(rows: unknown): string[] {
  if (!Array.isArray(rows)) return [];
  return rows
    .map((r) => (r as { document?: { name?: unknown } }).document?.name)
    .filter((n): n is string => typeof n === 'string' && /\/documents\/hunts\/[^/]+$/.test(n));
}

async function accessToken(sa: ServiceAccount): Promise<string> {
  const res = await fetch(sa.token_uri ?? 'https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: serviceJwt(sa, Math.floor(Date.now() / 1000)),
    }),
  });
  if (!res.ok) throw new Error(`token HTTP ${res.status}`);
  const body = (await res.json()) as { access_token?: string };
  if (!body.access_token) throw new Error('no access token');
  return body.access_token;
}

export async function cleanup(sa: ServiceAccount, project: string, now: Date = new Date()): Promise<number> {
  const token = await accessToken(sa);
  const base = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents`;
  const auth = { authorization: `Bearer ${token}`, 'content-type': 'application/json' };
  let deleted = 0;
  for (let page = 0; page < MAX_PAGES; page++) {
    const q = await fetch(`${base}:runQuery`, { method: 'POST', headers: auth, body: JSON.stringify(expiredQuery(now.toISOString())) });
    if (!q.ok) throw new Error(`query HTTP ${q.status}`);
    const names = namesFrom(await q.json());
    if (names.length === 0) break;
    const w = await fetch(`${base}:batchWrite`, {
      method: 'POST', headers: auth,
      body: JSON.stringify({ writes: names.map((name) => ({ delete: name })) }),
    });
    if (!w.ok) throw new Error(`delete HTTP ${w.status}`);
    deleted += names.length;
    if (names.length < PAGE) break;
  }
  // Second pass: hunts from older apps (no end time) past their kind's longest game time.
  const before = new Date(now.getTime() - LEGACY_MAX_MS).toISOString();
  let after: string | undefined;
  for (let page = 0; page < MAX_PAGES; page++) {
    const q = await fetch(`${base}:runQuery`, { method: 'POST', headers: auth, body: JSON.stringify(legacyQuery(before, after)) });
    if (!q.ok) throw new Error(`legacy query HTTP ${q.status}`);
    const rows = await q.json();
    const { names, lastCreated } = legacyToDelete(rows, now.getTime());
    if (names.length > 0) {
      const w = await fetch(`${base}:batchWrite`, {
        method: 'POST', headers: auth,
        body: JSON.stringify({ writes: names.map((name) => ({ delete: name })) }),
      });
      if (!w.ok) throw new Error(`legacy delete HTTP ${w.status}`);
      deleted += names.length;
    }
    if (!Array.isArray(rows) || rows.length < PAGE || !lastCreated) break;
    after = lastCreated;
  }
  return deleted;
}

// Run directly (cron): one pass, one JSON log line.
if (import.meta.url === `file://${process.argv[1]}`) {
  const started = Date.now();
  try {
    const sa = JSON.parse(readFileSync(process.env.SA_KEY_FILE ?? '/run/secrets/hunt-cleanup.json', 'utf8')) as ServiceAccount;
    const project = process.env.FIREBASE_PROJECT ?? sa.project_id;
    const n = await cleanup(sa, project);
    console.log(JSON.stringify({ t: new Date().toISOString(), job: 'expired-hunts', deleted: n, ms: Date.now() - started }));
  } catch (e) {
    console.log(JSON.stringify({ t: new Date().toISOString(), job: 'expired-hunts', error: String((e as Error).message).slice(0, 120) }));
    process.exitCode = 1;
  }
}
