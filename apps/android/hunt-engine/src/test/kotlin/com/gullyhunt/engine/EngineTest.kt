package com.gullyhunt.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// Port of packages/hunt-engine/test/engine.test.ts. Synthetic data only.
class EngineTest {
    private val defaultSpots = scatterSpots(ORIGIN, 80, 2000.0)

    private fun base(
        difficulty: Difficulty = Difficulty.EASY,
        mode: HuntMode = HuntMode.SOLO,
        spots: List<Spot> = defaultSpots,
        origin: LatLng = ORIGIN,
        now: Long = MORNING,
        seed: String? = "test",
        hazards: List<Hazard> = emptyList(),
        visited: Set<String> = emptySet(),
        done: Set<String> = emptySet(),
        crowd: Map<String, Int> = emptyMap(),
    ) = HuntRequest(
        origin = origin, difficulty = difficulty, mode = mode, spots = spots, hazards = hazards,
        visitedSpotIds = visited, doneChallengeIds = done, crowdBySpot = crowd, nowMillis = now, seed = seed,
    )

    private fun ids(r: HuntResult) = r.spots.map { it.id }

    @Test fun `haversine is about 1 km for a 1 km offset`() {
        val d = haversine(ORIGIN, offset(ORIGIN, 1000.0, 0.0))
        assertTrue(d > 990 && d < 1010)
    }

    @Test fun `builds a full easy hunt that follows every leg rule`() {
        val r = generateHunt(base())
        assertTrue(r.ok)
        assertEquals(4, r.spots.size)
        assertEquals(emptyList(), r.relaxations)
        assertTrue(isValidRoute(ORIGIN, r.spots, limitsFor(2000.0, Engine.minLegMeters)))
        r.spots.forEach { assertTrue(haversine(ORIGIN, it) <= 2000) }
        assertEquals(4, ids(r).toSet().size)
    }

    @Test fun `medium and hard give 6 and 8 stops`() {
        val spots = scatterSpots(ORIGIN, 200, 5000.0, 7)
        assertEquals(6, generateHunt(base(difficulty = Difficulty.MEDIUM, spots = spots)).spots.size)
        assertEquals(8, generateHunt(base(difficulty = Difficulty.HARD, spots = spots)).spots.size)
    }

    @Test fun `is deterministic for the same seed and varies with another`() {
        assertEquals(ids(generateHunt(base())), ids(generateHunt(base())))
        assertNotEquals(ids(generateHunt(base())), ids(generateHunt(base(seed = "other"))))
    }

    @Test fun `refuses to generate during curfew at 20_00 IST`() {
        val r = generateHunt(base(now = utc(14, 30)))
        assertFalse(r.ok)
        assertEquals(FailReason.CURFEW, r.reason)
    }

    @Test fun `curfew can be switched off for test builds only by the caller`() {
        val night = utc(14, 30) // 20:00 IST
        assertEquals(FailReason.CURFEW, generateHunt(base(now = night)).reason)
        val r = generateHunt(base(now = night).copy(enforceCurfew = false))
        assertTrue(r.ok)
        assertEquals(4, r.spots.size)
        assertTrue(generateHunt(base(now = utc(13, 25)).copy(enforceCurfew = false)).ok) // 18:55 IST
    }

    @Test fun `curfew covers 19_00 to 06_00 IST`() {
        assertTrue(isCurfew(utc(13, 30)))   // 19:00 IST
        assertTrue(isCurfew(utc(0, 29)))    // 05:59 IST
        assertFalse(isCurfew(utc(0, 30)))   // 06:00 IST
        assertFalse(isCurfew(utc(13, 29)))  // 18:59 IST
    }

