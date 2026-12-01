import { describe, expect, it } from "vitest";
import {
  DIFFICULTY, ENGINE, GENERIC_CHALLENGES, filterSpots, generateHunt, haversine, isValidRoute, limitsFor, pickChallenges,
} from "../src/index.js";
import { createRng } from "../src/random.js";
import type { HuntRequest, Spot } from "../src/types.js";
import { MORNING, ORIGIN, offset, scatterSpots } from "./helpers.js";

const spotStops = (r: ReturnType<typeof generateHunt>): Spot[] =>
  r.stops.flatMap((s) => (s.kind === "spot" ? [s.spot] : []));

const base = (over: Partial<HuntRequest> = {}): HuntRequest => ({
  origin: ORIGIN,
  difficulty: "easy",
  mode: "solo",
  spots: scatterSpots(ORIGIN, 80, 2000),
  now: MORNING,
  seed: "test",
  ...over,
});

describe("geo", () => {
  it("haversine ~ 1 km for a 1 km offset", () => {
    const d = haversine(ORIGIN, offset(ORIGIN, 1000, 0));
    expect(d).toBeGreaterThan(990);
    expect(d).toBeLessThan(1010);
  });
});

describe("generateHunt", () => {
  it("builds a full easy hunt that follows every leg rule", () => {
    const r = generateHunt(base());
    expect(r.ok).toBe(true);
    const spots = spotStops(r);
    expect(spots).toHaveLength(4);
    expect(r.relaxations).toEqual([]);
    expect(isValidRoute(ORIGIN, spots, limitsFor(2000, ENGINE.minLegMeters))).toBe(true);
    for (const s of spots) expect(haversine(ORIGIN, s)).toBeLessThanOrEqual(2000);
    expect(new Set(spots.map((s) => s.id)).size).toBe(4);
  });

  it("medium and hard give 6 and 8 stops", () => {
    const spots = scatterSpots(ORIGIN, 200, 5000, 7);
    expect(spotStops(generateHunt(base({ difficulty: "medium", spots })))).toHaveLength(6);
    expect(spotStops(generateHunt(base({ difficulty: "hard", spots })))).toHaveLength(8);
  });

  it("is deterministic for the same seed and varies with another", () => {
    const a = spotStops(generateHunt(base())).map((s) => s.id);
    const b = spotStops(generateHunt(base())).map((s) => s.id);
    const c = spotStops(generateHunt(base({ seed: "other" }))).map((s) => s.id);
    expect(a).toEqual(b);
    expect(c).not.toEqual(a);
  });

  it("curfew can be switched off for test builds only by the caller", () => {
    const night = new Date("2026-11-17T14:30:00Z");
    expect(generateHunt(base({ now: night })).reason).toBe("curfew");
    expect(generateHunt(base({ now: night, enforceCurfew: false })).ok).toBe(true);
  });

  it("refuses to generate during curfew (20:00 IST)", () => {
    const r = generateHunt(base({ now: new Date("2026-11-17T14:30:00Z") }));
    expect(r.ok).toBe(false);
    expect(r.reason).toBe("curfew");
  });

  it("never uses private, reported or unverified spots", () => {
    const spots = scatterSpots(ORIGIN, 80, 2000).map((s, i) => {
      if (i % 4 === 1) return { ...s, isPrivate: true };
      if (i % 4 === 2) return { ...s, status: "candidate" as const };
      if (i % 4 === 3) return { ...s, openReports: 2 };
      return { ...s, isReligious: true, religiousApproved: i % 8 === 0 };
    });
    const r = generateHunt(base({ spots }));
    for (const s of spotStops(r)) {
      expect(s.isPrivate).toBeFalsy();
      expect(s.status).toBe("verified");
      expect(s.openReports ?? 0).toBeLessThan(2);
    }
  });

  it("religious approval: switch on → only approved; switch off (current MVP) → all religious places", () => {
    const spots = scatterSpots(ORIGIN, 40, 2000).map((s, i) => ({ ...s, isReligious: true, religiousApproved: i % 4 === 0 }));
    const opts = { start: ORIGIN, radiusMeters: 2000, hazards: [], visited: new Set<string>(), allowVisited: false };
    const strict = filterSpots(spots, { ...opts, requireReligiousApproval: true });
    expect(strict.usable.every((s) => s.religiousApproved)).toBe(true);
    expect(strict.stats.religiousUnapproved).toBeGreaterThan(0);
    const open = filterSpots(spots, { ...opts, requireReligiousApproval: false });
    expect(open.stats.religiousUnapproved).toBe(0);
    expect(open.usable.length).toBeGreaterThan(strict.usable.length);
    // Default follows config.
    expect(filterSpots(spots, opts).stats.religiousUnapproved > 0).toBe(ENGINE.requireReligiousApproval);
  });

  it("keeps away from hazards", () => {
    const highway = { id: "nh", kind: "highway" as const, path: [offset(ORIGIN, -3000, 500), offset(ORIGIN, 3000, 500)] };
    const r = generateHunt(base({ hazards: [highway] }));
    expect(r.filterStats.nearHazard).toBeGreaterThan(0);
    for (const s of spotStops(r)) {
      const dy = Math.abs((s.lat - offset(ORIGIN, 0, 500).lat) * 111_320);
      expect(dy).toBeGreaterThanOrEqual(ENGINE.hazardBufferMeters - 1);
    }
  });

  it("avoids visited spots when there are enough others", () => {
    const first = spotStops(generateHunt(base())).map((s) => s.id);
    const second = spotStops(generateHunt(base({ visitedSpotIds: first, seed: "test" }))).map((s) => s.id);
    expect(second.some((id) => first.includes(id))).toBe(false);
  });

  it("expands the radius when the near area is empty", () => {
    // Nothing within 1.6 km: at 2 km radius the first leg (max 1.2 km) cannot reach any spot.
    const spots = scatterSpots(ORIGIN, 120, 3000, 3).filter((s) => haversine(ORIGIN, s) > 1600);
    const r = generateHunt(base({ spots }));
    expect(r.relaxations).toContain("expanded_radius");
    expect(r.radiusUsedMeters).toBeGreaterThan(2000);
  });

  it("fills with photo challenges when the village has almost no spots", () => {
    const spots: Spot[] = [
      { id: "only", name: "Bargad", type: "tree", source: "spot_bank", status: "verified", ...offset(ORIGIN, 400, 0) },
    ];
    const r = generateHunt(base({ spots }));
    expect(r.ok).toBe(true);
    expect(r.stops).toHaveLength(4);
    expect(r.stops.filter((s) => s.kind === "challenge")).toHaveLength(3);
    expect(r.relaxations).toContain("filled_with_challenges");
    expect(r.stops.map((s) => s.order)).toEqual([1, 2, 3, 4]);
  });

  it("never adds a challenge for the same thing as a spot in the hunt", () => {
    const used = new Set(["water_tank", "hand_pump", "tree"] as const);
    for (let k = 0; k < 20; k++) {
      const picked = pickChallenges(7, createRng(k), used);
      expect(picked).toHaveLength(7);
      expect(picked.map((c) => c.id)).not.toContain("water_tank");
      expect(picked.map((c) => c.id)).not.toContain("hand_pump");
      expect(picked.map((c) => c.id)).not.toContain("big_tree");
    }
    // Through generateHunt: a lone water tank spot → no "find a water tank" challenge.
    const tank: Spot = { id: "tank", name: "Tanki", type: "water_tank", source: "spot_bank", status: "verified", ...offset(ORIGIN, 600, 0) };
    for (let k = 0; k < 20; k++) {
      const r = generateHunt(base({ spots: [tank], seed: k }));
      expect(r.stops.some((s) => s.kind === "challenge" && s.challenge.id === "water_tank")).toBe(false);
    }
  });

  it("has a big enough challenge bank with unique ids and both languages", () => {
    expect(GENERIC_CHALLENGES.length).toBeGreaterThanOrEqual(40);
    expect(new Set(GENERIC_CHALLENGES.map((c) => c.id)).size).toBe(GENERIC_CHALLENGES.length);
    for (const c of GENERIC_CHALLENGES) {
      expect(c.hi.length).toBeGreaterThan(0);
      expect(c.en.length).toBeGreaterThan(0);
      expect(c.verifyLabel.length).toBeGreaterThan(0);
    }
  });

  it("does not repeat challenges a player already did until the bank runs out", () => {
    const done: string[] = [];
    // Zero spots → 4 challenges per easy hunt; 42 challenges ≈ 10 hunts with no repeat.
    const hunts = Math.floor(GENERIC_CHALLENGES.length / 4);
    for (let k = 0; k < hunts; k++) {
      const r = generateHunt(base({ spots: [], seed: k, doneChallengeIds: done }));
      for (const s of r.stops) {
        if (s.kind !== "challenge") continue;
        expect(done).not.toContain(s.challenge.id);
        done.push(s.challenge.id);
      }
    }
    // Bank used up: still a full hunt (repeats allowed now).
    const all = GENERIC_CHALLENGES.map((c) => c.id);
    expect(generateHunt(base({ spots: [], doneChallengeIds: all })).stops).toHaveLength(4);
  });

  it("spreads players away from a crowded spot, but daily mode ignores the crowd", () => {
    // Two equally good first stops; one has 10 players there right now.
    const mk = (id: string, dx: number): Spot => ({ id, name: id, type: "school", source: "spot_bank", status: "verified", ...offset(ORIGIN, dx, 0) });
    const spots = [mk("busy", 600), mk("quiet", -600)];
    const crowdBySpot = { busy: 10 };
    let busyFirst = 0, busyFirstNoCrowd = 0;
    for (let k = 0; k < 100; k++) {
      const first = (r: ReturnType<typeof generateHunt>) => spotStops(r)[0]?.id;
      if (first(generateHunt(base({ spots, seed: k, crowdBySpot }))) === "busy") busyFirst++;
      if (first(generateHunt(base({ spots, seed: k }))) === "busy") busyFirstNoCrowd++;
    }
    expect(busyFirst).toBeLessThan(busyFirstNoCrowd);
    expect(busyFirst).toBeLessThan(30);

    const cellCenter = { lat: 26.475, lng: 80.325 };
    const dailySpots = scatterSpots(cellCenter, 150, 5000, 11);
    const crowded = Object.fromEntries(dailySpots.map((s, i) => [s.id, i % 3 === 0 ? 10 : 0]));
    const a = generateHunt(base({ mode: "daily", spots: dailySpots, origin: cellCenter }));
    const b = generateHunt(base({ mode: "daily", spots: dailySpots, origin: cellCenter, crowdBySpot: crowded }));
    expect(spotStops(b).map((s) => s.id)).toEqual(spotStops(a).map((s) => s.id));
  });

  it("works with zero spots (all challenges)", () => {
    const r = generateHunt(base({ spots: [] }));
    expect(r.ok).toBe(true);
    expect(r.stops.every((s) => s.kind === "challenge")).toBe(true);
    expect(r.totalMeters).toBe(0);
  });

  it("daily challenge is objects only, solo and team use places", () => {
    const cellCenter = { lat: 26.475, lng: 80.325 };
    const spots = scatterSpots(cellCenter, 150, 5000, 11);
    const daily = generateHunt(base({ mode: "daily", spots, origin: cellCenter }));
    expect(daily.ok).toBe(true);
    expect(daily.stops).toHaveLength(4);
    expect(daily.stops.every((s) => s.kind === "challenge")).toBe(true);
    expect(spotStops(generateHunt(base({ mode: "solo", spots, origin: cellCenter })))).toHaveLength(4);
    expect(spotStops(generateHunt(base({ mode: "team", spots, origin: cellCenter })))).toHaveLength(4);
  });

  it("daily mode gives the same hunt to two players in the same cell", () => {
    const cellCenter = { lat: 26.475, lng: 80.325 }; // centre of a 0.05° daily cell
    const spots = scatterSpots(cellCenter, 150, 5000, 11);
    const a = generateHunt(base({ mode: "daily", spots, origin: offset(cellCenter, 100, 100), seed: "x" }));
    const b = generateHunt(base({ mode: "daily", spots, origin: offset(cellCenter, 900, -700), seed: "y" }));
    expect(a.start).toEqual(cellCenter);
    expect(a.start).toEqual(b.start);
    expect(a.stops).toEqual(b.stops);
  });

  it("never ends a short route far from home, even when spots lead away", () => {
    // Thin area: only spots in a line walking away from home (2.4, 3.2, 4.0 km).
    const spots: Spot[] = [2400, 3200, 4000].map((d, i) => ({
      id: `line${i}`, name: `Line ${i}`, type: "tree", source: "spot_bank", status: "verified",
      ...offset(ORIGIN, 0, d),
    }));
    const r = generateHunt(base({ spots }));
    expect(r.ok).toBe(true);
    const route = spotStops(r);
    const limits = limitsFor(r.radiusUsedMeters, ENGINE.relaxedMinLegMeters);
    if (route.length > 0) {
      expect(haversine(route[route.length - 1]!, ORIGIN)).toBeLessThanOrEqual(limits.maxReturn);
    }
    expect(r.stops).toHaveLength(4);
  });

  it("keeps every difficulty within its walking cap on typical areas", () => {
    for (const difficulty of ["easy", "medium", "hard"] as const) {
      for (let k = 1; k <= 10; k++) {
        const r = generateHunt(base({ difficulty, spots: scatterSpots(ORIGIN, 200, 5000, k), seed: k }));
        expect(r.ok).toBe(true);
        expect(r.totalMeters).toBeLessThanOrEqual(DIFFICULTY[difficulty].maxLoopMeters);
      }
    }
  });

  it("keeps an easy hunt easy in a thin area: challenges instead of a 2-hour walk", () => {
    // Like real OSM data in a sparse area: 3 spots ~1 km out, the rest 2.2–3 km away.
    const near: Spot[] = [0, 1, 2].map((i) => ({
      id: `near${i}`, name: `Near ${i}`, type: "school", source: "spot_bank", status: "verified",
      ...offset(ORIGIN, 1000 * Math.cos(i * 0.4), 1000 * Math.sin(i * 0.4)),
    }));
    const far = scatterSpots(ORIGIN, 150, 3000, 5).filter((s) => haversine(ORIGIN, s) > 2200);
    const r = generateHunt(base({ spots: [...near, ...far] }));
    expect(r.ok).toBe(true);
    expect(r.stops).toHaveLength(4);
    expect(r.totalMeters).toBeLessThanOrEqual(DIFFICULTY.easy.maxLoopMeters);
    const route = spotStops(r);
    expect(isValidRoute(ORIGIN, route, limitsFor(r.radiusUsedMeters, ENGINE.relaxedMinLegMeters, DIFFICULTY.easy.maxLoopMeters))).toBe(true);
  });

  it("refuses a hunt that would end after curfew (start 18:55 IST)", () => {
    const r = generateHunt(base({ now: new Date("2026-11-17T13:25:00Z") }));
    expect(r.ok).toBe(false);
    expect(r.reason).toBe("ends_after_curfew");
    expect(r.estimatedMinutes).toBeGreaterThan(0);
    expect(r.stops).toEqual([]);
  });

  it("allows a hunt that finishes before the curfew buffer", () => {
    // 15:00 IST: an easy hunt (~1 h) ends well before 18:45.
    const r = generateHunt(base({ now: new Date("2026-11-17T09:30:00Z") }));
    expect(r.ok).toBe(true);
  });

  it("reports a plausible time estimate", () => {
    const r = generateHunt(base());
    expect(r.estimatedMinutes).toBeGreaterThan(20);
    expect(r.estimatedMinutes).toBeLessThan(120);
  });
});

describe("regional challenge packs", () => {
  it("extend the pool without changing default picks", () => {
    const pack = [
      { id: "pack_charpai", hi: "Ek charpai dhundho", en: "Find a charpai", verifyLabel: "charpai" },
      { id: GENERIC_CHALLENGES[0]!.id, hi: "dup", en: "dup", verifyLabel: "dup" },
    ];
    const all = GENERIC_CHALLENGES.length + 1;
    const ids = pickChallenges(all, createRng("pack"), new Set(), new Set(), pack).map((c) => c.id);
    expect(ids).toContain("pack_charpai");
    expect(new Set(ids).size).toBe(all);
    expect(pickChallenges(4, createRng("same")).map((c) => c.id)).toEqual(
      pickChallenges(4, createRng("same"), new Set(), new Set(), []).map((c) => c.id),
    );
    expect(generateHunt(base({ spots: [], extraChallenges: pack })).ok).toBe(true);
  });
});
