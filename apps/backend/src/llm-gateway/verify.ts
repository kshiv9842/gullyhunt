/**
 * Firebase ID token and App Check token checks for the LLM gateway.
 *
 * Both are RS256 JWTs signed by Google. Signature keys come from Google's public endpoints
 * (see server.ts); everything here is pure: tokens, keys and `nowSec` are passed in.
 * Rules follow Firebase's "verify ID tokens using a third-party JWT library" and
 * "verify App Check tokens" guides.
 */
import { verify as cryptoVerify, type KeyObject } from 'node:crypto';

export type Claims = Record<string, unknown>;
export type KeyLookup = (kid: string) => KeyObject | undefined;

/** Allowed clock difference between Google and this server. */
export const CLOCK_SKEW_SEC = 60;

function isObject(v: unknown): v is Record<string, unknown> {
  return typeof v === 'object' && v !== null && !Array.isArray(v);
}

function decodePart(part: string): unknown {
  return JSON.parse(Buffer.from(part, 'base64url').toString('utf8'));
}

/** The token's claims when its RS256 signature matches a known key, else null. */
export function verifyRs256(token: string, keys: KeyLookup): Claims | null {
  const parts = token.split('.');
  if (parts.length !== 3) return null;
  const [h, p, s] = parts as [string, string, string];
  let header: unknown;
  let payload: unknown;
  try {
    header = decodePart(h);
    payload = decodePart(p);
  } catch {
    return null;
  }
  if (!isObject(header) || header.alg !== 'RS256' || typeof header.kid !== 'string') return null;
  const key = keys(header.kid);
  if (!key || !isObject(payload)) return null;
  const ok = cryptoVerify('RSA-SHA256', Buffer.from(`${h}.${p}`), key, Buffer.from(s, 'base64url'));
  return ok ? payload : null;
}

function timesOk(c: Claims, nowSec: number): boolean {
  if (typeof c.exp !== 'number' || c.exp + CLOCK_SKEW_SEC <= nowSec) return false;
  if (typeof c.iat !== 'number' || c.iat > nowSec + CLOCK_SKEW_SEC) return false;
  return true;
}

/** A signed-in (non-anonymous) player of `projectId`, or null. Returns the uid. */
export function checkIdToken(c: Claims, projectId: string, nowSec: number): string | null {
  if (c.aud !== projectId) return null;
  if (c.iss !== `https://securetoken.google.com/${projectId}`) return null;
  if (!timesOk(c, nowSec)) return null;
  if (typeof c.auth_time !== 'number' || c.auth_time > nowSec + CLOCK_SKEW_SEC) return null;
  if (typeof c.sub !== 'string' || c.sub.length === 0 || c.sub.length > 128) return null;
  const firebase = c.firebase;
  if (isObject(firebase) && firebase.sign_in_provider === 'anonymous') return null;
  return c.sub;
}

/** True when the App Check token was issued to one of `appIds` in project `projectNumber`. */
export function checkAppCheck(c: Claims, projectNumber: string, appIds: readonly string[], nowSec: number): boolean {
  if (c.iss !== `https://firebaseappcheck.googleapis.com/${projectNumber}`) return false;
  if (!Array.isArray(c.aud) || !c.aud.includes(`projects/${projectNumber}`)) return false;
  if (!timesOk(c, nowSec)) return false;
  return typeof c.sub === 'string' && appIds.includes(c.sub);
}
