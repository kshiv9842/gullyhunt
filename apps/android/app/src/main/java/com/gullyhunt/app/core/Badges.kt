package com.gullyhunt.app.core

import androidx.annotation.StringRes
import com.gullyhunt.app.R

/**
 * Level badge names for display, in the app language. The English title is still stored in
 * Firestore (leaderboard rule), but the screen always shows this translated name.
 */
@StringRes
fun badgeRes(level: Long): Int = when (level) {
    1L -> R.string.badge_lvl1
    2L -> R.string.badge_lvl2
    3L -> R.string.badge_lvl3
    4L -> R.string.badge_lvl4
    5L -> R.string.badge_lvl5
    6L -> R.string.badge_lvl6
    7L -> R.string.badge_lvl7
    8L -> R.string.badge_lvl8
    else -> if (level >= 9L) R.string.badge_lvl9 else R.string.badge_lvl1
}
