import { generateKeyPairSync, sign, type KeyObject } from 'node:crypto';
import { describe, expect, it } from 'vitest';
import { Limiter } from '../src/llm-gateway/limits.ts';
import { answerText, cleanRequest, upstreamBody } from '../src/llm-gateway/request.ts';
import { checkAppCheck, checkIdToken, verifyRs256, type Claims } from '../src/llm-gateway/verify.ts';

const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
const other = generateKeyPairSync('rsa', { modulusLength: 2048 });
const keys = (kid: string): KeyObject | undefined => (kid === 'k1' ? publicKey : undefined);

function jwt(payload: Claims, opts: { kid?: string; alg?: string; key?: KeyObject } = {}): string {
  const h = Buffer.from(JSON.stringify({ alg: opts.alg ?? 'RS256', kid: opts.kid ?? 'k1', typ: 'JWT' })).toString('base64url');
  const p = Buffer.from(JSON.stringify(payload)).toString('base64url');
  const s = sign('RSA-SHA256', Buffer.from(`${h}.${p}`), opts.key ?? privateKey).toString('base64url');
  return `${h}.${p}.${s}`;
}

const NOW = 1_800_000_000;
const PROJECT = 'test-project';
const NUMBER = '123456';
const APP = '1:123456:android:abc';

const idClaims = (over: Claims = {}): Claims => ({
  aud: PROJECT,
  iss: `https://securetoken.google.com/${PROJECT}`,
  sub: 'player-1',
  iat: NOW - 100,
  exp: NOW + 3000,
  auth_time: NOW - 200,
  firebase: { sign_in_provider: 'google.com' },
  ...over,
});

const acClaims = (over: Claims = {}): Claims => ({
  iss: `https://firebaseappcheck.googleapis.com/${NUMBER}`,
  aud: [`projects/${NUMBER}`, `projects/${PROJECT}`],
  sub: APP,
  iat: NOW - 10,
  exp: NOW + 3000,
  ...over,
});

describe('verifyRs256', () => {
  it('accepts a token signed by a known key', () => {
    expect(verifyRs256(jwt({ a: 1 }), keys)).toEqual({ a: 1 });
  });
  it('refuses another key, an unknown kid, alg none and junk', () => {
    expect(verifyRs256(jwt({ a: 1 }, { key: other.privateKey }), keys)).toBeNull();
    expect(verifyRs256(jwt({ a: 1 }, { kid: 'k2' }), keys)).toBeNull();
    expect(verifyRs256(jwt({ a: 1 }, { alg: 'none' }), keys)).toBeNull();
    expect(verifyRs256('not.a.token', keys)).toBeNull();
    expect(verifyRs256('', keys)).toBeNull();
  });
  it('refuses a changed payload', () => {
    const [h, , s] = jwt({ sub: 'a' }).split('.');
    const forged = `${h}.${Buffer.from(JSON.stringify({ sub: 'admin' })).toString('base64url')}.${s}`;
    expect(verifyRs256(forged, keys)).toBeNull();
  });
});

describe('checkIdToken', () => {
  it('returns the uid of a valid player', () => {
    expect(checkIdToken(idClaims(), PROJECT, NOW)).toBe('player-1');
  });
  it('refuses another project, expiry, future iat, anonymous and empty uid', () => {
    expect(checkIdToken(idClaims({ aud: 'other' }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ iss: 'https://securetoken.google.com/other' }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ exp: NOW - 120 }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ iat: NOW + 600 }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ firebase: { sign_in_provider: 'anonymous' } }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ sub: '' }), PROJECT, NOW)).toBeNull();
    expect(checkIdToken(idClaims({ auth_time: undefined }), PROJECT, NOW)).toBeNull();
  });
});

describe('checkAppCheck', () => {
  it('accepts our app', () => {
    expect(checkAppCheck(acClaims(), NUMBER, [APP], NOW)).toBe(true);
  });
  it('refuses another app, project or an expired token', () => {
    expect(checkAppCheck(acClaims({ sub: '1:123456:android:zzz' }), NUMBER, [APP], NOW)).toBe(false);
    expect(checkAppCheck(acClaims({ aud: ['projects/999'] }), NUMBER, [APP], NOW)).toBe(false);
    expect(checkAppCheck(acClaims({ iss: 'https://firebaseappcheck.googleapis.com/999' }), NUMBER, [APP], NOW)).toBe(false);
    expect(checkAppCheck(acClaims({ exp: NOW - 120 }), NUMBER, [APP], NOW)).toBe(false);
  });
});

