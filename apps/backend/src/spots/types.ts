import type { LatLng, SpotType } from "@gullyhunt/hunt-engine";

/** What the app sends when a player adds a spot. */
export interface SpotSubmission {
  name: string;
  type: SpotType;
  /** Where the spot is (the player drops the pin / stands at it). */
  location: LatLng;
  submitterId: string;
  /** Player's own GPS fix when submitting. */
  submitterLocation: LatLng & { accuracyMeters: number };
  /**
   * Result of the in-app photo check (verify-checkin vision model): true = photo shows
   * this type of place. Undefined while photo verification is not built yet.
   * The photo itself is deleted after the check.
   */
  photoVerified?: boolean;
}

/** One candidate place an external map returned near the submission. */
export interface ExternalPlace {
  provider: "mappls" | "google";
  /** Mappls eLoc or Google place_id: the only external data we may keep. */
  externalId: string;
  /** Used for matching only; not stored (provider terms). */
  name: string;
  distanceMeters: number;
}

export interface ExternalProvider {
  name: ExternalPlace["provider"];
  findNear(sub: SpotSubmission): Promise<ExternalPlace[]>;
}

export interface ExternalCheck {
  provider: ExternalPlace["provider"];
  /** "error" = provider failed; never counts as a match. */
  status: "match" | "no_match" | "error";
  /** Best match, when status = "match". Only id + distance + score are stored. */
  externalId?: string;
  distanceMeters?: number;
  nameScore?: number;
  error?: string;
}

export type ReviewStatus =
  /** Becomes a verified spot now; player gets points. */
  | "approved"
  /** Saved as a candidate; other players confirm on site. */
  | "needs_confirmation"
  /** Saved; a human moderator decides (e.g. religious places when approval is required). */
  | "needs_admin"
  | "rejected";

export type ReviewReason =
  | "invalid_location"
  | "name_too_short"
  | "rate_limited"
  | "gps_inaccurate"
  | "submitter_not_at_spot"
  | "photo_failed"
  | "near_hazard"
  | "duplicate"
  | "found_on_external_map"
  | "not_found_on_external_map"
  | "external_check_failed"
  | "photo_not_verified"
  | "religious_needs_admin";

export interface ReviewDecision {
  status: ReviewStatus;
  reasons: ReviewReason[];
  checks: ExternalCheck[];
  /** Points to award now (only when approved). */
  points: number;
  /** Existing spot id when rejected as a duplicate. */
  duplicateOf?: string;
}
