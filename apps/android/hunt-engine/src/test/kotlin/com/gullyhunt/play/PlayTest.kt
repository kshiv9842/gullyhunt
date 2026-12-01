package com.gullyhunt.play

import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.HuntMode
import com.gullyhunt.engine.HuntRequest
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.MORNING
import com.gullyhunt.engine.ORIGIN
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.generateHunt
import com.gullyhunt.engine.offset
import com.gullyhunt.engine.scatterSpots
import com.gullyhunt.engine.spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only.
class PlayTest {
    @Test fun `hints cost points but a stop never drops below the floor`() {
        assertEquals(100L, pointsAfterHints(100, 0))
        assertEquals(75L, pointsAfterHints(100, 1))
        assertEquals(50L, pointsAfterHints(100, 2))
        assertEquals(PlayRules.minStopPoints, pointsAfterHints(100, 3))
        assertEquals(PlayRules.minStopPoints, pointsAfterHints(50, 2))
        assertEquals(PlayRules.minStopPoints, pointsAfterHints(100, 99))
    }

    @Test fun `warmth uses bands, and on-fire matches the check-in radius`() {
        assertEquals(Warmth.ON_FIRE, Warmth.of(Engine.checkinRadiusMeters))
        assertEquals(Warmth.HOT, Warmth.of(101.0))
        assertEquals(Warmth.WARM, Warmth.of(400.0))
        assertEquals(Warmth.COOL, Warmth.of(900.0))
        assertEquals(Warmth.COLD, Warmth.of(5000.0))
    }

    @Test fun `compass directions`() {
        assertEquals(Direction.N, Direction.between(ORIGIN, offset(ORIGIN, 0.0, 500.0)))
        assertEquals(Direction.E, Direction.between(ORIGIN, offset(ORIGIN, 500.0, 0.0)))
        assertEquals(Direction.SW, Direction.between(ORIGIN, offset(ORIGIN, -400.0, -400.0)))
        assertEquals(Direction.NW, Direction.between(ORIGIN, offset(ORIGIN, -400.0, 400.0)))
    }

    @Test fun `camera unlocks only within 100 m with a good GPS fix and never in curfew`() {
        val target = offset(ORIGIN, 0.0, 80.0)
        assertNull(checkinBlock(ORIGIN, 10.0, target, curfew = false))
        assertEquals(CheckinBlock.TOO_FAR, checkinBlock(ORIGIN, 10.0, offset(ORIGIN, 0.0, 150.0), false))
        assertEquals(CheckinBlock.GPS_INACCURATE, checkinBlock(ORIGIN, 80.0, target, false))
        assertEquals(CheckinBlock.NO_FIX, checkinBlock(null, null, target, false))
        assertEquals(CheckinBlock.CURFEW, checkinBlock(ORIGIN, 10.0, target, true))
        // Location-free challenge: no geofence, still no curfew play.
        assertNull(checkinBlock(null, null, null, false))
        assertEquals(CheckinBlock.CURFEW, checkinBlock(null, null, null, true))
        // Fake GPS never unlocks a place (challenges have no place, so they're unaffected).
        assertEquals(CheckinBlock.MOCK_LOCATION, checkinBlock(ORIGIN, 5.0, target, false, mockLocation = true))
        assertNull(checkinBlock(null, null, null, false, mockLocation = true))
    }

    @Test fun `plans stops from an engine hunt with real coordinates and points`() {
        val r = generateHunt(HuntRequest(ORIGIN, Difficulty.EASY, HuntMode.SOLO, scatterSpots(ORIGIN, 80, 2000.0), nowMillis = MORNING, seed = "test"))
        val stops = planStops(r)
        assertEquals(4, stops.size)
        assertEquals(listOf(1, 2, 3, 4), stops.map { it.order })
        stops.forEach {
            assertEquals(StopKind.SPOT, it.kind)
            assertEquals(PlayRules.spotPoints, it.points)
            assertTrue(it.lat != 0.0)
        }
        val thin = generateHunt(HuntRequest(ORIGIN, Difficulty.EASY, HuntMode.SOLO, listOf(spot("t", SpotType.TREE, offset(ORIGIN, 400.0, 0.0))), nowMillis = MORNING))
        val planned = planStops(thin)
        assertEquals(3, planned.count { it.kind == StopKind.CHALLENGE })
        planned.filter { it.kind == StopKind.CHALLENGE }.forEach { assertEquals(PlayRules.challengePoints, it.points) }
    }

    @Test fun `template riddles never reveal the spot name and differ between players`() {
        val names = listOf("Shiv Mandir", "Prathmik Vidyalaya Nagla Bhoj", "Gupta Kirana Store", "Bargad Baba")
        for (type in SpotType.entries) for (name in names) for (seed in 1..10) {
            val c = templateClue(type, name, "seed$seed")
            assertFalse(revealsName(c.riddleHi, name), "$type/$name: ${c.riddleHi}")
            assertFalse(revealsName(c.riddleEn, name), "$type/$name: ${c.riddleEn}")
            assertTrue(c.hintHi.contains(nameShape(name)))
            assertFalse(revealsName(c.hintHi, name), "hint reveals: ${c.hintHi}")
        }
        val texts = (1..20).map { templateClue(SpotType.TEMPLE, "Shiv Mandir", "player$it").riddleEn }.toSet()
        assertTrue(texts.size >= 2)
    }

    @Test fun `hints tell look-alike places apart`() {
        assertEquals("क… ज… स…", nameShape("कान्हा जनरल स्टोर"))
        assertEquals("S… K…", nameShape("Sharma Kirana"))
        assertTrue(nameShape("Sharma Kirana") != nameShape("Sai General Store"))
        assertEquals("", nameShape("  "))
        assertTrue(templateClue(SpotType.SHOP, "Sai General Store", "x").hintEn.contains("3 word"))
        assertEquals(DistanceBand.UNDER_100, DistanceBand.of(80.0))
        assertEquals(DistanceBand.UNDER_2K, DistanceBand.of(1900.0))
        assertEquals(DistanceBand.FAR, DistanceBand.of(2500.0))
    }

    @Test fun `revealsName catches an AI riddle that gives the answer away`() {
        assertTrue(revealsName("Go to Gupta's shop near the chowk", "Gupta Kirana Store"))
        assertTrue(revealsName("Bhole Shiv ka ghar dhundho", "Shiv Mandir"))
        assertFalse(revealsName("Find the temple with the big bell", "Shiv Mandir"))
        assertFalse(revealsName("anything", ""))
    }

    @Test fun `start location is never moved by planning`() {
        val r = generateHunt(HuntRequest(LatLng(27.45, 77.70), Difficulty.EASY, HuntMode.SOLO, emptyList(), nowMillis = MORNING))
        assertEquals(LatLng(27.45, 77.70), r.start)
    }
}
