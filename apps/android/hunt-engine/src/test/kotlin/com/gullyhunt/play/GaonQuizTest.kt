package com.gullyhunt.play

import com.gullyhunt.engine.ORIGIN
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.haversine
import com.gullyhunt.engine.offset
import com.gullyhunt.engine.spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only. offset(p, east m, north m).
class GaonQuizTest {
    private val chaupal = spot("ch", SpotType.PANCHAYAT_BHAWAN, ORIGIN).copy(name = "Gram Chaupal")
    private val near = spot("bs", SpotType.BUS_STOP, offset(ORIGIN, 0.0, 120.0)).copy(name = "Gaon Bus Stop")
    private val farOnes = listOf(
        spot("k", SpotType.SHOP, offset(ORIGIN, 600.0, 0.0)).copy(name = "Raju Kirana"),
        spot("t", SpotType.TREE, offset(ORIGIN, -700.0, 0.0)).copy(name = "Bada Peepal"),
        spot("p", SpotType.PLAYGROUND, offset(ORIGIN, 0.0, -800.0)).copy(name = "Khel Maidan"),
        spot("m", SpotType.TEMPLE, offset(ORIGIN, 50.0, 0.0)).copy(name = "Shiv Mandir"),
    )
    private val pool = listOf(chaupal, near) + farOnes

    @Test fun `nearest has one fair answer and never uses sacred places`() {
        val s = assertNotNull(nearestStage(chaupal, pool, "q1"))
        assertEquals(AasPassKind.NEAREST, s.kind)
        assertEquals("Gaon Bus Stop", s.answer)
        assertEquals(4, s.options.size)
        assertTrue("Shiv Mandir" !in s.options)
        assertTrue(s.riddleHi.contains("Gram Chaupal") && s.riddleEn.contains("Gram Chaupal"))
        // Every wrong choice is clearly farther than the answer.
        val d0 = haversine(chaupal, near)
        s.options.filter { it != s.answer }.forEach { o ->
            assertTrue(haversine(chaupal, pool.first { it.name == o }) >= d0 + GaonQuizRules.nearestGapMeters)
        }
    }

    @Test fun `nearest gives up when the decoys are almost as close`() {
        val crowded = listOf(chaupal) + (1..5).map { spot("c$it", SpotType.SHOP, offset(ORIGIN, 100.0 + it * 10, 0.0)).copy(name = "Dukaan $it") }
        assertNull(nearestStage(chaupal, crowded, "q2"))
    }

    @Test fun `direction is right and the wrong ones are at least 90 degrees off`() {
        // The bus stop is under 150 m away, so it starts from Raju Kirana (600 m east): the chaupal lies west.
        val s = assertNotNull(directionStage(chaupal, pool, "d1"))
        assertEquals(AasPassKind.DIRECTION, s.kind)
        assertEquals(Direction.W.name, s.answer)
        assertTrue(s.options.none { it in listOf("NW", "SW") })
        assertEquals(4, s.options.toSet().size)
        assertTrue(s.riddleHi.contains("Raju Kirana") && s.riddleHi.contains("Gram Chaupal"))
    }

    @Test fun `no fair direction question when everything is too close`() {
        val tiny = listOf(chaupal, spot("x", SpotType.SHOP, offset(ORIGIN, 60.0, 0.0)).copy(name = "Paas Dukaan"))
        assertNull(directionStage(chaupal, tiny, "d2"))
    }

    @Test fun `friend quiz always has a question, Medium Aas Pass mixes them in`() {
        val q = gaonQuizStage(chaupal, pool, "f1")
        assertTrue(q.answer in q.options)
        val kinds = (1..30).map { i ->
            aasPassStage(PlannedStop(1, StopKind.SPOT, "ch", "Gram Chaupal", SpotType.PANCHAYAT_BHAWAN, chaupal.lat, chaupal.lng, "x", 75), pool, "m$i", com.gullyhunt.engine.Difficulty.MEDIUM).kind
        }.toSet()
        assertTrue(AasPassKind.NAME in kinds && kinds.any { it.isGaonQuiz })
    }
}
