package com.gullyhunt.play

/**
 * In-app feedback (owner, 1 Dec 2026): a 1-5 rating, a kind, and an optional message, sent to the
 * team (`feedback/{id}`, firestore.rules: players can only create, admins read). Values here
 * mirror the rules.
 */
object FeedbackRules {
    const val maxChars = 1000
    const val minRating = 1
    const val maxRating = 5
    /** Kinds, as stored. */
    val categories = listOf("BUG", "IDEA", "RIDDLES", "PLACES", "OTHER")
    /** Ask by itself after this many finished hunts (never more than once in [askGapDays]). */
    val askAfterHunts = setOf(2L, 5L, 10L)
    const val askGapDays = 30
    /** A rating this high also opens the Play Store review card. */
    const val storeReviewFrom = 4

    /**
     * Whether to open the feedback sheet by itself now: the player just reached one of
     * [askAfterHunts] finished hunts, and wasn't asked (or didn't send feedback) in the last
     * [askGapDays] days. Pure; `now` injected.
     */
    fun shouldAsk(huntsCompleted: Long, lastAskedMillis: Long, nowMillis: Long): Boolean =
        huntsCompleted in askAfterHunts && nowMillis - lastAskedMillis >= askGapDays * 86_400_000L

    fun validRating(r: Int): Boolean = r in minRating..maxRating
}
