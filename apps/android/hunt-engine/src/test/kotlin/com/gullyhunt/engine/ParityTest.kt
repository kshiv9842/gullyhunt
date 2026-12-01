package com.gullyhunt.engine

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Same input → same hunt as the TypeScript engine (packages/hunt-engine).
 * Golden values were printed by the TS engine on 17 Nov 2026. If you change an engine
 * rule on purpose, change it in both engines and regenerate these values.
 */
class ParityTest {
    private fun stopIds(r: HuntResult) = r.stops.joinToString(",") {
        when (it) {
            is HuntStop.SpotStop -> it.spot.id
            is HuntStop.ChallengeStop -> "c:${it.challenge.id}"
        }
    }

    @Test fun `rng and hash match TypeScript bit for bit`() {
        val r = createRng("gullyhunt")
        assertEquals(listOf(0.39047697000205517, 0.5876874106470495, 0.29087254242040217), listOf(r.next(), r.next(), r.next()))
        assertEquals(2018566506L, hashString("daily:529_1606:easy:2026-11-17"))
        val s0 = scatterSpots(ORIGIN, 80, 2000.0)[0]
        assertEquals(26.450244538075015, s0.lat)
        assertEquals(80.34588810408236, s0.lng)
    }

    @Test fun `hunts match TypeScript`() {
        val spots = scatterSpots(ORIGIN, 80, 2000.0)
        val big = scatterSpots(ORIGIN, 200, 5000.0, 7)
        fun hunt(d: Difficulty, s: List<Spot>, seed: String) =
            generateHunt(HuntRequest(ORIGIN, d, HuntMode.SOLO, s, nowMillis = MORNING, seed = seed))

        val easy = hunt(Difficulty.EASY, spots, "test")
        assertEquals("s72,s74,s57,s21", stopIds(easy))
        assertEquals(2634, easy.totalMeters)
        assertEquals(55, easy.estimatedMinutes)

        val medium = hunt(Difficulty.MEDIUM, big, "golden-1")
        assertEquals("s189,s129,s134,s168,s154,s195", stopIds(medium))
        assertEquals(5292, medium.totalMeters)

        val hard = hunt(Difficulty.HARD, big, "golden-2")
        assertEquals("s131,s19,s84,s7,s166,s72,s129,s157", stopIds(hard))
        assertEquals(7594, hard.totalMeters)

        val thin = hunt(Difficulty.EASY, spots.take(3), "thin")
        assertEquals("s1,c:round_thing,s0,c:green_window", stopIds(thin))
        assertEquals(
            listOf(Relaxation.EXPANDED_RADIUS, Relaxation.ALLOWED_VISITED_SPOTS, Relaxation.RELAXED_MIN_LEG, Relaxation.FILLED_WITH_CHALLENGES),
            thin.relaxations,
        )

        val daily = generateHunt(
            HuntRequest(LatLng(26.47, 80.33), Difficulty.EASY, HuntMode.DAILY, scatterSpots(LatLng(26.475, 80.325), 150, 5000.0, 11), nowMillis = MORNING),
        )
        assertEquals("daily:529_1606:easy:2026-11-17", daily.seedUsed)
        assertEquals("c:wall_slogan,c:wall_clock,c:flower_pot,c:e_rickshaw", stopIds(daily))
    }
}