    @Test fun `never uses private, reported or unverified spots`() {
        val spots = defaultSpots.mapIndexed { i, s ->
            when (i % 4) {
                1 -> s.copy(isPrivate = true)
                2 -> s.copy(status = SpotStatus.CANDIDATE)
                3 -> s.copy(openReports = 2)
                else -> s.copy(isReligious = true, religiousApproved = i % 8 == 0)
            }
        }
        for (s in generateHunt(base(spots = spots)).spots) {
            assertFalse(s.isPrivate)
            assertEquals(SpotStatus.VERIFIED, s.status)
            assertTrue(s.openReports < 2)
        }
    }

    @Test fun `religious approval switch`() {
        val spots = scatterSpots(ORIGIN, 40, 2000.0).mapIndexed { i, s ->
            s.copy(isReligious = true, religiousApproved = i % 4 == 0)
        }
        val opts = FilterOptions(ORIGIN, 2000.0, emptyList(), emptySet(), false)
        val strict = filterSpots(spots, opts.copy(requireReligiousApproval = true))
        assertTrue(strict.usable.all { it.religiousApproved })
        assertTrue(strict.stats.religiousUnapproved > 0)
        val open = filterSpots(spots, opts.copy(requireReligiousApproval = false))
        assertEquals(0, open.stats.religiousUnapproved)
        assertTrue(open.usable.size > strict.usable.size)
        assertEquals(Engine.requireReligiousApproval, filterSpots(spots, opts).stats.religiousUnapproved > 0)
    }

    @Test fun `keeps away from hazards`() {
        val highway = Hazard("nh", HazardKind.HIGHWAY, listOf(offset(ORIGIN, -3000.0, 500.0), offset(ORIGIN, 3000.0, 500.0)))
        val r = generateHunt(base(hazards = listOf(highway)))
        assertTrue(r.filterStats.nearHazard > 0)
        val lineLat = offset(ORIGIN, 0.0, 500.0).lat
        r.spots.forEach { assertTrue(abs((it.lat - lineLat) * 111_320) >= Engine.hazardBufferMeters - 1) }
    }

    @Test fun `avoids visited spots when there are enough others`() {
        val first = ids(generateHunt(base()))
        val second = ids(generateHunt(base(visited = first.toSet())))
        assertTrue(second.none { it in first })
    }

    @Test fun `expands the radius when the near area is empty`() {
        val spots = scatterSpots(ORIGIN, 120, 3000.0, 3).filter { haversine(ORIGIN, it) > 1600 }
        val r = generateHunt(base(spots = spots))
        assertTrue(Relaxation.EXPANDED_RADIUS in r.relaxations)
        assertTrue(r.radiusUsedMeters > 2000)
    }

    @Test fun `fills with photo challenges when the village has almost no spots`() {
        val r = generateHunt(base(spots = listOf(spot("only", SpotType.TREE, offset(ORIGIN, 400.0, 0.0)))))
        assertTrue(r.ok)
        assertEquals(4, r.stops.size)
        assertEquals(3, r.stops.count { it is HuntStop.ChallengeStop })
        assertTrue(Relaxation.FILLED_WITH_CHALLENGES in r.relaxations)
        assertEquals(listOf(1, 2, 3, 4), r.stops.map { it.order })
    }

    @Test fun `never adds a challenge for the same thing as a spot in the hunt`() {
        val used = setOf(SpotType.WATER_TANK, SpotType.HAND_PUMP, SpotType.TREE)
        for (k in 0L until 20L) {
            val picked = pickChallenges(7, createRng(k), used).map { it.id }
            assertEquals(7, picked.size)
            assertTrue("water_tank" !in picked && "hand_pump" !in picked && "big_tree" !in picked)
        }
        val tank = spot("tank", SpotType.WATER_TANK, offset(ORIGIN, 600.0, 0.0))
        for (k in 0 until 20) {
            val r = generateHunt(base(spots = listOf(tank), seed = k.toString()))
            assertTrue(r.stops.none { it is HuntStop.ChallengeStop && it.challenge.id == "water_tank" })
        }
    }

