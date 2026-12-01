/**
 * A tiny Firestore REST client for the gateway (no dependencies), signed in as a service account
 * that has only "Cloud Datastore User". Used for account deletion and server check-ins, where
 * the server (not the phone) must write. The key file stays on the VM (mode 600).
 */
import { createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';

export interface ServiceAccount {
  client_email: string;
  private_key: string;
  project_id: string;
  token_uri?: string;
}

/** A Firestore REST value (only the kinds we use). */
export type FsValue =
  | { stringValue: string }
  | { integerValue: string }
  | { doubleValue: number }
  | { booleanValue: boolean }
  | { timestampValue: string }
  | { nullValue: null }
  | { arrayValue: { values?: FsValue[] } }
  | { mapValue: { fields?: Record<string, FsValue> } };

export interface FsDoc {
  name: string;
  fields?: Record<string, FsValue>;
  updateTime?: string;
}

/** The part of the client that deletion / check-in logic needs (a fake one in tests). */
export interface Store {
  /** Documents of `collectionId` under `parent` ('' = root) matching `where` (names + fields asked). */
  query(parent: string, collectionId: string, where?: unknown, select?: string[], limit?: number): Promise<FsDoc[]>;
  get(path: string): Promise<FsDoc | null>;
  /** Atomic batch (≤ 500 writes). */
  commit(writes: unknown[]): Promise<void>;
  /** Full document name for a path like "users/abc". */
  name(path: string): string;
}

const b64url = (b: Buffer | string) => Buffer.from(b).toString('base64url');

export function serviceJwt(sa: ServiceAccount, nowSec: number, scope = 'https://www.googleapis.com/auth/datastore'): string {
  const header = b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = b64url(JSON.stringify({
    iss: sa.client_email, scope, aud: sa.token_uri ?? 'https://oauth2.googleapis.com/token', iat: nowSec, exp: nowSec + 3600,
  }));
  const signer = createSign('RSA-SHA256');
  signer.update(`${header}.${claims}`);
  return `${header}.${claims}.${b64url(signer.sign(sa.private_key))}`;
}

// ---- Values ----

export const str = (v: string): FsValue => ({ stringValue: v });
export const int = (v: number): FsValue => ({ integerValue: String(Math.trunc(v)) });
export const bool = (v: boolean): FsValue => ({ booleanValue: v });
export const ts = (d: Date): FsValue => ({ timestampValue: d.toISOString() });

/** Plain JS value out of a Firestore REST value. */
export function plain(v: FsValue | undefined): unknown {
  if (!v) return undefined;
  if ('stringValue' in v) return v.stringValue;
  if ('integerValue' in v) return Number(v.integerValue);
  if ('doubleValue' in v) return v.doubleValue;
  if ('booleanValue' in v) return v.booleanValue;
  if ('timestampValue' in v) return v.timestampValue;
  if ('nullValue' in v) return null;
  if ('arrayValue' in v) return (v.arrayValue.values ?? []).map(plain);
  if ('mapValue' in v) return Object.fromEntries(Object.entries(v.mapValue.fields ?? {}).map(([k, x]) => [k, plain(x)]));
  return undefined;
}

/** Field path segment, back-quoted (uids and other keys may start with a digit). */
export const seg = (s: string) => '`' + s.replace(/`/g, '\\`') + '`';

export const eq = (field: string, value: FsValue) => ({ fieldFilter: { field: { fieldPath: field }, op: 'EQUAL', value } });
export const contains = (field: string, value: FsValue) => ({ fieldFilter: { field: { fieldPath: field }, op: 'ARRAY_CONTAINS', value } });

// ---- Client ----

export class Firestore implements Store {
  private token = '';
  private tokenUntil = 0;
  private readonly base: string;
  private readonly sa: ServiceAccount;

  constructor(sa: ServiceAccount, project = sa.project_id) {
    this.sa = sa;
    this.base = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents`;
  }

  static fromFile(path: string, project?: string): Firestore | null {
    try {
      const sa = JSON.parse(readFileSync(path, 'utf8')) as ServiceAccount;
      return new Firestore(sa, project ?? sa.project_id);
    } catch {
      return null;
    }
  }

  name(path: string): string { return `${this.base.replace('https://firestore.googleapis.com/v1/', '')}/${path}`; }

  private async auth(): Promise<Record<string, string>> {
    const now = Date.now();
    if (!this.token || now > this.tokenUntil) {
      const res = await fetch(this.sa.token_uri ?? 'https://oauth2.googleapis.com/token', {
        method: 'POST',
        headers: { 'content-type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: serviceJwt(this.sa, Math.floor(now / 1000)) }),
        signal: AbortSignal.timeout(10_000),
      });
      if (!res.ok) throw new Error(`firestore token HTTP ${res.status}`);
      const body = (await res.json()) as { access_token?: string; expires_in?: number };
      if (!body.access_token) throw new Error('firestore: no token');
      this.token = body.access_token;
      this.tokenUntil = now + ((body.expires_in ?? 3600) - 300) * 1000;
    }
    return { authorization: `Bearer ${this.token}`, 'content-type': 'application/json' };
  }

  async query(parent: string, collectionId: string, where?: unknown, select?: string[], limit = 300): Promise<FsDoc[]> {
    const url = parent ? `${this.base}/${parent}:runQuery` : `${this.base}:runQuery`;
    const structuredQuery: Record<string, unknown> = { from: [{ collectionId }], limit };
    if (where) structuredQuery.where = where;
    if (select) structuredQuery.select = { fields: select.map((f) => ({ fieldPath: f })) };
    const res = await fetch(url, { method: 'POST', headers: await this.auth(), body: JSON.stringify({ structuredQuery }), signal: AbortSignal.timeout(15_000) });
    if (!res.ok) throw new Error(`firestore query HTTP ${res.status}`);
    const rows = (await res.json()) as { document?: FsDoc }[];
    return rows.map((r) => r.document).filter((d): d is FsDoc => !!d?.name);
  }

  async get(path: string): Promise<FsDoc | null> {
    const res = await fetch(`${this.base}/${path}`, { headers: await this.auth(), signal: AbortSignal.timeout(10_000) });
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`firestore get HTTP ${res.status}`);
    return (await res.json()) as FsDoc;
  }

  async commit(writes: unknown[]): Promise<void> {
    if (writes.length === 0) return;
    const res = await fetch(`${this.base}:commit`, { method: 'POST', headers: await this.auth(), body: JSON.stringify({ writes }), signal: AbortSignal.timeout(20_000) });
    if (!res.ok) throw new Error(`firestore commit HTTP ${res.status}`);
  }
}
