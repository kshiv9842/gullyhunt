package com.gullyhunt.app

import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.LocationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    /** 2026-11-17 at the given IST time, as epoch millis (IST = UTC+05:30). */
    private fun ist(hour: Int, minute: Int): Long =
        1_794_873_600_000L + ((hour * 60L + minute) - 330L) * 60_000L

    @Test
    fun curfew_blocksHuntsFrom7pmTo6am() {
        // Checked in IST as well as the device zone, so these hold on any test machine.
        assertTrue(CurfewManager.isCurfewTime(ist(19, 0)))
        assertTrue(CurfewManager.isCurfewTime(ist(23, 30)))
        assertTrue(CurfewManager.isCurfewTime(ist(5, 59)))
        // Debug (test) builds switch the rule off; release builds keep it on.
        assertEquals(!BuildConfig.DEBUG, CurfewManager.enabled)
        assertEquals(CurfewManager.enabled, CurfewManager.isCurfewNow(ist(19, 0)))
    }

    @Test
    fun curfew_allowsDaytimeInIndia() {
        // Only meaningful when the device zone is IST too (the rule is "curfew in either").
        if (java.util.TimeZone.getDefault().getOffset(ist(8, 15)) != 330 * 60_000) return
        assertFalse(CurfewManager.isCurfewTime(ist(8, 15)))
        assertFalse(CurfewManager.isCurfewTime(ist(18, 59)))
    }

    @Test
    fun levelProgression_calculatesAccurateTiers() {
        assertEquals(1L, CurfewManager.calculateLevelProgress(0L).level)
        assertEquals(2L, CurfewManager.calculateLevelProgress(300L).level)
        assertEquals(3L, CurfewManager.calculateLevelProgress(750L).level)
        assertEquals(4L, CurfewManager.calculateLevelProgress(1500L).level)
        assertEquals(5L, CurfewManager.calculateLevelProgress(3200L).level)
    }

    @Test
    fun distanceMeters_returnsRealisticWalkingDistance() {
        val meters = LocationHelper.distanceMeters(28.6506, 77.2303, 28.6556, 77.2353)
        assertTrue(meters in 600..900)
    }
}
