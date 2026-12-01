package com.gullyhunt.play

import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.ORIGIN
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.offset
import com.gullyhunt.engine.spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Synthetic data only.
class AasPassTest {
    private fun stop(name: String, type: SpotType?, kind: StopKind = StopKind.SPOT) =
        PlannedStop(1, kind, "s:$name", name, type, 0.0, 0.0, type?.wire ?: "x", PlayRules.spotPoints)

    private val pool = listOf(
        spot("a", SpotType.SHOP, offset(ORIGIN, 100.0, 0.0)).copy(name = "Raju Kirana"),
        spot("b", SpotType.TREE, offset(ORIGIN, 200.0, 0.0)).copy(name = "Bada Peepal"),
        spot("c", SpotType.PLAYGROUND, offset(ORIGIN, 300.0, 0.0)).copy(name = "Khel Maidan"),
        spot("d", SpotType.TEMPLE, offset(ORIGIN, 150.0, 0.0)).copy(name = "Shiv Mandir"),
        spot("e", SpotType.SCHOOL, offset(ORIGIN, 250.0, 0.0)).copy(name = "Prathmik Vidyalaya"),
        spot("f", SpotType.BUS_STOP, offset(ORIGIN, 50.0, 0.0)).copy(name = "Gaon Bus Stop"),
    )

    @Test fun `Easy asks the kind of place, and the answer is the stop's own kind`() {
        val s = aasPassStage(stop("Gram Panchayat Bhawan", SpotType.PANCHAYAT_BHAWAN), pool, "e1", Difficulty.EASY)
        assertEquals(AasPassKind.TYPE, s.kind)
        assertEquals(SpotType.PANCHAYAT_BHAWAN.name, s.answer)
        assertEquals(4, s.options.toSet().size)
        assertTrue(s.answer in s.options)
        // Its own riddle is used (the stop's), not a random one.
        assertTrue(s.riddleHi.isBlank())
    }

    @Test fun `Medium names nearby places with their kind, same-kind decoys show the first letters`() {
        val s = aasPassStage(stop("Gaon Bus Stop", SpotType.BUS_STOP), pool, "seed1", Difficulty.MEDIUM)
        assertEquals(AasPassKind.NAME, s.kind)
        assertEquals(4, s.options.size)
        assertEquals(4, s.optionKinds.size)
        assertEquals(SpotType.BUS_STOP.name, s.optionKinds[s.options.indexOf("Gaon Bus Stop")])
        assertFalse("Shiv Mandir" in s.options || "Prathmik Vidyalaya" in s.options)
        assertFalse(s.showShape)
        assertEquals(s, aasPassStage(stop("Gaon Bus Stop", SpotType.BUS_STOP), pool, "seed1", Difficulty.MEDIUM))

        val shops = (1..5).map { spot("k$it", SpotType.SHOP, offset(ORIGIN, 100.0 * it, 0.0)).copy(name = "Kirana $it") }
        val h = aasPassStage(stop("Saini Mobile", SpotType.SHOP), shops + pool, "seed3", Difficulty.HARD)
        assertTrue(h.optionKinds.all { it == SpotType.SHOP.name })
        assertTrue(h.showShape)
    }

    @Test fun `a place of an unclear kind is never the Easy answer`() {
        val s = aasPassStage(stop("Sainik Kalyan Karyalay", SpotType.OTHER), pool, "o1", Difficulty.EASY)
        assertTrue(s.answer != SpotType.OTHER.name)
        assertTrue(s.riddleHi.isNotBlank())
    }

    @Test fun `only townhalls named like a panchayat are panchayat bhawans`() {
        assertTrue(com.gullyhunt.spots.looksLikePanchayat("Gram Panchayat Bhawan Mai"))
        assertTrue(com.gullyhunt.spots.looksLikePanchayat("ग्राम पंचायत भवन"))
        assertFalse(com.gullyhunt.spots.looksLikePanchayat("UP Purv Sainik Kalyan Nigam Karyalay"))
    }

    @Test fun `sacred places, schools, challenges and thin areas get a generic riddle`() {
        listOf(
            aasPassStage(stop("Shiv Mandir", SpotType.TEMPLE), pool, "x"),
            aasPassStage(stop("Prathmik Vidyalaya", SpotType.SCHOOL), pool, "x"),
            aasPassStage(stop("Something blue", null, StopKind.CHALLENGE), pool, "x"),
        ).forEach { s ->
            assertEquals(AasPassKind.TYPE, s.kind)
            assertEquals(4, s.options.size)
            assertTrue(s.options.all { o -> SpotType.valueOf(o) in AasPassRules.GENERIC_TYPES })
            assertTrue(s.answer in s.options)
            assertTrue(s.riddleHi.isNotBlank() && s.riddleEn.isNotBlank())
        }
        // Too few nearby places for names: ask the stop's own kind instead.
        val thin = aasPassStage(stop("Gaon Bus Stop", SpotType.BUS_STOP), pool.take(2), "x")
        assertEquals(AasPassKind.TYPE, thin.kind)
        assertEquals(SpotType.BUS_STOP.name, thin.answer)
    }

    @Test fun `each wrong pick removes one wrong choice, the answer always stays`() {
        val s = aasPassStage(stop("Gaon Bus Stop", SpotType.BUS_STOP), pool, "seed2", Difficulty.MEDIUM)
        assertEquals(4, aasPassVisible(s, 0).size)
        assertEquals(3, aasPassVisible(s, 1).size)
        assertEquals(listOf(s.answer), aasPassVisible(s, 3))
        assertEquals(listOf(s.answer), aasPassVisible(s, 9))
        assertTrue(aasPassCorrect(s, s.answer))
        assertFalse(aasPassCorrect(s, s.options.first { it != s.answer }))
        // Same points rule as hints: 3 mistakes still leave the minimum.
        assertEquals(PlayRules.minStopPoints, pointsAfterHints(PlayRules.spotPoints, 3))
    }

    @Test fun `old hunts default to the Location route`() {
        assertEquals(HuntRoute.LOCATION, HuntRoute.fromWire(null))
        assertEquals(HuntRoute.AAS_PASS, HuntRoute.fromWire("AAS_PASS"))
    }
}
