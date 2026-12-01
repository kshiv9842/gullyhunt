/**
 * Server check-ins (owner, 2 Dec 2026): a Location check-in at a real place is decided here,
 * not on the phone. The server checks the team, the hunt's time, the stop, the 19:00–06:00 IST
 * rule, the distance (≤ 100 m, GPS accuracy ≤ 50 m) and the photo (Gemini), then marks the stop
 * done and stamps `serverChecks.<index>`. firestore.rules pay a place stop's points (hunts
 * with `v` ≥ 2) only with that stamp, and only the server (service account) can set it.
 *
 * Limits, said plainly: the GPS position still comes from the phone (fake-GPS apps are blocked
 * on the phone), and the Aas Pass route stays on the phone (its answers are in the hunt).
 */
import { type FsDoc, type FsValue, plain } from './firestore.ts';

export const RADIUS_M = 100;
export const MAX_ACCURACY_M = 50;
/** An offline check-in may be synced this long after the photo was taken. */
export const MAX_DELAY_MS = 6 * 3600_000;
export const COMPLETION_BONUS = 100;
export const HOME_COMPLETION_BONUS = 30;
export const DAILY_STOP_EXTRA = 25;
const IST_OFFSET_MS = 330 * 60_000;

export interface CheckinInput {
  huntId: string;
  spotIndex: number;
  lat: number;
  lng: number;
  accuracy: number;
  mock: boolean;
  /** When the photo was taken (offline check-ins sync later). */
  takenAt: number;
}

/** The request body, checked (null = malformed). */
export function parseInput(raw: unknown, now: number): CheckinInput | null {
  if (!raw || typeof raw !== 'object') return null;
  const o = raw as Record<string, unknown>;
  const n = (k: string) => (typeof o[k] === 'number' && Number.isFinite(o[k]) ? (o[k] as number) : NaN);
  const input: CheckinInput = {
    huntId: typeof o.huntId === 'string' ? o.huntId : '',
    spotIndex: n('spotIndex'), lat: n('lat'), lng: n('lng'), accuracy: n('accuracy'),
    mock: o.mock === true,
    takenAt: Number.isFinite(n('takenAt')) ? n('takenAt') : now,
  };
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(input.huntId)) return null;
  if (!Number.isInteger(input.spotIndex) || input.spotIndex < 0 || input.spotIndex > 20) return null;
  if (!(Math.abs(input.lat) <= 90 && Math.abs(input.lng) <= 180 && input.accuracy >= 0)) return null;
  return input;
}

export function haversineM(aLat: number, aLng: number, bLat: number, bLng: number): number {
  const r = 6371000, rad = Math.PI / 180;
  const dLat = (bLat - aLat) * rad, dLng = (bLng - aLng) * rad;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(aLat * rad) * Math.cos(bLat * rad) * Math.sin(dLng / 2) ** 2;
  return 2 * r * Math.asin(Math.sqrt(h));
}

/** 19:00–06:00 in India (IST): outdoor play is closed. */
export function isCurfewIst(ms: number): boolean {
  const h = new Date(ms + IST_OFFSET_MS).getUTCHours();
  return h >= 19 || h < 6;
}

export type Why =
  | 'not_member' | 'completed_hunt' | 'ended' | 'no_stop' | 'stop_done' | 'not_place' | 'aas_route'
  | 'mock' | 'old_photo' | 'curfew' | 'gps_inaccurate' | 'too_far' | 'home';

export interface Stop { index: number; fields: Record<string, FsValue>; expected: string }

/** Everything except the photo. `curfew` = enforce 19:00–06:00 IST (production: always). */
export function checkCheckin(hunt: FsDoc, uid: string, input: CheckinInput, now: number, curfew = true): { ok: true; stop: Stop } | { ok: false; why: Why } {
  const f = hunt.fields ?? {};
  const members = (plain(f.memberUids) as string[] | undefined) ?? [];
  if (!members.includes(uid)) return { ok: false, why: 'not_member' };
  if (plain(f.status) === 'COMPLETED') return { ok: false, why: 'completed_hunt' };
  if (plain(f.mode) === 'HOME') return { ok: false, why: 'home' };
  const expires = plain(f.expiresAt);
  if (typeof expires === 'string' && Date.parse(expires) <= input.takenAt) return { ok: false, why: 'ended' };
  const spots = (f.spots && 'arrayValue' in f.spots ? f.spots.arrayValue.values : undefined) ?? [];
  const sv = spots[input.spotIndex];
  if (!sv || !('mapValue' in sv)) return { ok: false, why: 'no_stop' };
  const s = sv.mapValue.fields ?? {};
  if (plain(s.spotCompleted) === true) return { ok: false, why: 'stop_done' };
  if ((plain(s.kind) ?? 'SPOT') !== 'SPOT') return { ok: false, why: 'not_place' };
  const routes = (plain(f.routes) as Record<string, string> | undefined) ?? {};
  if (routes[uid] === 'AAS_PASS') return { ok: false, why: 'aas_route' };
  if (input.mock) return { ok: false, why: 'mock' };
  if (input.takenAt > now + 60_000 || now - input.takenAt > MAX_DELAY_MS) return { ok: false, why: 'old_photo' };
  if (curfew && isCurfewIst(input.takenAt)) return { ok: false, why: 'curfew' };
  if (input.accuracy > MAX_ACCURACY_M) return { ok: false, why: 'gps_inaccurate' };
  const d = haversineM(input.lat, input.lng, Number(plain(s.latitude)), Number(plain(s.longitude)));
  if (!(d <= RADIUS_M)) return { ok: false, why: 'too_far' };
  const kind = String(plain(s.category) ?? 'place').toLowerCase().replace(/_/g, ' ');
  return { ok: true, stop: { index: input.spotIndex, fields: s, expected: `the ${kind} "${String(plain(s.name) ?? '')}"` } };
}

