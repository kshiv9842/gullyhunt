package com.gullyhunt.play

import com.gullyhunt.engine.SpotType

/**
 * Points outside hunt stops (welcome, safety quiz, feed posts, civic checks) and the ids of
 * the points ledger. Game points only: they never convert to money, coins or anything
 * redeemable. Change values here, never inline; firestore.rules mirrors them (see
 * apps/android/firestore.rules, "ledger").
 */
object Rewards {
    /** Once per player, when the profile is created. */
    const val welcomeBonus = 20L
    /** Once per quiz id, whatever the score (the quiz teaches; it is not an exam). */
    const val safetyQuizPoints = 20L
    /** Per feed post, for the first [maxScoredPostsPerDay] posts of a day. */
    const val postPoints = 10L
    /** More posts are allowed, they just earn nothing (keeps the feed from being spammed). */
    const val maxScoredPostsPerDay = 3
    /** Once per checked-in stop that has a civic question, whatever the answer. */
    const val civicCheckPoints = 10L
    /** A post is hidden after this many different players report it (until an admin looks). */
    const val hideAfterReports = 3
    const val maxCrewSize = 10
    const val captionMaxChars = 140
}

enum class LedgerKind { WELCOME, QUIZ, STOP, HUNT_DONE, POST, POST_REVERSAL, CIVIC }

/**
 * Ledger document ids. Each award has exactly one possible id, and the database refuses to
 * create an id twice, so retries (offline sync, double taps) can never pay twice.
 */
object LedgerIds {
    const val WELCOME = "welcome"
    fun quiz(quizId: String) = "quiz_$quizId"
    fun stop(huntId: String, stopIndex: Int) = "stop_${huntId}_$stopIndex"
    fun huntDone(huntId: String) = "done_$huntId"
    fun postSlot(dateKey: String, slot: Int) = "post_${dateKey}_$slot"
    fun postReversal(postId: String) = "rev_$postId"
    fun civic(huntId: String, stopIndex: Int) = "civic_${huntId}_$stopIndex"
}

/**
 * The scored slot (1..[Rewards.maxScoredPostsPerDay]) a new post takes today, or null when
 * today's scored posts are used up. `ledgerIds` = ids already in the player's ledger.
 */
fun nextPostSlot(dateKey: String, ledgerIds: Set<String>): Int? =
    (1..Rewards.maxScoredPostsPerDay).firstOrNull { LedgerIds.postSlot(dateKey, it) !in ledgerIds }

/** Points for checking in a stop: the stop's value plus the daily bonus in Daily mode. */
fun stopAward(stopPoints: Long, isDaily: Boolean): Long =
    stopPoints.coerceAtLeast(PlayRules.minStopPoints) + if (isDaily) PlayRules.dailyBonus else 0L

/** Points taken back when a scored post is removed; never pushes a total below zero. */
fun reversalAmount(postPoints: Long, currentTotal: Long): Long = -minOf(postPoints, currentTotal.coerceAtLeast(0L))

/**
 * Optional "is it working?" question after checking in some public places. Answers help the
 * village (a broken hand pump gets noticed); points are the same whatever the answer, so
 * nobody gains by answering "no". The follow-up only asks if the player told someone
 * responsible; it never asks them to fix or touch anything.
 */
enum class CivicCheck { HAND_PUMP_WORKS, BUS_SHELTER_OK, PLAYGROUND_SAFE }

fun civicCheckFor(type: SpotType?): CivicCheck? = when (type) {
    SpotType.HAND_PUMP -> CivicCheck.HAND_PUMP_WORKS
    SpotType.BUS_STOP -> CivicCheck.BUS_SHELTER_OK
    SpotType.PLAYGROUND -> CivicCheck.PLAYGROUND_SAFE
    else -> null
}
