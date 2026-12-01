import { createRng } from "../src/random.js";
import type { LatLng, Spot, SpotType } from "../src/types.js";

/** Demo origin somewhere in Kanpur Nagar district. Synthetic test data only. */
export const ORIGIN: LatLng = { lat: 26.45, lng: 80.33 };

/** 10:00 IST on a fixed day. */
export const MORNING = new Date("2026-11-17T04:30:00Z");

const TYPES: SpotType[] = ["temple", "school", "hand_pump", "well", "shop", "tree", "pond", "panchayat_bhawan"];

/** Moves `p` by dx/dy meters. */
export function offset(p: LatLng, dxMeters: number, dyMeters: number): LatLng {
  const dLat = dyMeters / 111_320;
  const dLng = dxMeters / (111_320 * Math.cos((p.lat * Math.PI) / 180));
  return { lat: p.lat + dLat, lng: p.lng + dLng };
}

/** `n` verified spots scattered uniformly inside `radius` meters of `center`. */
export function scatterSpots(center: LatLng, n: number, radius: number, seed = 1): Spot[] {
  const rng = createRng(seed);
  const spots: Spot[] = [];
  for (let i = 0; i < n; i++) {
    const r = radius * Math.sqrt(rng());
    const a = rng() * 2 * Math.PI;
    const p = offset(center, r * Math.cos(a), r * Math.sin(a));
    spots.push({
      id: `s${i}`,
      name: `Spot ${i}`,
      type: TYPES[i % TYPES.length]!,
      source: "spot_bank",
      status: "verified",
      isReligious: TYPES[i % TYPES.length] === "temple",
      religiousApproved: true,
      ...p,
    });
  }
  return spots;
}
