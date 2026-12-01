package com.gullyhunt.play

import com.gullyhunt.engine.ORIGIN
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.offset
import com.gullyhunt.engine.spot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only.
class EmpireTest {
    // 2026-11-20 00:00 UTC
    private val nov20Utc = 1_795_132_800_000L
    private val h = 3_600_000L
    private fun ist(hour: Double) = nov20Utc + (hour * h).toLong() - (5.5 * h).toLong() // hour IST on 20 Nov

    @Test fun `sacred places, schools and water are locked, others open`() {
        val lands = empireLands(
            listOf(
                spot("t", SpotType.TEMPLE, offset(ORIGIN, 100.0, 0.0)),
                spot("s", SpotType.SCHOOL, offset(ORIGIN, 120.0, 0.0)),
                spot("p", SpotType.HAND_PUMP, offset(ORIGIN, 130.0, 0.0)),
                spot("b", SpotType.BUS_STOP, offset(ORIGIN, 140.0, 0.0)),
                spot("far", SpotType.TREE, offset(ORIGIN, 5000.0, 0.0)),
            ),
            emptyList(), ORIGIN,
        )
        assertEquals(listOf("t", "s", "p", "b"), lands.map { it.spot.id })
        assertEquals(listOf(true, true, true, false), lands.map { it.closed })
    }

    @Test fun `land id is safe for the database`() {
        assertEquals("L_osm_node_123", landIdFor(spot("osm:node/123", SpotType.SHOP, ORIGIN)))
    }

    @Test fun `the day starts at 6 AM IST`() {
        assertEquals("2026-11-19", empireDayKey(ist(5.9)))
        assertEquals("2026-11-20", empireDayKey(ist(6.0)))
        assertEquals("2026-11-20", empireDayKey(ist(23.5)))
        assertEquals("2026-11-20", empireDayKey(ist(29.0))) // 05:00 on the 21st
        assertEquals(ist(19.0), empireDayEndMillis("2026-11-20"))
        assertEquals("2024-03-01", empireDayKey(1_709_272_800_000L)) // 2024-03-01 06:00 UTC, leap year
    }

    private val land = EmpireLand(spot("b", SpotType.BUS_STOP, ORIGIN), "L_b", closed = false, meters = 50)

    @Test fun `claim rules`() {
        val now = ist(10.0)
        assertNull(claimBlock(land, null, "me", now, curfew = false))
        assertEquals(ClaimBlock.CLOSED, claimBlock(land.copy(closed = true), null, "me", now, false))
        assertEquals(ClaimBlock.NIGHT, claimBlock(land, null, "me", now, curfew = true))
        val rival = LandState("them", "#1E3A8A", now - h, shieldUntilMillis(now - h), "2026-11-20")
        assertEquals(ClaimBlock.SHIELDED, claimBlock(land, rival, "me", now, false))
        assertEquals(180, shieldLeftMinutes(rival, now))
        assertNull(claimBlock(land, rival, "me", now + 3 * h, false))
        assertEquals(ClaimBlock.ALREADY_YOURS, claimBlock(land, rival.copy(ownerTag = "me"), "me", now + 5 * h, false))
    }

    @Test fun `tags are private and colours come from them`() {
        val tag = newOwnerTag(Random(1))
        assertTrue(tag.matches(Regex("^[0-9a-f]{16}$")))
        assertTrue(colorForTag(tag) in EmpireRules.COLORS)
        assertEquals(colorForTag(tag), colorForTag(tag))
    }

    private fun rec(land: String, at: Long, whole: Boolean = false, d: EmpireDifficulty = EmpireDifficulty.EASY) =
        FlagRecord("2026-11-20", land, at, took = false, wholeDay = whole, difficulty = d, id = "${land}_$at")

    @Test fun `saga from Baaghi to Nayak in Easy`() {
        val p1 = empireProgress(listOf(rec("L_chowk", 1)), setOf("L_chowk"))
        assertEquals(EmpireRank.BAAGHI, p1.rank)
        assertEquals(EmpireRank.STRUGGLER, p1.next)

        // Took someone else's land: not Struggler. Won the same land back: Struggler.
        val took = rec("L_tree", 2).copy(took = true)
        assertEquals(EmpireRank.BAAGHI, empireProgress(listOf(rec("L_chowk", 1), took), setOf("L_tree")).rank)
        val back = listOf(rec("L_chowk", 1), took, rec("L_chowk", 3))
        val p2 = empireProgress(back, setOf("L_chowk", "L_tree"))
        assertEquals(EmpireRank.STRUGGLER, p2.rank)
        assertEquals(EmpireRank.MALIK, p2.next)

        val bus = rec("L_bus", 4, whole = true)
        val p3 = empireProgress(back + bus, setOf("L_bus", "L_tree"))
        assertEquals(EmpireRank.MALIK, p3.rank)
        assertEquals("L_bus", p3.capitalLandId)
        assertEquals(1, p3.extraLands)
        assertEquals(EmpireRank.MALIK, rankUp(p2, p3))
        assertEquals(EmpireRank.NAYAK, p3.next)

        val p4 = empireProgress(back + bus, setOf("L_bus", "L_tree", "L_chowk"))
        assertEquals(EmpireRank.NAYAK, p4.rank)
        assertNull(p4.next)
    }

