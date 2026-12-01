import { describe, expect, it } from 'vitest';
import { checkCheckin, completionWrite, isCurfewIst, parseInput, readVerdict, type CheckinInput } from '../src/llm-gateway/checkin.ts';
import type { FsDoc, FsValue } from '../src/llm-gateway/firestore.ts';

const s = (v: string): FsValue => ({ stringValue: v });
const spot = (o: Record<string, FsValue> = {}): FsValue => ({ mapValue: { fields: {
  kind: s('SPOT'), name: s('Shiv Mandir'), category: s('PLACE_OF_WORSHIP'), latitude: { doubleValue: 28.5 }, longitude: { doubleValue: 77.3 },
  points: { integerValue: '50' }, spotCompleted: { booleanValue: false }, ...o } } });
// 10:00 IST on 2 Dec 2026 = 04:30 UTC.
const NOW = Date.parse('2026-12-02T04:30:00Z');
const hunt = (o: Record<string, FsValue> = {}, spots: FsValue[] = [spot(), spot({ name: s('School') })]): FsDoc => ({
  name: 'projects/p/databases/(default)/documents/hunts/h1', updateTime: '2026-12-02T04:00:00Z',
  fields: { memberUids: { arrayValue: { values: [s('me'), s('pal')] } }, status: s('ACTIVE'), mode: s('SOLO'),
    expiresAt: { timestampValue: '2026-12-02T16:00:00Z' }, spotCount: { integerValue: String(spots.length) },
    totalPointsEarned: { integerValue: '0' }, spots: { arrayValue: { values: spots } }, ...o },
});
const at = (o: Partial<CheckinInput> = {}): CheckinInput => ({ huntId: 'h1', spotIndex: 0, lat: 28.5003, lng: 77.3, accuracy: 20, mock: false, takenAt: NOW, ...o });

describe('server check-in rules', () => {
  it('accepts a team member at the place, in daylight, with good GPS', () => {
    const r = checkCheckin(hunt(), 'me', at(), NOW);
    expect(r.ok).toBe(true);
    if (r.ok) expect(r.stop.expected).toBe('the place of worship "Shiv Mandir"');
  });
  it('refuses everything else, with the reason', () => {
    const why = (h: FsDoc, uid: string, i: CheckinInput) => { const r = checkCheckin(h, uid, i, NOW); return r.ok ? 'ok' : r.why; };
    expect(why(hunt(), 'stranger', at())).toBe('not_member');
    expect(why(hunt({ status: s('COMPLETED') }), 'me', at())).toBe('completed_hunt');
    expect(why(hunt({ expiresAt: { timestampValue: '2026-12-02T04:00:00Z' } }), 'me', at())).toBe('ended');
    expect(why(hunt(), 'me', at({ spotIndex: 5 }))).toBe('no_stop');
    expect(why(hunt({}, [spot({ spotCompleted: { booleanValue: true } })]), 'me', at())).toBe('stop_done');
    expect(why(hunt({}, [spot({ kind: s('CHALLENGE') })]), 'me', at())).toBe('not_place');
    expect(why(hunt({ routes: { mapValue: { fields: { me: s('AAS_PASS') } } } }), 'me', at())).toBe('aas_route');
    expect(why(hunt(), 'me', at({ mock: true }))).toBe('mock');
    expect(why(hunt(), 'me', at({ takenAt: NOW - 7 * 3600_000 }))).toBe('old_photo');
    expect(why(hunt(), 'me', at({ accuracy: 80 }))).toBe('gps_inaccurate');
    expect(why(hunt(), 'me', at({ lat: 28.502 }))).toBe('too_far'); // ~220 m
    expect(why(hunt(), 'me', at({ takenAt: Date.parse('2026-12-02T14:00:00Z') }))).not.toBe('curfew'); // 19:30 IST is in the future here
  });
  it('knows 19:00–06:00 IST', () => {
    expect(isCurfewIst(Date.parse('2026-12-02T13:31:00Z'))).toBe(true);  // 19:01 IST
    expect(isCurfewIst(Date.parse('2026-12-02T00:29:00Z'))).toBe(true);  // 05:59 IST
    expect(isCurfewIst(Date.parse('2026-12-02T00:31:00Z'))).toBe(false); // 06:01 IST
    const evening = Date.parse('2026-12-02T14:00:00Z');
    const r = checkCheckin(hunt(), 'me', at({ takenAt: evening }), evening);
    expect(r.ok ? 'ok' : r.why).toBe('curfew');
  });
  it('reads the request body safely', () => {
    expect(parseInput({ huntId: 'h1', spotIndex: 0, lat: 1, lng: 2, accuracy: 5 }, NOW)?.takenAt).toBe(NOW);
    expect(parseInput({ huntId: '../x', spotIndex: 0, lat: 1, lng: 2, accuracy: 5 }, NOW)).toBeNull();
    expect(parseInput({ huntId: 'h1', spotIndex: 1.5, lat: 1, lng: 2, accuracy: 5 }, NOW)).toBeNull();
    expect(parseInput({ huntId: 'h1', spotIndex: 0, lat: 200, lng: 2, accuracy: 5 }, NOW)).toBeNull();
  });
  it('uses its own confidence threshold', () => {
    expect(readVerdict('{"verified":true,"confidence":55}').verified).toBe(false);
    expect(readVerdict('```json {"verified":true,"confidence":80,"feedbackEn":"Nice"} ```').verified).toBe(true);
    expect(readVerdict('no json').verified).toBe(false);
  });
});

describe('completion write', () => {
  it('marks the stop done for the team, stamps it, and guards against races', () => {
    const h = hunt();
    const r = checkCheckin(h, 'me', at(), NOW);
    if (!r.ok) throw new Error('setup');
    const { write, points } = completionWrite(h, r.stop, 'me', 'ok');
    const w = write as { update: { fields: Record<string, any> }; updateMask: { fieldPaths: string[] }; currentDocument: unknown }; // test: plain JSON
    expect(points).toBe(50);
    const s0 = w.update.fields.spots.arrayValue.values[0].mapValue.fields;
    expect(s0.spotCompleted).toEqual({ booleanValue: true });
    expect(s0.teamUids.arrayValue.values.map((v: { stringValue: string }) => v.stringValue)).toEqual(['me', 'pal']);
    expect(s0.name).toEqual({ stringValue: 'Shiv Mandir' }); // the rest of the stop is kept
    expect(w.update.fields.status).toEqual({ stringValue: 'ACTIVE' });
    expect(w.updateMask.fieldPaths).toContain('serverChecks.`0`');
    expect(w.currentDocument).toEqual({ updateTime: '2026-12-02T04:00:00Z' });
  });
  it('last stop: completion bonus; friend hunt: creator not on the team', () => {
    const h = hunt({ mode: s('FRIEND'), creatorUid: s('pal') }, [spot()]);
    const r = checkCheckin(h, 'me', at(), NOW);
    if (!r.ok) throw new Error('setup');
    const { write, points } = completionWrite(h, r.stop, 'me', 'ok');
    const f = (write as { update: { fields: Record<string, any> } }).update.fields; // test: plain JSON
    expect(points).toBe(150);
    expect(f.status).toEqual({ stringValue: 'COMPLETED' });
    expect(f.spots.arrayValue.values[0].mapValue.fields.teamUids.arrayValue.values).toEqual([{ stringValue: 'me' }]);
  });
});