    @Test fun `has a big enough challenge bank with unique ids and both languages`() {
        assertTrue(GENERIC_CHALLENGES.size >= 40)
        assertEquals(GENERIC_CHALLENGES.size, GENERIC_CHALLENGES.map { it.id }.toSet().size)
        GENERIC_CHALLENGES.forEach { assertTrue(it.hi.isNotEmpty() && it.en.isNotEmpty() && it.verifyLabel.isNotEmpty()) }
    }

    @Test fun `does not repeat challenges a player already did until the bank runs out`() {
        val done = mutableListOf<String>()
        repeat(GENERIC_CHALLENGES.size / 4) { k ->
            val r = generateHunt(base(spots = emptyList(), seed = k.toString(), done = done.toSet()))
            r.stops.filterIsInstance<HuntStop.ChallengeStop>().forEach {
                assertTrue(it.challenge.id !in done)
                done.add(it.challenge.id)
            }
        }
        val all = GENERIC_CHALLENGES.map { it.id }.toSet()
        assertEquals(4, generateHunt(base(spots = emptyList(), done = all)).stops.size)
    }

    @Test fun `spreads players away from a crowded spot, but daily mode ignores the crowd`() {
        val spots = listOf(spot("busy", SpotType.SCHOOL, offset(ORIGIN, 600.0, 0.0)), spot("quiet", SpotType.SCHOOL, offset(ORIGIN, -600.0, 0.0)))
        var busyFirst = 0
        var busyFirstNoCrowd = 0
        for (k in 0 until 100) {
            if (generateHunt(base(spots = spots, seed = "$k", crowd = mapOf("busy" to 10))).spots.firstOrNull()?.id == "busy") busyFirst++
            if (generateHunt(base(spots = spots, seed = "$k")).spots.firstOrNull()?.id == "busy") busyFirstNoCrowd++
        }
        assertTrue(busyFirst < busyFirstNoCrowd)
        assertTrue(busyFirst < 30)

        val center = LatLng(26.475, 80.325)
        val daily = scatterSpots(center, 150, 5000.0, 11)
        val crowded = daily.withIndex().associate { (i, s) -> s.id to if (i % 3 == 0) 10 else 0 }
        val a = generateHunt(base(mode = HuntMode.DAILY, spots = daily, origin = center))
        val b = generateHunt(base(mode = HuntMode.DAILY, spots = daily, origin = center, crowd = crowded))
        assertEquals(ids(a), ids(b))
    }

    @Test fun `works with zero spots`() {
        val r = generateHunt(base(spots = emptyList()))
        assertTrue(r.ok)
        assertTrue(r.stops.all { it is HuntStop.ChallengeStop })
        assertEquals(0, r.totalMeters)
    }

    @Test fun `daily challenge is objects only, solo and team use places`() {
        val center = LatLng(26.475, 80.325)
        val spots = scatterSpots(center, 150, 5000.0, 11)
        val daily = generateHunt(base(mode = HuntMode.DAILY, spots = spots, origin = center))
        assertTrue(daily.ok)
        assertEquals(4, daily.stops.size)
        assertTrue(daily.stops.all { it is HuntStop.ChallengeStop })
        assertEquals(0, daily.totalMeters)
        assertEquals(4, generateHunt(base(mode = HuntMode.SOLO, spots = spots, origin = center)).spots.size)
        assertEquals(4, generateHunt(base(mode = HuntMode.TEAM, spots = spots, origin = center)).spots.size)
    }

    @Test fun `daily mode gives the same hunt to two players in the same cell`() {
        val center = LatLng(26.475, 80.325)
        val spots = scatterSpots(center, 150, 5000.0, 11)
        val a = generateHunt(base(mode = HuntMode.DAILY, spots = spots, origin = offset(center, 100.0, 100.0), seed = "x"))
        val b = generateHunt(base(mode = HuntMode.DAILY, spots = spots, origin = offset(center, 900.0, -700.0), seed = "y"))
        assertEquals(center.lat, a.start.lat, 1e-9)
        assertEquals(center.lng, a.start.lng, 1e-9)
        assertEquals(a.start, b.start)
        assertEquals(a.stops, b.stops)
    }