describe('Limiter', () => {
  it('allows at most 10 requests a second per player', () => {
    const l = new Limiter({ burst: 1000, burstWindowMs: 60_000, perDay: 1000, globalPerDay: 1000, perSecond: 10 });
    for (let i = 0; i < 10; i++) expect(l.hit('a', 5_000)).toBeNull();
    expect(l.hit('a', 5_500)).toBe(1);
    expect(l.hit('b', 5_500)).toBeNull(); // another player has their own window
    expect(l.hit('a', 6_000)).toBeNull(); // next second
  });

  it('allows at most 10 requests a second per address, signed in or not', () => {
    const l = new Limiter({ burst: 1000, burstWindowMs: 60_000, perDay: 1000, globalPerDay: 1000, ipPerSecond: 10 });
    for (let i = 0; i < 10; i++) expect(l.hitIp('1.2.3.4', 0)).toBeNull();
    expect(l.hitIp('1.2.3.4', 999)).toBe(1);
    expect(l.hitIp('5.6.7.8', 999)).toBeNull();
    expect(l.hitIp('1.2.3.4', 1_000)).toBeNull();
  });

  it('limits bursts per player and lets them through after the window', () => {
    const l = new Limiter({ burst: 2, burstWindowMs: 1000, perDay: 100, globalPerDay: 100 });
    expect(l.hit('a', 0)).toBeNull();
    expect(l.hit('a', 10)).toBeNull();
    expect(l.hit('a', 20)).toBe(1);
    expect(l.hit('b', 20)).toBeNull();
    expect(l.hit('a', 1000)).toBeNull();
  });
  it('has a daily cap per player and for everyone', () => {
    const l = new Limiter({ burst: 100, burstWindowMs: 1000, perDay: 2, globalPerDay: 3 });
    expect(l.hit('a', 0)).toBeNull();
    expect(l.hit('a', 1)).toBeNull();
    expect(l.hit('a', 2)).toBeGreaterThan(80_000);
    expect(l.hit('b', 3)).toBeNull();
    expect(l.hit('c', 4)).toBeGreaterThan(80_000);
  });
});

describe('cleanRequest', () => {
  const ok = {
    model: 'gpt-4o',
    temperature: 0.9,
    response_format: { type: 'json_object' },
    messages: [
      { role: 'system', content: 'Reply with JSON' },
      { role: 'user', content: [{ type: 'text', text: 'riddle please' }, { type: 'image_url', image_url: { url: 'data:image/jpeg;base64,AAAA' } }] },
    ],
  };
  it('keeps a normal request and ignores the caller model', () => {
    const r = cleanRequest(ok);
    if (typeof r === 'string') throw new Error(r);
    expect(r.hasImage).toBe(true);
    expect(upstreamBody(r, 'auto')).toMatchObject({ model: 'auto', stream: false, temperature: 0.9 });
  });
  it('refuses streaming, tools, remote images and too many messages', () => {
    expect(typeof cleanRequest({ ...ok, stream: true })).toBe('string');
    expect(typeof cleanRequest({ ...ok, tools: [] })).toBe('string');
    const remote = { ...ok, messages: [{ role: 'user', content: [{ type: 'image_url', image_url: { url: 'https://x/y.jpg' } }] }] };
    expect(typeof cleanRequest(remote)).toBe('string');
    expect(typeof cleanRequest({ messages: Array(7).fill({ role: 'user', content: 'x' }) })).toBe('string');
    expect(typeof cleanRequest({ messages: [{ role: 'user', content: 'x'.repeat(50_000) }] })).toBe('string');
  });
  it('caps max tokens', () => {
    const r = cleanRequest({ messages: [{ role: 'user', content: 'x' }], max_tokens: 999_999 });
    if (typeof r === 'string') throw new Error(r);
    expect(r.maxTokens).toBe(4096);
  });
});

describe('answerText', () => {
  it('reads the first choice', () => {
    expect(answerText({ choices: [{ message: { content: '{"a":1}' } }] })).toBe('{"a":1}');
    expect(answerText({ choices: [] })).toBeNull();
    expect(answerText(null)).toBeNull();
  });
});
