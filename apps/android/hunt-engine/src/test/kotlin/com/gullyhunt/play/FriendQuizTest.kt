package com.gullyhunt.play

import com.gullyhunt.spots.OsmElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic data only.
class FriendQuizTest {
    private fun el(id: Long, vararg tags: Pair<String, String>) = OsmElement("node", id, 27.17 + id * 0.001, 78.0, tags = tags.toMap())

    private val elements = listOf(
        el(1, "name" to "Purana Qila", "historic" to "fort", "wikidata" to "Q1", "wikipedia" to "hi:x"),
        el(2, "name" to "Shehar Sangrahalaya", "tourism" to "museum", "wikidata" to "Q2"),
        el(3, "name" to "Bada Mandir", "amenity" to "place_of_worship", "religion" to "hindu", "wikidata" to "Q3"),
        el(4, "name" to "MG Road", "highway" to "primary", "wikidata" to "Q4"),
        el(5, "name" to "Rawatpur", "place" to "suburb", "wikidata" to "Q5"),
        el(6, "name" to "Company Bagh", "leisure" to "park", "wikidata" to "Q6"),
        el(7, "name" to "Ghanta Ghar", "historic" to "monument"),
        el(8, "name" to "Central Station", "railway" to "station", "public_transport" to "station", "wikidata" to "Q8", "wikipedia" to "en:y"),
        el(9, "name" to "Kirana Store", "shop" to "convenience"),
    )

    @Test fun `famous places skip sacred places, roads, localities and ordinary shops`() {
        val f = OsmFamous.fromElements(elements)
        val names = f.map { it.name }.toSet()
        assertEquals(setOf("Purana Qila", "Shehar Sangrahalaya", "Company Bagh", "Ghanta Ghar"), names)
        assertEquals("क़िला", f.first { it.name == "Purana Qila" }.kindHi)
        assertEquals(3, f.first { it.name == "Purana Qila" }.fame)
    }

    @Test fun `the best-known places come first, and a stage has 3 other famous places`() {
        val f = OsmFamous.fromElements(elements)
        val top = pickFamous(f, "s1", n = 2)
        assertTrue(top.all { it.fame >= 2 })
        assertTrue(top.any { it.name == "Purana Qila" })
        val st = assertNotNull(famousStage(f.first { it.name == "Purana Qila" }, f, "पहेली", "riddle", "s1"))
        assertEquals(4, st.options.size)
        assertEquals("Purana Qila", st.answer)
        assertTrue(st.answer in st.options)
        assertNull(famousStage(f.first(), f.take(2), "x", "y", "s1"))
    }

    @Test fun `a station named after a monument never poses as it, and look-alikes are no decoys`() {
        val f = OsmFamous.fromElements(listOf(
            el(20, "name" to "Taj Mahal", "railway" to "station", "wikidata" to "Q20"),
            el(21, "name" to "Taj Mahal", "tourism" to "attraction", "historic" to "tomb", "wikidata" to "Q21", "wikipedia" to "en:t"),
            el(22, "name" to "Taj Mahal Mughal Garden", "tourism" to "attraction"),
            el(23, "name" to "Agra Fort", "historic" to "fort", "wikidata" to "Q23"),
            el(24, "name" to "Mehtab Bagh", "historic" to "archaeological_site"),
            el(25, "name" to "Akbar Tomb", "historic" to "monument"),
            el(26, "name" to "View Point 50 INR", "tourism" to "viewpoint"),
        ))
        assertEquals(3, f.first { it.name == "Taj Mahal" }.fame)
        assertTrue(f.none { it.name.contains("50") })
        val st = assertNotNull(famousStage(f.first { it.name == "Taj Mahal" }, f, "r", "r", "t"))
        assertTrue("Taj Mahal Mughal Garden" !in st.options)
    }

    @Test fun `fallback riddle never names the place`() {
        val p = OsmFamous.fromElements(elements).first { it.name == "Purana Qila" }
        val (hi, en) = famousFallbackRiddle(p, "Agra")
        assertTrue(!famousLeaks(hi, p.name) && !famousLeaks(en, p.name))
    }

