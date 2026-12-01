/**
 * Per-player and whole-gateway request limits (fixed windows, in memory).
 * A restart forgets the counts; the free providers' own quotas are the hard stop behind this.
 */

export interface LimitConfig {
  /** Requests one player may make per [burstWindowMs]. */
  burst: number;
  burstWindowMs: number;
  /** Requests one player may make per day. */
  perDay: number;
  /** Requests all players together may make per day. */
  globalPerDay: number;
  /** Requests one player may make per second (owner, 30 Nov 2026: at most 10/s). */
  perSecond?: number;
  /** Requests one client IP may make per second, checked before sign-in is verified. */
  ipPerSecond?: number;
}

export const DEFAULT_LIMITS: LimitConfig = {
  burst: 30,
  burstWindowMs: 10 * 60_000,
  perDay: 300,
  globalPerDay: 5000,
  perSecond: 10,
  ipPerSecond: 10,
};

const SECOND_MS = 1000;

const DAY_MS = 24 * 60 * 60_000;

interface Window {
  start: number;
  count: number;
}

/** null = allowed (and counted); a number = refused, retry after that many seconds. */
export type LimitResult = number | null;

export class Limiter {
  private readonly config: LimitConfig;
  private readonly burst = new Map<string, Window>();
  private readonly day = new Map<string, Window>();
  private readonly second = new Map<string, Window>();
  private readonly ipSecond = new Map<string, Window>();
  private global: Window = { start: 0, count: 0 };

  constructor(config: LimitConfig = DEFAULT_LIMITS) {
    this.config = config;
  }

  hit(uid: string, nowMs: number): LimitResult {
    const c = this.config;
    if (nowMs - this.global.start >= DAY_MS) this.global = { start: nowMs, count: 0 };
    const b = fresh(this.burst, uid, nowMs, c.burstWindowMs);
    const d = fresh(this.day, uid, nowMs, DAY_MS);
    const s = fresh(this.second, uid, nowMs, SECOND_MS);
    if (c.perSecond !== undefined && s.count >= c.perSecond) return retryAfter(s, SECOND_MS, nowMs);
    if (this.global.count >= c.globalPerDay) return retryAfter(this.global, DAY_MS, nowMs);
    if (d.count >= c.perDay) return retryAfter(d, DAY_MS, nowMs);
    if (b.count >= c.burst) return retryAfter(b, c.burstWindowMs, nowMs);
    s.count++;
    b.count++;
    d.count++;
    this.global.count++;
    return null;
  }

  /**
   * Per-IP requests per second, before the (costly) token check: a flood from one address is
   * refused early. Counts every request, signed in or not.
   */
  hitIp(ip: string, nowMs: number): LimitResult {
    const max = this.config.ipPerSecond;
    if (max === undefined || !ip) return null;
    const w = fresh(this.ipSecond, ip, nowMs, SECOND_MS);
    if (w.count >= max) return retryAfter(w, SECOND_MS, nowMs);
    w.count++;
    return null;
  }

  /** Drops windows that have ended (call now and then so memory stays small). */
  sweep(nowMs: number): void {
    for (const [k, w] of this.second) if (nowMs - w.start >= SECOND_MS) this.second.delete(k);
    for (const [k, w] of this.ipSecond) if (nowMs - w.start >= SECOND_MS) this.ipSecond.delete(k);
    for (const [k, w] of this.burst) if (nowMs - w.start >= this.config.burstWindowMs) this.burst.delete(k);
    for (const [k, w] of this.day) if (nowMs - w.start >= DAY_MS) this.day.delete(k);
  }
}

function fresh(map: Map<string, Window>, uid: string, nowMs: number, windowMs: number): Window {
  const w = map.get(uid);
  if (w && nowMs - w.start < windowMs) return w;
  const n = { start: nowMs, count: 0 };
  map.set(uid, n);
  return n;
}

function retryAfter(w: Window, windowMs: number, nowMs: number): number {
  return Math.max(1, Math.ceil((w.start + windowMs - nowMs) / 1000));
}
