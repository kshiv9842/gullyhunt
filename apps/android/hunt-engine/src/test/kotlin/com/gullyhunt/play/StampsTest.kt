package com.gullyhunt.play

import com.gullyhunt.engine.SpotType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StampsTest {
    @Test fun `every outdoor place type but other has a stamp, and each type only one`() {
        for (t in SpotType.entries) {
            val owners = Stamp.entries.filter { t in it.types }
            if (t == SpotType.OTHER) assertTrue(owners.isEmpty()) else assertEquals(1, owners.size, "$t")
        }
    }

    @Test fun `stamps for stops`() {
        assertEquals(Stamp.RELIGIOUS, Stamp.forStop(SpotType.MOSQUE, isChallenge = false, isHome = false))
        assertEquals(Stamp.WATER_FROM_AFAR, Stamp.forStop(SpotType.WELL, false, false))
        assertEquals(Stamp.CHALLENGE, Stamp.forStop(null, isChallenge = true, isHome = false))
        assertNull(Stamp.forStop(null, isChallenge = true, isHome = true))
        assertNull(Stamp.forStop(SpotType.OTHER, false, false))
    }

    @Test fun `only a first find is a new stamp`() {
        assertEquals(Stamp.TREE, newStamp(emptySet(), Stamp.TREE))
        assertNull(newStamp(setOf(Stamp.TREE), Stamp.TREE))
        assertNull(newStamp(emptySet(), null))
    }
}
