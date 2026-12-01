import { distanceToPath, ENGINE, haversine, type Hazard, type Spot } from "@gullyhunt/hunt-engine";
import { SUBMISSION } from "./config.js";
import { isGenericName, nameScore } from "./match.js";
import type {
  ExternalCheck,
  ExternalPlace,
  ExternalProvider,
  ReviewDecision,
  ReviewReason,
  SpotSubmission,
} from "./types.js";

const RELIGIOUS = new Set(["temple", "mosque", "church", "gurudwara"]);

export interface ReviewContext {
  /** Spots already in the Spot Bank near the submission (any status except removed). */
  existingSpots: Spot[];
  /** Hazards near the submission. */
  hazards: Hazard[];
  /** Mappls / Google lookups; may be empty (then nothing is auto-approved). */
  providers: ExternalProvider[];
  /** How many spots this player already submitted today (local day). */
  submittedToday: number;
}

/** Best matching external place for a submission, or null. */
export function bestMatch(sub: SpotSubmission, places: ExternalPlace[]): { place: ExternalPlace; score: number } | null {
  const generic = isGenericName(sub.name);
  let best: { place: ExternalPlace; score: number } | null = null;
  for (const place of places) {
    const score = nameScore(sub.name, place.name);
    const maxDist = generic ? SUBMISSION.externalGenericMatchMeters : SUBMISSION.externalMatchMeters;
    if (place.distanceMeters > maxDist || score < SUBMISSION.externalNameMin) continue;
    if (!best || score > best.score || (score === best.score && place.distanceMeters < best.place.distanceMeters)) {
      best = { place, score };
    }
  }
  return best;
}

/** Runs every provider; a failing provider gives an "error" check, never a match. */
export async function checkExternal(sub: SpotSubmission, providers: ExternalProvider[]): Promise<ExternalCheck[]> {
  return Promise.all(
    providers.map(async (p): Promise<ExternalCheck> => {
      try {
        const m = bestMatch(sub, await p.findNear(sub));
        return m
          ? { provider: p.name, status: "match", externalId: m.place.externalId, distanceMeters: m.place.distanceMeters, nameScore: Math.round(m.score * 100) / 100 }
          : { provider: p.name, status: "no_match" };
      } catch (err) {
        return { provider: p.name, status: "error", error: err instanceof Error ? err.message : String(err) };
      }
    }),
  );
}

const reject = (reasons: ReviewReason[], extra: Partial<ReviewDecision> = {}): ReviewDecision => ({
  status: "rejected", reasons, checks: [], points: 0, ...extra,
});

/**
 * Reviews a player's "Add a spot" submission.
 *
 * 1. Hard rejects (cheap, no network): bad input, spam, player not on site, unsafe, duplicate.
 * 2. External check: found on Mappls or Google → approved (+points).
 * 3. Not found (or lookup failed) → candidate for crowd confirmation on site
 *    (or rejected when SUBMISSION.rejectWithoutExternalMatch is on).
 */
export async function reviewSubmission(sub: SpotSubmission, ctx: ReviewContext): Promise<ReviewDecision> {
  const { lat, lng } = sub.location;
  if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
    return reject(["invalid_location"]);
  }
  if (sub.name.replace(/\s/g, "").length < SUBMISSION.minNameLength) return reject(["name_too_short"]);
  if (ctx.submittedToday >= SUBMISSION.maxPerUserPerDay) return reject(["rate_limited"]);
  if (!(sub.submitterLocation.accuracyMeters <= SUBMISSION.gpsMaxAccuracyMeters)) return reject(["gps_inaccurate"]);
  if (haversine(sub.submitterLocation, sub.location) > SUBMISSION.submitterMaxDistanceMeters) {
    return reject(["submitter_not_at_spot"]);
  }
  if (sub.photoVerified === false) return reject(["photo_failed"]);
  if (ctx.hazards.some((h) => distanceToPath(sub.location, h.path) < ENGINE.hazardBufferMeters)) {
    return reject(["near_hazard"]);
  }
  const dup = ctx.existingSpots.find(
    (s) => s.status !== "removed" && s.type === sub.type && haversine(s, sub.location) < SUBMISSION.duplicateMeters,
  );
  if (dup) return reject(["duplicate"], { duplicateOf: dup.id });

  const checks = await checkExternal(sub, ctx.providers);
  const found = checks.some((c) => c.status === "match");
  const reasons: ReviewReason[] = [];
  if (found) reasons.push("found_on_external_map");
  else if (checks.some((c) => c.status === "error")) reasons.push("external_check_failed");
  else reasons.push("not_found_on_external_map");
  if (sub.photoVerified !== true) reasons.push("photo_not_verified");

  if (RELIGIOUS.has(sub.type) && ENGINE.requireReligiousApproval) {
    return { status: "needs_admin", reasons: [...reasons, "religious_needs_admin"], checks, points: 0 };
  }
  if (found && SUBMISSION.externalMatchApproves) {
    return { status: "approved", reasons, checks, points: SUBMISSION.pointsOnApproval };
  }
  if (!found && SUBMISSION.rejectWithoutExternalMatch && !checks.some((c) => c.status === "error")) {
    return { status: "rejected", reasons, checks, points: 0 };
  }
  return { status: "needs_confirmation", reasons, checks, points: 0 };
}
