package com.gullyhunt.play

import com.gullyhunt.engine.Hazard
import com.gullyhunt.engine.HazardKind
import com.gullyhunt.engine.ORIGIN
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.offset
import com.gullyhunt.engine.spot
import com.gullyhunt.engine.haversine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only.
class FriendTest {
    @Test fun `candidates are safe, near and nearest first`() {
        val near = spot("a", SpotType.TEMPLE, offset(ORIGIN, 200.0, 0.0))
        val nearer = spot("b", SpotType.SHOP, offset(ORIGIN, 100.0, 0.0))
        val far = spot("c", SpotType.TREE, offset(ORIGIN, 4000.0, 0.0))
        val priv = spot("d", SpotType.SHOP, offset(ORIGIN, 150.0, 0.0)).copy(isPrivate = true)
        val list = friendCandidates(listOf(near, nearer, far, priv), emptyList(), ORIGIN)
        assertEquals(listOf("b", "a"), list.map { it.id })
        assertTrue(list.all { haversine(ORIGIN, it) <= FriendRules.radiusMeters })
    }

    @Test fun `places near a hazard are never offered`() {
        val road = Hazard("h", HazardKind.HIGHWAY, listOf(offset(ORIGIN, 300.0, -500.0), offset(ORIGIN, 300.0, 500.0)))
        val byRoad = spot("r", SpotType.SHOP, offset(ORIGIN, 305.0, 0.0))
        assertTrue(friendCandidates(listOf(byRoad), listOf(road), ORIGIN).isEmpty())
    }

    @Test fun `riddles must not name the place`() {
        assertEquals(FriendRiddleProblem.NAMES_PLACE, friendRiddleProblem("Gupta ji ki dukaan", "Gupta Kirana Store"))
        assertEquals(FriendRiddleProblem.EMPTY, friendRiddleProblem("  ", "Shiv Mandir"))
        assertEquals(FriendRiddleProblem.TOO_LONG, friendRiddleProblem("x".repeat(500), "Shiv Mandir"))
        assertNull(friendRiddleProblem("Jahan har somvar prasad milta hai", "Shiv Mandir"))
    }
}
