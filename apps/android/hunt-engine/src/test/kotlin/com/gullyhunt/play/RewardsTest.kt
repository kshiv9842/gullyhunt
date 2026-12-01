package com.gullyhunt.play

import com.gullyhunt.engine.SpotType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only.
class RewardsTest {
    @Test fun `ledger ids are unique per award`() {
        assertEquals("stop_h1_0", LedgerIds.stop("h1", 0))
        assertTrue(LedgerIds.stop("h1", 0) != LedgerIds.stop("h1", 1))
        assertTrue(LedgerIds.stop("h1", 0) != LedgerIds.civic("h1", 0))
        assertEquals("post_2026-11-19_2", LedgerIds.postSlot("2026-11-19", 2))
    }

    @Test fun `only the first posts of a day score`() {
        val day = "2026-11-19"
        assertEquals(1, nextPostSlot(day, emptySet()))
        assertEquals(2, nextPostSlot(day, setOf(LedgerIds.postSlot(day, 1))))
        val full = (1..Rewards.maxScoredPostsPerDay).map { LedgerIds.postSlot(day, it) }.toSet()
        assertNull(nextPostSlot(day, full))
        // Yesterday's posts don't count against today.
        assertEquals(1, nextPostSlot("2026-11-20", full))
    }

    @Test fun `stop award adds the daily bonus and respects the floor`() {
        assertEquals(100L, stopAward(100, isDaily = false))
        assertEquals(125L, stopAward(100, isDaily = true))
        assertEquals(PlayRules.minStopPoints, stopAward(0, isDaily = false))
    }

    @Test fun `reversal never makes a total negative`() {
        assertEquals(-10L, reversalAmount(10, 500))
        assertEquals(-4L, reversalAmount(10, 4))
        assertEquals(0L, reversalAmount(10, 0))
    }

    @Test fun `civic checks only for public places that can be judged from outside`() {
        assertEquals(CivicCheck.HAND_PUMP_WORKS, civicCheckFor(SpotType.HAND_PUMP))
        assertEquals(CivicCheck.BUS_SHELTER_OK, civicCheckFor(SpotType.BUS_STOP))
        assertNull(civicCheckFor(SpotType.WELL)) // never send players to a well's edge
        assertNull(civicCheckFor(SpotType.TEMPLE))
        assertNull(civicCheckFor(null))
    }
}

class PrivacyTest {
    @Test fun `captions lose contact details`() {
        val c = Privacy.cleanCaption("Call me 98765 43210 or +91-98765-43210, mail a.b@example.com, www.x.in @raju_99 nice tree")
        assertFalse(c.contains("98765"))
        assertFalse(c.contains("example.com"))
        assertFalse(c.contains("www.x.in"))
        assertFalse(c.contains("@raju"))
        assertTrue(c.endsWith("nice tree"))
        assertEquals("Sundar bargad ka ped", Privacy.cleanCaption("  Sundar   bargad\nka ped "))
        assertEquals(Rewards.captionMaxChars, Privacy.cleanCaption("a".repeat(500)).length)
        // Ordinary numbers stay.
        assertEquals("3 laal darwaze", Privacy.cleanCaption("3 laal darwaze"))
    }

    @Test fun `blur box grows and stays inside the image`() {
        val box = Privacy.blurBox(100, 100, 100, 100, 1000, 1000)!!
        assertEquals(listOf(65, 65, 170, 170), box.toList())
        val edge = Privacy.blurBox(0, 0, 100, 100, 120, 120)!!
        assertEquals(listOf(0, 0, 120, 120), edge.toList())
        assertNull(Privacy.blurBox(10, 10, 0, 5, 100, 100))
        assertTrue(Privacy.pixelBlock(30, 30) >= 8)
    }

    @Test fun `feed photos are scaled down`() {
        assertEquals(1.0, Privacy.feedScale(640, 480))
        assertEquals(0.18, Privacy.feedScale(4000, 3000))
    }
}
