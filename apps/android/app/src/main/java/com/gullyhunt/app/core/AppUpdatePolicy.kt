package com.gullyhunt.app.core

/** How to offer a Play Store update. */
enum class UpdateMode { NONE, FLEXIBLE, IMMEDIATE }

/**
 * Play Store updates (owner, 1 Dec 2026). Usually a FLEXIBLE update: it downloads in the
 * background while the player keeps playing, then a "Restart" button installs it. An IMMEDIATE
 * (full-screen) update only when it matters: the release was given priority ≥ [URGENT_PRIORITY]
 * in Play Console (e.g. a safety or points fix), or the player is [STALE_DAYS]+ days behind.
 * Pure, unit-tested.
 */
object AppUpdatePolicy {
    const val URGENT_PRIORITY = 4
    const val STALE_DAYS = 7

    fun modeFor(available: Boolean, priority: Int, staleDays: Int?, immediateAllowed: Boolean, flexibleAllowed: Boolean): UpdateMode {
        if (!available) return UpdateMode.NONE
        val urgent = priority >= URGENT_PRIORITY || (staleDays ?: 0) >= STALE_DAYS
        return when {
            urgent && immediateAllowed -> UpdateMode.IMMEDIATE
            flexibleAllowed -> UpdateMode.FLEXIBLE
            immediateAllowed -> UpdateMode.IMMEDIATE
            else -> UpdateMode.NONE
        }
    }
}
