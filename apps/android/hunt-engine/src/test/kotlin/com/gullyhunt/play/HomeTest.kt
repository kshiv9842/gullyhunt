package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Synthetic data only.
class HomeTest {
    @Test fun `home challenges are distinct, seeded and prefer new ones`() {
        val a = pickHomeChallenges(HomeRules.stopsPerRound, "p1")
        assertEquals(HomeRules.stopsPerRound, a.size)
        assertEquals(a.size, a.map { it.id }.toSet().size)
        assertEquals(a, pickHomeChallenges(HomeRules.stopsPerRound, "p1"))
        val done = HOME_CHALLENGES.take(HOME_CHALLENGES.size - 4).map { it.id }.toSet()
        val fresh = pickHomeChallenges(4, "p2", done)
        assertTrue(fresh.none { it.id in done })
        assertEquals(HOME_CHALLENGES.size, pickHomeChallenges(999, "x").size)
    }

    @Test fun `home list stays safe`() {
        val banned = listOf("knife", "chaaku", "gas", "stove", "chulha", "medicine", "dawai", "socket", "switch", "roof", "chhat", "face", "aadhaar")
        for (c in HOME_CHALLENGES) {
            assertTrue(c.id.startsWith("home_"))
            for (b in banned) assertFalse(c.en.lowercase().contains(b) && !c.en.contains("no faces"), "${c.id} mentions $b")
        }
    }

    @Test fun `only the first rounds of a day score, and hints are cleaned`() {
        assertTrue(homeRoundScores(0))
        assertTrue(homeRoundScores(HomeRules.maxScoredRoundsPerDay - 1))
        assertFalse(homeRoundScores(HomeRules.maxScoredRoundsPerDay))
        val hint = cleanFamilyHint("Dadi ke chashme ke paas, call 98765 43210 " + "x".repeat(300))
        assertFalse(hint.contains("98765"))
        assertTrue(hint.length <= HomeRules.familyHintMaxChars)
    }
}