    @Test fun `every paheli has its answer among 4 different options in both languages`() {
        assertTrue(PAHELIYAN.size >= 12)
        PAHELIYAN.forEachIndexed { i, p ->
            val st = paheliStage(p, "p$i")
            assertEquals(4, st.options.toSet().size)
            assertTrue(st.answer in st.options)
            assertTrue(st.options.all { it.contains('|') })
        }
        val five = pickPaheliyan(5, "a")
        assertEquals(5, five.size)
        assertTrue(pickPaheliyan(5, "b", five.map { it.hi }.toSet()).none { it in five })
    }

    @Test fun `about me needs a marked, non-empty, unique answer`() {
        val q = ABOUT_ME.first()
        assertNotNull(aboutMeStage(q.options, 2, q.hi, q.en)).also { assertEquals(q.options[2], it.answer) }
        assertNull(aboutMeStage(q.options, 9, q.hi, q.en))
        assertNull(aboutMeStage(listOf("A", "A", "B", "C"), 0, q.hi, q.en))
        assertNull(aboutMeStage(listOf("", "B", "C", "D"), 0, q.hi, q.en))
    }

    private val wikiJson = """
        {"query":{"pages":{
          "1":{"pageid":1,"title":"Shehar","description":"City in Uttar Pradesh, India","length":90000,"coordinates":[{"lat":27.1,"lon":78.0}]},
          "2":{"pageid":2,"title":"Bada Qila (Shehar)","description":"Historical fort in India","length":60000,"coordinates":[{"lat":27.1,"lon":78.01}]},
          "3":{"pageid":3,"title":"Shehar Fort railway station","description":"Railway station","length":5000,"coordinates":[{"lat":27.1,"lon":78.02}]},
          "4":{"pageid":4,"title":"Battle of Shehar","description":"Battle of 1857","length":18000,"coordinates":[{"lat":27.1,"lon":78.03}]},
          "5":{"pageid":5,"title":"Lal Bagh, Shehar","description":"Mughal garden","length":9000,"coordinates":[{"lat":27.1,"lon":78.04}]},
          "6":{"pageid":6,"title":"Purani Masjid","description":"Mosque in Shehar","length":8000,"coordinates":[{"lat":27.1,"lon":78.05}]},
          "7":{"pageid":7,"title":"2011 Shehar blast","description":"Bombing","length":3000,"coordinates":[{"lat":27.1,"lon":78.06}]},
          "8":{"pageid":8,"title":"Shehar Sangrahalaya","description":"Museum","length":7000,"coordinates":[{"lat":27.1,"lon":78.07}]},
          "9":{"pageid":9,"title":"Ghanta Ghar","description":"Clock tower","length":4000,"coordinates":[{"lat":27.1,"lon":78.08}]}
        }}}
    """.trimIndent()

    @Test fun `wikipedia famous places drop the city, stations, battles, bombings and religious places`() {
        val f = WikiFamous.fromJson(wikiJson, "Shehar")
        assertEquals(listOf("Bada Qila", "Lal Bagh", "Shehar Sangrahalaya", "Ghanta Ghar"), f.map { it.name })
        assertEquals("क़िला", f.first().kindHi)
        assertEquals(3, f.first().fame)
        assertEquals("बाग़", f[1].kindHi)
    }

    @Test fun `a fallback riddle never says the town when the answer carries its name`() {
        val p = FamousPlace("x", "Agra Fort", 27.1, 78.0, "क़िला", "fort", 3)
        val (hi, en) = famousFallbackRiddle(p, "Agra")
        assertTrue(!famousLeaks(hi, p.name) && !famousLeaks(en, p.name))
        assertTrue(famousLeaks("Agra ka qila", "Agra Fort"))
        assertTrue(!famousLeaks("a red fort by the river", "Agra Fort"))
    }
}
