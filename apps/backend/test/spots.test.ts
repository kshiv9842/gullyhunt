// Synthetic data only.
import { describe, expect, it } from "vitest";
import type { LatLng } from "@gullyhunt/hunt-engine";
import { nameScore, reviewSubmission, type ExternalProvider, type ReviewContext, type SpotSubmission } from "../src/spots/index.js";

const P: LatLng = { lat: 27.45, lng: 77.7 };
const sub = (over: Partial<SpotSubmission> = {}): SpotSubmission => ({
  name: "Shiv Mandir", type: "temple", location: P, submitterId: "u1",
  submitterLocation: { ...P, accuracyMeters: 10 }, ...over,
});
const fixed = (places: Array<{ name: string; d: number }>): ExternalProvider => ({
  name: "mappls",
  findNear: async () => places.map((p, i) => ({ provider: "mappls", externalId: `E${i}`, name: p.name, distanceMeters: p.d })),
});
const ctx = (over: Partial<ReviewContext> = {}): ReviewContext => ({ existingSpots: [], hazards: [], providers: [], submittedToday: 0, ...over });

describe("nameScore", () => {
  it("matches Hindi/English variants, not different places", () => {
    expect(nameScore("Shiv Mandir", "Shiv Temple")).toBe(1);
    expect(nameScore("Shri Hanuman Ji Mandir", "Hanuman Temple")).toBe(1);
    expect(nameScore("Shiv Mandir", "Durga Temple")).toBe(0);
    expect(nameScore("Temple", "Shiv Temple")).toBe(0);
  });
});

describe("reviewSubmission", () => {
  it("approves with points when found on Mappls nearby", async () => {
    const d = await reviewSubmission(sub(), ctx({ providers: [fixed([{ name: "Shiv Temple", d: 40 }])] }));
    expect(d.status).toBe("approved");
    expect(d.points).toBe(15);
    expect(d.checks[0]).toMatchObject({ status: "match", externalId: "E0" });
  });

  it("sends hand pumps (on no map) to crowd confirmation, not rejection", async () => {
    const d = await reviewSubmission(sub({ name: "Chaupal wala nal", type: "hand_pump" }), ctx({ providers: [fixed([])] }));
    expect(d.status).toBe("needs_confirmation");
    expect(d.reasons).toContain("not_found_on_external_map");
  });

  it("never approves when the lookup fails", async () => {
    const broken: ExternalProvider = { name: "mappls", findNear: async () => { throw new Error("Mappls HTTP 500"); } };
    const d = await reviewSubmission(sub(), ctx({ providers: [broken] }));
    expect(d.status).toBe("needs_confirmation");
    expect(d.reasons).toContain("external_check_failed");
  });

  it("rejects unsafe, duplicate, off-site and spam submissions before any lookup", async () => {
    let calls = 0;
    const counting: ExternalProvider = { name: "mappls", findNear: async () => { calls++; return []; } };
    const road = { id: "nh", kind: "highway" as const, path: [{ lat: P.lat - 0.01, lng: P.lng + 0.0003 }, { lat: P.lat + 0.01, lng: P.lng + 0.0003 }] };
    expect((await reviewSubmission(sub(), ctx({ providers: [counting], hazards: [road] }))).reasons).toEqual(["near_hazard"]);
    const existing = { id: "s1", name: "Mandir", type: "temple" as const, source: "osm" as const, status: "verified" as const, lat: P.lat + 0.0001, lng: P.lng };
    expect((await reviewSubmission(sub(), ctx({ providers: [counting], existingSpots: [existing] }))).duplicateOf).toBe("s1");
    const far = { lat: P.lat + 0.01, lng: P.lng, accuracyMeters: 5 };
    expect((await reviewSubmission(sub({ submitterLocation: far }), ctx({ providers: [counting] }))).reasons).toEqual(["submitter_not_at_spot"]);
    expect((await reviewSubmission(sub(), ctx({ providers: [counting], submittedToday: 5 }))).reasons).toEqual(["rate_limited"]);
    expect(calls).toBe(0);
  });
});
