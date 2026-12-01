package com.gullyhunt.app

import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.PlayStreak
import com.gullyhunt.app.core.ProfileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAndStreakTest {

    // ---- Name --------------------------------------------------------------------------------
    @Test
    fun name_acceptsHindiEnglishAndCommonMarks() {
        assertNull(ProfileInput.nameError("Rahul"))
        assertNull(ProfileInput.nameError("राहुल कुमार"))
        assertNull(ProfileInput.nameError("A. K. D'Souza-Rao"))
        assertEquals("Ram Lal", ProfileInput.cleanName("  Ram    Lal "))
    }

    @Test
    fun name_refusesJunk() {
        assertEquals(ProfileInput.NameError.TOO_SHORT, ProfileInput.nameError(" a "))
        assertEquals(ProfileInput.NameError.BAD_CHARS, ProfileInput.nameError("Rahul123"))
        assertEquals(ProfileInput.NameError.BAD_CHARS, ProfileInput.nameError("@@@@"))
        assertEquals(ProfileInput.NameError.BAD_CHARS, ProfileInput.nameError("..--"))
        assertEquals(ProfileInput.NameError.BAD_CHARS, ProfileInput.nameError("Rahul 😀"))
        assertEquals(ProfileInput.NameError.TOO_LONG, ProfileInput.nameError("a".repeat(41)))
    }

    // ---- Phone -------------------------------------------------------------------------------
    @Test
    fun phone_isOptional() {
        assertNull(ProfileInput.phoneError(""))
        assertNull(ProfileInput.phoneError("+91 "))
        assertEquals("", ProfileInput.phoneToSave("+91 "))
    }

    @Test
    fun phone_acceptsIndianMobileFormats() {
        for (p in listOf("9876543210", "+91 98765 43210", "+919876543210", "09876543210", "91-9876543210")) {
            assertNull(p, ProfileInput.phoneError(p))
            assertEquals(p, "+91 9876543210", ProfileInput.phoneToSave(p))
        }
    }

    @Test
    fun phone_refusesWrongNumbers() {
        assertEquals(ProfileInput.PhoneError.INVALID, ProfileInput.phoneError("12345"))
        assertEquals(ProfileInput.PhoneError.INVALID, ProfileInput.phoneError("5876543210")) // must start 6–9
        assertEquals(ProfileInput.PhoneError.INVALID, ProfileInput.phoneError("98765432101"))
        assertEquals("98765 43210", ProfileInput.filterPhoneTyping("98765 abc43210"))
    }

    // ---- Streak ------------------------------------------------------------------------------
    @Test
    fun streak_countsDaysInARow() {
        assertEquals(0, PlayStreak.streak(emptySet(), 100))
        assertEquals(1, PlayStreak.streak(setOf(100), 100))
        assertEquals(2, PlayStreak.streak(setOf(99, 100), 100)) // two days running = 2
        assertEquals(4, PlayStreak.streak(setOf(97, 98, 99, 100), 100))
    }

    @Test
    fun streak_notPlayedYetTodayKeepsYesterday_missedDayEndsIt() {
        assertEquals(2, PlayStreak.streak(setOf(98, 99), 100))
        assertEquals(0, PlayStreak.streak(setOf(97, 98), 100))
        assertEquals(1, PlayStreak.streak(setOf(95, 96, 100), 100))
    }

    @Test
    fun streak_usesLocalDay() {
        // 2026-11-29 23:30 IST and 2026-11-30 00:30 IST are two different days in India.
        val ist = 330
        val day1 = 1_795_975_200_000L // 2026-11-29 18:00 UTC = 23:30 IST
        val day2 = day1 + 60 * 60_000L // 00:30 IST next day
        assertEquals(2, PlayStreak.fromTimes(listOf(day1, day2), day2) { ist })
    }

    // ---- Level -------------------------------------------------------------------------------
    @Test
    fun level_neverStops() {
        // 5120 pts used to be "top level"; now it is level 6 with a next goal.
        val l = CurfewManager.calculateLevelProgress(5120)
        assertEquals(6L, l.level)
        assertEquals(5000L, l.currentLevelMinPoints)
        assertEquals(8000L, l.nextLevelPoints)
        assertFalse(l.isMax)
        assertEquals(1L, CurfewManager.calculateLevelProgress(0).level)
        assertEquals(5L, CurfewManager.calculateLevelProgress(4999).level)
        assertEquals(9L, CurfewManager.calculateLevelProgress(24_999).level)
        assertEquals(10L, CurfewManager.calculateLevelProgress(25_000).level)
        val far = CurfewManager.calculateLevelProgress(61_000)
        assertEquals(13L, far.level)
        assertEquals(55_000L, far.currentLevelMinPoints)
        assertEquals(65_000L, far.nextLevelPoints)
        assertEquals("GullyHunt Legend", far.badgeTitle)
        assertTrue(far.progressFraction in 0f..1f)
    }
}

