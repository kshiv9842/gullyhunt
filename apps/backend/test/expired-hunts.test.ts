import { describe, expect, it } from 'vitest';
import { generateKeyPairSync, createVerify } from 'node:crypto';
import { expiredQuery, legacyToDelete, namesFrom, serviceJwt } from '../src/cleanup/expired-hunts.ts';

describe('expired hunts cleanup', () => {
  it('asks only for names of hunts that ended before now', () => {
    const q = expiredQuery('2026-11-30T10:00:00.000Z', 300) as any; // test: plain JSON shape
    expect(q.structuredQuery.from).toEqual([{ collectionId: 'hunts' }]);
    expect(q.structuredQuery.select.fields).toEqual([{ fieldPath: '__name__' }]);
    expect(q.structuredQuery.where.fieldFilter).toEqual({
      field: { fieldPath: 'expiresAt' }, op: 'LESS_THAN', value: { timestampValue: '2026-11-30T10:00:00.000Z' },
    });
    expect(q.structuredQuery.limit).toBe(300);
  });

  it('keeps only hunt document names from the answer', () => {
    const rows = [
      { document: { name: 'projects/p/databases/(default)/documents/hunts/abc' } },
      { readTime: 'x' },
      { document: { name: 'projects/p/databases/(default)/documents/users/u1' } },
      { document: { name: 'projects/p/databases/(default)/documents/hunts/abc/sub/x' } },
    ];
    expect(namesFrom(rows)).toEqual(['projects/p/databases/(default)/documents/hunts/abc']);
    expect(namesFrom({})).toEqual([]);
  });

  it('signs a valid RS256 service-account token', () => {
    const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const jwt = serviceJwt({
      client_email: 'cleanup@example.iam.gserviceaccount.com',
      private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }).toString(),
      project_id: 'p',
    }, 1000);
    const [h = '', c = '', sig = ''] = jwt.split('.');
    const v = createVerify('RSA-SHA256');
    v.update(`${h}.${c}`);
    expect(v.verify(publicKey, Buffer.from(sig, 'base64url'))).toBe(true);
    const claims = JSON.parse(Buffer.from(c, 'base64url').toString());
    expect(claims.scope).toBe('https://www.googleapis.com/auth/datastore');
    expect(claims.exp - claims.iat).toBe(3600);
  });

  it('deletes old hunts without an end time only after their kind\'s longest game', () => {
    const now = Date.parse('2026-12-10T00:00:00Z');
    const doc = (id: string, mode: string, created: string, expires?: string) => ({ document: {
      name: `projects/p/databases/(default)/documents/hunts/${id}`,
      fields: { mode: { stringValue: mode }, createdAt: { timestampValue: created }, ...(expires ? { expiresAt: { timestampValue: expires } } : {}) },
    } });
    const out = legacyToDelete([
      doc('solo2d', 'SOLO', '2026-12-08T00:00:00Z'),            // 2 days, no end: delete
      doc('friend2d', 'FRIEND', '2026-12-08T00:00:00Z'),        // friend, 2 days: keep
      doc('friend8d', 'FRIEND', '2026-12-02T00:00:00Z'),        // friend, 8 days: delete
      doc('hasEnd', 'SOLO', '2026-12-01T00:00:00Z', '2026-12-11T00:00:00Z'), // has an end: main pass
    ], now);
    expect(out.names.map((n) => n.split('/').pop())).toEqual(['solo2d', 'friend8d']);
    expect(out.lastCreated).toBe('2026-12-01T00:00:00Z');
  });
});