    @Test fun `never ends a short route far from home`() {
        val spots = listOf(2400.0, 3200.0, 4000.0).mapIndexed { i, d -> spot("line$i", SpotType.TREE, offset(ORIGIN, 0.0, d)) }
        val r = generateHunt(base(spots = spots))
        assertTrue(r.ok)
        val limits = limitsFor(r.radiusUsedMeters.toDouble(), Engine.relaxedMinLegMeters)
        r.spots.lastOrNull()?.let { assertTrue(haversine(it, ORIGIN) <= limits.maxReturn) }
        assertEquals(4, r.stops.size)
    }

    @Test fun `keeps every difficulty within its walking cap`() {
        for (d in Difficulty.entries) for (k in 1L..10L) {
            val r = generateHunt(base(difficulty = d, spots = scatterSpots(ORIGIN, 200, 5000.0, k), seed = "$k"))
            assertTrue(r.ok)
            assertTrue(r.totalMeters <= preset(d).maxLoopMeters)
        }
    }

    @Test fun `keeps an easy hunt easy in a thin area`() {
        val near = (0 until 3).map { i ->
            spot("near$i", SpotType.SCHOOL, offset(ORIGIN, 1000 * cos(i * 0.4), 1000 * sin(i * 0.4)))
        }
        val far = scatterSpots(ORIGIN, 150, 3000.0, 5).filter { haversine(ORIGIN, it) > 2200 }
        val r = generateHunt(base(spots = near + far))
        assertTrue(r.ok)
        assertEquals(4, r.stops.size)
        assertTrue(r.totalMeters <= preset(Difficulty.EASY).maxLoopMeters)
        val limits = limitsFor(r.radiusUsedMeters.toDouble(), Engine.relaxedMinLegMeters, preset(Difficulty.EASY).maxLoopMeters.toDouble())
        assertTrue(isValidRoute(ORIGIN, r.spots, limits))
    }

    @Test fun `refuses a hunt that would end after curfew (start 18_55 IST)`() {
        val r = generateHunt(base(now = utc(13, 25)))
        assertFalse(r.ok)
        assertEquals(FailReason.ENDS_AFTER_CURFEW, r.reason)
        assertTrue(r.estimatedMinutes > 0)
        assertEquals(emptyList(), r.stops)
    }

    @Test fun `allows a hunt that finishes before the curfew buffer (15_00 IST)`() {
        assertTrue(generateHunt(base(now = utc(9, 30))).ok)
    }

    @Test fun `reports a plausible time estimate`() {
        val r = generateHunt(base())
        assertTrue(r.estimatedMinutes in 21..119)
    }

    @Test fun `regional challenge packs extend the pool without changing default picks`() {
        val pack = listOf(
            GenericChallenge("pack_charpai", "Ek charpai dhundho", "Find a charpai", "charpai"),
            GenericChallenge(GENERIC_CHALLENGES[0].id, "dup", "dup", "dup"),
        )
        val all = GENERIC_CHALLENGES.size + 1
        val withPack = pickChallenges(all, createRng("pack"), extra = pack).map { it.id }
        assertTrue("pack_charpai" in withPack)
        assertEquals(all, withPack.toSet().size) // duplicate id ignored
        assertTrue(withPack.none { it == "dup" })
        assertEquals(
            pickChallenges(4, createRng("same")).map { it.id },
            pickChallenges(4, createRng("same"), extra = emptyList()).map { it.id },
        )
        val r = generateHunt(HuntRequest(ORIGIN, Difficulty.EASY, HuntMode.SOLO, emptyList(), extraChallenges = pack, nowMillis = MORNING, seed = "p"))
        assertTrue(r.ok)
    }
}