/** The photo prompt (same rules as the app's AiHuntRepository outdoor check). */
export function photoPrompt(expected: string): string {
  return [
    'You check photos for GullyHunt, an outdoor treasure hunt in India.',
    `The player must photograph this place from outside: ${expected}.`,
    '- verified=true only if it is a real outdoor camera photo that clearly shows that.',
    '- Reject screenshots, photos of a screen or printout, indoor photos, dark or blank frames.',
    '- Reject photos taken inside a home, courtyard or field.',
    '- People in the photo are not what is checked; never describe or identify anyone.',
    '- Return verified=true only if confidence >= 60. Short, kind feedback in English and Hindi.',
    'Reply with one JSON object only: {"verified": boolean, "confidence": 0-100, "feedbackEn": string, "feedbackHi": string}.',
  ].join('\n');
}

export interface Verdict { verified: boolean; confidence: number; feedbackEn: string; feedbackHi: string }

/** The model's answer, with our own threshold (its "verified" alone is not enough). */
export function readVerdict(text: string): Verdict {
  const start = text.indexOf('{'), end = text.lastIndexOf('}');
  let o: Record<string, unknown> = {};
  try { o = JSON.parse(text.slice(start, end + 1)) as Record<string, unknown>; } catch { /* not JSON */ }
  const confidence = Math.max(0, Math.min(100, Math.round(Number(o.confidence) || 0)));
  return {
    verified: o.verified === true && confidence >= 60,
    confidence,
    feedbackEn: String(o.feedbackEn ?? '').slice(0, 200),
    feedbackHi: String(o.feedbackHi ?? '').slice(0, 200),
  };
}

/**
 * The Firestore write that marks the stop done (as the app does it), with the server's stamp,
 * guarded by the document's updateTime so a race with another write fails instead of losing it.
 * Returns the write and the points it is worth.
 */
export function completionWrite(hunt: FsDoc, stop: Stop, uid: string, feedback: string): { write: unknown; points: number } {
  const f = hunt.fields ?? {};
  const spots = [...((f.spots && 'arrayValue' in f.spots ? f.spots.arrayValue.values : undefined) ?? [])];
  const members = (plain(f.memberUids) as string[] | undefined) ?? [uid];
  const friend = plain(f.mode) === 'FRIEND';
  const creator = plain(f.creatorUid);
  const team = members.filter((m) => !(friend && m === creator)).slice(0, 20);
  spots[stop.index] = {
    mapValue: {
      fields: {
        ...stop.fields,
        spotCompleted: { booleanValue: true },
        verifiedByUid: { stringValue: uid },
        aiFeedback: { stringValue: feedback.slice(0, 300) },
        teamUids: { arrayValue: { values: team.map((u) => ({ stringValue: u })) } },
      },
    },
  };
  const done = spots.filter((v) => 'mapValue' in v && plain(v.mapValue.fields?.spotCompleted) === true).length;
  const spotCount = Number(plain(f.spotCount) ?? spots.length);
  const allDone = done >= spotCount;
  const scored = plain(f.scored) !== false;
  const daily = plain(f.mode) === 'DAILY';
  const home = plain(f.mode) === 'HOME';
  const stopPoints = Number(plain(stop.fields.points) ?? 0) + (daily ? DAILY_STOP_EXTRA : 0);
  const points = !scored ? 0 : stopPoints + (allDone ? (home ? HOME_COMPLETION_BONUS : COMPLETION_BONUS) : 0);
  const total = Number(plain(f.totalPointsEarned) ?? 0) + points;
  const write = {
    update: {
      name: hunt.name,
      fields: {
        spots: { arrayValue: { values: spots } },
        completedSpots: { integerValue: String(done) },
        totalPointsEarned: { integerValue: String(total) },
        status: { stringValue: allDone ? 'COMPLETED' : 'ACTIVE' },
        serverChecks: { mapValue: { fields: { [String(stop.index)]: { booleanValue: true } } } },
      },
    },
    updateMask: { fieldPaths: ['spots', 'completedSpots', 'totalPointsEarned', 'status', `serverChecks.\`${stop.index}\``] },
    updateTransforms: [{ fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME' }],
    currentDocument: hunt.updateTime ? { updateTime: hunt.updateTime } : { exists: true },
  };
  return { write, points };
}