    @Test fun `each difficulty has its own crown, lands don't mix`() {
        val hard = EmpireDifficulty.HARD
        val h = listOf(rec("L_a", 1, whole = true, d = hard), rec("L_b", 2, d = hard), rec("L_c", 3, d = EmpireDifficulty.EASY))
        // 2 Hard + 1 Easy is not a Hard crown.
        assertEquals(EmpireRank.MALIK, empireProgress(h, setOf("L_a", "L_b", "L_c"), hard).rank)
        val p = empireProgress(h + rec("L_d", 4, d = hard), setOf("L_a", "L_b", "L_c", "L_d"), hard)
        assertEquals(EmpireRank.MAHARAJA, p.rank)
        assertTrue(EmpireRank.NAYAK !in p.done)
        val e = EmpireDifficulty.EXPAND
        val x = listOf(rec("L_x", 1, whole = true, d = e), rec("L_y", 2, d = e), rec("L_z", 3, d = e))
        assertEquals(EmpireRank.SAMRAT, empireProgress(x, setOf("L_x", "L_y", "L_z"), e).rank)
        assertEquals(EmpireRank.RAJA, EmpireDifficulty.MEDIUM.crown)
    }

    @Test fun `difficulty sets the radius, Expand is Hard plus 3 km`() {
        val near = spot("near", SpotType.BUS_STOP, offset(ORIGIN, 400.0, 0.0))
        val mid = spot("mid", SpotType.SHOP, offset(ORIGIN, 1800.0, 0.0))
        val far = spot("far", SpotType.TREE, offset(ORIGIN, 4500.0, 0.0))
        fun ids(d: EmpireDifficulty) = empireLands(listOf(near, mid, far), emptyList(), ORIGIN, d).map { it.spot.id }
        assertEquals(listOf("near"), ids(EmpireDifficulty.EASY))
        assertEquals(listOf("near", "mid"), ids(EmpireDifficulty.HARD))
        assertEquals(listOf("near", "mid", "far"), ids(EmpireDifficulty.EXPAND))
        assertEquals(EmpireDifficulty.HARD.radiusMeters + 3000, EmpireDifficulty.EXPAND.radiusMeters)
        assertEquals(EmpireDifficulty.EASY, EmpireDifficulty.fromWire(null))
        assertEquals("L_b_3", flagIdFor("L_b", 3))
    }

    @Test fun `losing the capital loses the crown but not the past chapters`() {
        val r = listOf(rec("L_a", 1, whole = true), rec("L_b", 2), rec("L_c", 3))
        assertEquals(EmpireRank.NAYAK, empireProgress(r, setOf("L_a", "L_b", "L_c")).rank)
        val p = empireProgress(r, setOf("L_b", "L_c"))
        assertEquals(EmpireRank.MALIK, p.rank)
        assertNull(p.capitalLandId)
    }

    @Test fun `whole day only for the same claim, after 7 PM`() {
        val rec = FlagRecord("2026-11-20", "L_b", ist(10.0), took = false, wholeDay = false)
        val mine = LandState("me", "#8B1A1A", ist(10.0), shieldUntilMillis(ist(10.0)), "2026-11-20")
        assertFalse(canMarkWholeDay(rec, mine, "me", ist(18.9)))
        assertTrue(canMarkWholeDay(rec, mine, "me", ist(19.0)))
        assertFalse(canMarkWholeDay(rec, mine.copy(ownerTag = "them"), "me", ist(20.0)))
        assertFalse(canMarkWholeDay(rec, mine.copy(claimedAtMs = ist(15.0)), "me", ist(20.0)))
    }

    @Test fun `the name stays hidden until the flag is up`() {
        assertFalse(landNameVisible(LandStatus.FREE))
        assertFalse(landNameVisible(LandStatus.RIVAL))
        assertTrue(landNameVisible(LandStatus.MINE))
        assertTrue(landNameVisible(LandStatus.CLOSED))
    }

    @Test fun `a Location check-in at an open place raises a flag, never from home or at sacred places`() {
        assertTrue(huntCheckinRaisesFlag(SpotType.BUS_STOP, false, HuntRoute.LOCATION))
        assertFalse(huntCheckinRaisesFlag(SpotType.BUS_STOP, false, HuntRoute.AAS_PASS))
        assertFalse(huntCheckinRaisesFlag(SpotType.TEMPLE, false, HuntRoute.LOCATION))
        assertFalse(huntCheckinRaisesFlag(SpotType.WELL, false, HuntRoute.LOCATION))
        assertFalse(huntCheckinRaisesFlag(null, true, HuntRoute.LOCATION))
        assertEquals(EmpireDifficulty.EXPAND, empireDifficultyOf(com.gullyhunt.engine.Difficulty.EXPAND))
        assertEquals(EmpireDifficulty.EASY, empireDifficultyOf(null))
    }

    @Test fun `places are worth more the farther the hunt goes`() {
        assertEquals(listOf(50L, 75L, 100L, 150L), com.gullyhunt.engine.Difficulty.entries.map { spotPointsFor(it) })
        assertEquals(PlayRules.spotPoints, spotPointsFor(null))
        assertEquals(PlayRules.minStopPoints, pointsAfterHints(spotPointsFor(com.gullyhunt.engine.Difficulty.EASY), 1))
    }
}