class RateWindowTest {
    @Test
    fun tenCallsASecond_theEleventhWaits() {
        val w = com.gullyhunt.app.core.RateWindow(10, 1_000L)
        repeat(10) { assertEquals(0L, w.reserve(0L)) }
        assertEquals(1_000L, w.reserve(0L))   // 11th in the same second waits for the next one
        assertEquals(500L, w.reserve(500L))    // 12th also lands at t=1000
        assertEquals(0L, w.reserve(2_500L))    // later on, free again
    }
}

class HuntTtlTest {
    private val h = 3_600_000L

    @Test
    fun eachGameHasItsOwnTime_withinWhatTheRulesAllow() {
        assertEquals(12L, com.gullyhunt.app.core.HuntTtl.hoursFor("SOLO", aasPass = false))
        assertEquals(24L, com.gullyhunt.app.core.HuntTtl.hoursFor("SOLO", aasPass = true))
        assertEquals(24L, com.gullyhunt.app.core.HuntTtl.hoursFor("TEAM", aasPass = false))
        assertEquals(24L, com.gullyhunt.app.core.HuntTtl.hoursFor("DAILY", aasPass = false))
        assertEquals(12L, com.gullyhunt.app.core.HuntTtl.hoursFor("HOME", aasPass = false))
        assertEquals(168L, com.gullyhunt.app.core.HuntTtl.hoursFor("FRIEND", aasPass = false))
        for (m in listOf("SOLO", "TEAM", "DAILY", "HOME", "SCHOOL")) for (a in listOf(true, false)) {
            assertTrue(m, com.gullyhunt.app.core.HuntTtl.hoursFor(m, a) <= com.gullyhunt.app.core.HuntTtl.MAX_HOURS)
        }
    }

    @Test
    fun expiry() {
        val end = com.gullyhunt.app.core.HuntTtl.expiresAtMillis(0L, "TEAM", false)
        assertEquals(24 * h, end)
        assertFalse(com.gullyhunt.app.core.HuntTtl.isExpired(end, end - 1))
        assertTrue(com.gullyhunt.app.core.HuntTtl.isExpired(end, end))
        assertFalse(com.gullyhunt.app.core.HuntTtl.isExpired(null, Long.MAX_VALUE)) // old hunt, no end yet
        assertEquals(60L, com.gullyhunt.app.core.HuntTtl.minutesLeft(end, end - h))
        assertEquals(1L, com.gullyhunt.app.core.HuntTtl.minutesLeft(end, end - 1))
        assertEquals(0L, com.gullyhunt.app.core.HuntTtl.minutesLeft(end, end + h))
    }
}

class AppUpdatePolicyTest {
    private fun mode(av: Boolean = true, p: Int = 0, stale: Int? = null, imm: Boolean = true, flex: Boolean = true) =
        com.gullyhunt.app.core.AppUpdatePolicy.modeFor(av, p, stale, imm, flex)

    @Test
    fun usuallyFlexible_urgentOrStaleIsFullScreen() {
        assertEquals(com.gullyhunt.app.core.UpdateMode.NONE, mode(av = false))
        assertEquals(com.gullyhunt.app.core.UpdateMode.FLEXIBLE, mode())
        assertEquals(com.gullyhunt.app.core.UpdateMode.FLEXIBLE, mode(stale = 3))
        assertEquals(com.gullyhunt.app.core.UpdateMode.IMMEDIATE, mode(p = 4))
        assertEquals(com.gullyhunt.app.core.UpdateMode.IMMEDIATE, mode(stale = 7))
        // Urgent but Play only allows flexible: still offer it.
        assertEquals(com.gullyhunt.app.core.UpdateMode.FLEXIBLE, mode(p = 5, imm = false))
        assertEquals(com.gullyhunt.app.core.UpdateMode.IMMEDIATE, mode(flex = false))
        assertEquals(com.gullyhunt.app.core.UpdateMode.NONE, mode(imm = false, flex = false))
    }
}
