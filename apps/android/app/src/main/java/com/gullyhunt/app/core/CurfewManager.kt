package com.gullyhunt.app.core

import androidx.annotation.StringRes
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.isCurfew
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CurfewStatus(
    val curfewActive: Boolean,
    val currentTimeFormatted: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val detailRes: Int,
)

data class LevelProgress(
    val level: Long,
    val badgeTitle: String,
    val currentLevelMinPoints: Long,
    val nextLevelPoints: Long,
    val progressFraction: Float,
    /** Top level: there is no next level, so never show "x / next" (5120 / 5000 bug). */
    val isMax: Boolean = false,
)

object CurfewManager {
    /** Single source of truth for the rule: the Hunt Engine (19:00–06:00 local time). */
    const val CURFEW_START_HOUR = Engine.curfewStartHour
    const val CURFEW_END_HOUR = Engine.curfewEndHour

    /** Device offset from UTC in minutes (India: +330). */
    fun tzOffsetMinutes(nowMillis: Long = System.currentTimeMillis()): Int =
        TimeZone.getDefault().getOffset(nowMillis) / 60_000

    /**
     * Curfew if it is curfew either in the device time zone or in India (IST): a wrong or
     * changed phone time zone can only make the rule stricter, never switch it off.
     */
    fun isCurfewTime(nowMillis: Long = System.currentTimeMillis()): Boolean =
        isCurfew(nowMillis, tzOffsetMinutes(nowMillis)) || isCurfew(nowMillis, Engine.defaultTzOffsetMinutes)

    /**
     * TEMPORARY (owner's call, 17 Nov 2026): test (debug) builds ignore the curfew so testers
     * can play at any hour. Release builds always enforce it (BuildConfig.CURFEW_ENABLED).
     */
    val enabled: Boolean get() = BuildConfig.CURFEW_ENABLED

    /** Curfew in force right now (rule time and the rule switched on for this build). */
    fun isCurfewNow(nowMillis: Long = System.currentTimeMillis()): Boolean =
        enabled && isCurfewTime(nowMillis)

    fun checkCurfewStatus(nowMillis: Long = System.currentTimeMillis()): CurfewStatus {
        val formatter = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val time = formatter.format(Date(nowMillis))
        return if (isCurfewNow(nowMillis)) {
            CurfewStatus(true, time, R.string.curfew_title, R.string.curfew_subtitle)
        } else {
            if (enabled) CurfewStatus(false, time, R.string.hunt_window_open_title, R.string.hunt_window_open_detail)
            else CurfewStatus(false, time, R.string.curfew_off_test_title, R.string.curfew_off_test_detail)
        }
    }

    fun todayDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    /**
     * Levels never stop (owner, 30 Nov 2026: 5120 pts was showing "top level"). Fixed steps up
     * to level 9, then one more level every [LEVEL_STEP_AFTER_TOP] points. Titles (English, stored
     * on the leaderboard row) from [LEVEL_TITLES]; the last one repeats past level 9.
     */
    fun calculateLevelProgress(totalPoints: Long): LevelProgress {
        val pts = totalPoints.coerceAtLeast(0L)
        val fixed = LEVEL_STARTS
        val level: Int
        val min: Long
        val next: Long
        if (pts < fixed.last()) {
            val i = fixed.indexOfLast { pts >= it }
            level = i + 1; min = fixed[i]; next = fixed[i + 1]
        } else {
            val extra = (pts - fixed.last()) / LEVEL_STEP_AFTER_TOP
            level = fixed.size + extra.toInt()
            min = fixed.last() + extra * LEVEL_STEP_AFTER_TOP
            next = min + LEVEL_STEP_AFTER_TOP
        }
        return LevelProgress(
            level = level.toLong(),
            badgeTitle = LEVEL_TITLES[(level - 1).coerceAtMost(LEVEL_TITLES.lastIndex)],
            currentLevelMinPoints = min,
            nextLevelPoints = next,
            progressFraction = ((pts - min).toFloat() / (next - min)).coerceIn(0f, 1f),
        )
    }

    /** Where levels 1..9 start; level 10 starts at the last value. */
    private val LEVEL_STARTS = listOf(0L, 300L, 750L, 1500L, 3000L, 5000L, 8000L, 12000L, 18000L, 25000L)
    private const val LEVEL_STEP_AFTER_TOP = 10_000L
    private val LEVEL_TITLES = listOf(
        "Gully Rookie", "Mohalla Scout", "Bazaar Navigator", "Kila Pathik", "Bharat Treasure Master",
        "Itihas Khoji", "Virasat Rakshak", "Khazana Guru", "GullyHunt Legend",
    )
}
