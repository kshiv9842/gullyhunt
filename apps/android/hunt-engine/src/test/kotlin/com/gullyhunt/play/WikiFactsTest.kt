package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WikiFactsTest {
    private fun place(id: String) = FamousPlace(id, "Purana Qila", 26.0, 80.0, "क़िला", "fort", 3)

    @Test
    fun dropsBracketsAndSensitiveSentences() {
        val text = "Purana Qila (pronounced x) is a fort built in 1540. It has three gates. " +
            "A riot happened near it in 1990. The fort was used by a political party."
        assertEquals("Purana Qila is a fort built in 1540. It has three gates.", WikiFacts.clean(text))
    }

    @Test
    fun keepsWholeSentencesWithinLimit() {
        val long = (1..60).joinToString(" ") { "The wall number $it is made of red stone." }
        val out = WikiFacts.clean(long)
        assertTrue(out.length <= WikiFacts.maxChars)
        assertTrue(out.endsWith("."))
    }

    @Test
    fun readsExtractsByPageId() {
        val json = """{"query":{"pages":{"11":{"pageid":11,"title":"Purana Qila","extract":"A fort built in 1540."},
            "12":{"pageid":12,"title":"X","extract":"A bomb attack happened here."}}}}"""
        assertEquals(mapOf(11L to "A fort built in 1540."), WikiFacts.fromJson(json))
    }

    @Test
    fun attachesFactsOnlyToWikipediaPlaces() {
        val out = WikiFacts.withFacts(listOf(place("wiki:11"), place("osm:node/5")), mapOf(11L to "Built in 1540."))
        assertEquals("Built in 1540.", out[0].facts)
        assertEquals("", out[1].facts)
        assertTrue(WikiFacts.url(listOf(11L, 12L)).endsWith("pageids=11%7C12"))
    }

    @Test
    fun numbersMustComeFromTheFacts() {
        val facts = "A fort built in 1540 with 3 gates and walls 1,200 metres long."
        assertTrue(famousNumbersOk("Built in 1540, my walls run 1200 metres.", facts))
        assertTrue(famousNumbersOk("सन् १५४० में बना।", facts))
        assertFalse(famousNumbersOk("Built in 1605 by a great king.", facts))
        assertFalse(famousNumbersOk("Built in 1540, I am 50 metres tall.", facts))
        assertTrue(famousNumbersOk("Three gates guard me.", ""))
    }
}
