package com.gullyhunt.app.core

/**
 * Every hunt is time-bound (owner, 30 Nov 2026): after its game time the hunt (and its team /
 * invite code) can't be played or joined, and Firestore's TTL policy on `hunts.expiresAt`
 * deletes the whole document. Each kind of game gets its own time. firestore.rules allow at
 * most [MAX_HOURS_FRIEND] for friend hunts and [MAX_HOURS] for everything else.
 * Pure: no Android, unit-tested.
 */
object HuntTtl {
    const val MAX_HOURS = 24L
    const val MAX_HOURS_FRIEND = 7 * 24L
    private const val HOUR_MS = 3_600_000L

    /** Game time in hours for a hunt of `mode`; `aasPass` = the creator plays from home. */
    fun hoursFor(mode: String, aasPass: Boolean): Long = when (mode) {
        "FRIEND" -> MAX_HOURS_FRIEND // the friend needs time to get the code and play
        "TEAM", "SCHOOL" -> 24L      // friends gather, maybe over two sessions
        "DAILY" -> 24L               // one daily challenge a day
        "HOME" -> 12L                // a short indoor round
        "SOLO" -> if (aasPass) 24L else 12L // walking: one day's daylight; from home: a day
        else -> 12L
    }

    fun expiresAtMillis(createdMillis: Long, mode: String, aasPass: Boolean): Long =
        createdMillis + hoursFor(mode, aasPass) * HOUR_MS

    /** Expired at `nowMillis`; a hunt without an end time (made by an old app) is not. */
    fun isExpired(expiresAtMillis: Long?, nowMillis: Long): Boolean =
        expiresAtMillis != null && nowMillis >= expiresAtMillis

    /** Whole minutes left (0 when over); null = no end time. */
    fun minutesLeft(expiresAtMillis: Long?, nowMillis: Long): Long? =
        expiresAtMillis?.let { ((it - nowMillis).coerceAtLeast(0L) + 59_999L) / 60_000L }
}
