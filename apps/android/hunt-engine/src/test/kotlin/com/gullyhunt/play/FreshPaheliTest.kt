package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FreshPaheliTest {
    @Test fun `every theme pack has 8 well-formed riddles`() {
        PaheliPack.entries.filter { it != PaheliPack.DESI }.forEach { pack ->
            assertEquals(8, THEMED_PAHELIYAN.count { it.pack == pack }, "$pack")
        }
        ALL_PAHELIYAN.forEach { p ->
            val options = p.decoys + p.answer
            assertEquals(4, options.toSet().size, p.en)
            assertTrue(options.all { it.split('|').size == 2 }, p.en)
            // The riddle never contains the answer itself.
            val (hi, en) = p.answer.split('|')
            assertTrue(!p.hi.contains(hi) && !p.en.lowercase().contains(en.lowercase()), p.en)
        }
        assertEquals(ALL_PAHELIYAN.size, ALL_PAHELIYAN.map { it.id }.toSet().size)
    }

    @Test fun `fresh picks never repeat while unseen ones are left, then the oldest come back`() {
        val office = ALL_PAHELIYAN.filter { it.pack == PaheliPack.OFFICE }
        val first = pickFresh(5, "a", emptyList(), setOf(PaheliPack.OFFICE))
        val seen = first.map { it.id }
        val second = pickFresh(5, "b", seen, setOf(PaheliPack.OFFICE))
        // 8 office riddles: 3 unseen first, then the 2 seen longest ago.
        assertEquals(3, second.count { it.id !in seen })
        assertEquals(seen.take(2), second.filter { it.id in seen }.map { it.id })
        assertEquals(office.size, (first + second).map { it.id }.toSet().size)
        assertTrue(pickFresh(3, "c", emptyList(), setOf(PaheliPack.GAMING)).all { it.pack == PaheliPack.GAMING })
    }

    @Test fun `home finds read as riddles that never name the thing, fresh across rounds`() {
        val names = mapOf("home_comb" to listOf("कंघी", "comb"), "home_clock" to listOf("घड़ी", "clock"), "home_umbrella" to listOf("छाता", "umbrella"))
        names.forEach { (id, words) ->
            HOME_RIDDLES.getValue(id).forEach { (hi, en) -> assertTrue(words.none { hi.contains(it) || en.lowercase().contains(it) }, id) }
        }
        val a = assertNotNull(homeRiddleFor("home_comb", "s", emptySet()))
        val b = assertNotNull(homeRiddleFor("home_comb", "s", setOf(a.first)))
        assertTrue(a != b)
        assertNull(homeRiddleFor("home_toy", "s", emptySet()))
        assertTrue(HOME_RIDDLES.keys.all { k -> HOME_CHALLENGES.any { it.id == k } })
    }
}
