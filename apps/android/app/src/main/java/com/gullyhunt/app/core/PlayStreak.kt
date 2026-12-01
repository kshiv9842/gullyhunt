package com.gullyhunt.app.core

/**
 * Play streak (tester report, 30 Nov 2026): how many days in a row the player earned something,
 * any mode (hunt stop, Aas Pass, Ghar Mode, daily, quiz…). Computed from the player's own ledger
 * lines, not stored, so it is right for existing players too and needs no rules change. Today
 * not played yet keeps yesterday's streak alive; a missed day ends it.
 */
object PlayStreak {
    private const val DAY_MS = 86_400_000L

    /** Local calendar day of `millis` (device zone, IST in India) as a day number. */
    fun dayOf(millis: Long, tzOffsetMinutes: Int): Long =
        Math.floorDiv(millis + tzOffsetMinutes * 60_000L, DAY_MS)

    fun streak(playDays: Set<Long>, today: Long): Int {
        var day = when {
            today in playDays -> today
            today - 1 in playDays -> today - 1
            else -> return 0
        }
        var n = 0
        while (day in playDays) { n++; day-- }
        return n
    }

    /** Streak from ledger times (epoch millis), with the device zone of each moment. */
    fun fromTimes(times: List<Long>, nowMillis: Long, tzOffsetMinutes: (Long) -> Int): Int =
        streak(times.map { dayOf(it, tzOffsetMinutes(it)) }.toSet(), dayOf(nowMillis, tzOffsetMinutes(nowMillis)))
}
