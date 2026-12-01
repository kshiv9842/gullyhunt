/** "Add a spot" review rules. Change them here, not inline. */
export const SUBMISSION = {
  /** Points for the player when their spot is approved (PRODUCT.md). Never money. */
  pointsOnApproval: 15,
  /** Max submissions per player per day (anti-spam). */
  maxPerUserPerDay: 5,
  /** The player must be standing at the spot when adding it. */
  submitterMaxDistanceMeters: 50,
  /** Phone GPS must be at least this accurate. */
  gpsMaxAccuracyMeters: 30,
  /** An existing spot of the same type this close = duplicate. */
  duplicateMeters: 30,
  /** Name needs at least this many letters (clues need something to point at). */
  minNameLength: 3,

  /** External check (Mappls / Google): search this far around the submitted point. */
  externalSearchRadiusMeters: 500, // Mappls Nearby minimum
  /** A place on Mappls/Google counts as "the same place" within this distance… */
  externalMatchMeters: 75,
  /** …and with at least this much name overlap (0–1). */
  externalNameMin: 0.5,
  /** A generic name ("Temple", "Hand pump") matches only this close. */
  externalGenericMatchMeters: 25,

  /**
   * true  = found on Mappls/Google → approved right away.
   * Spots not found externally are never auto-approved: they go to crowd confirmation.
   */
  externalMatchApproves: true,
  /**
   * false (default) = not found externally → candidate, needs `confirmationsToApprove`
   *                   other players to confirm on site (hand pumps, wells, trees are
   *                   on no map, so they would otherwise never be approved).
   * true            = not found externally → rejected.
   */
  rejectWithoutExternalMatch: false,
  /** Other players (not the submitter) who must confirm a candidate on site. */
  confirmationsToApprove: 2,
} as const;
