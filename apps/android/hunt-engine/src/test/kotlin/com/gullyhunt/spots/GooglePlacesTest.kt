package com.gullyhunt.spots

import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic Places API (New) responses only.
class GooglePlacesTest {
    @Test fun `request body asks for nearest places of the group`() {
        val body = GooglePlacesConfig.requestBody(27.45, 77.7, listOf("school", "primary_school"))
        assertTrue(body.contains(""""includedTypes":["school","primary_school"]"""))
        assertTrue(body.contains(""""rankPreference":"DISTANCE""""))
        assertTrue(body.contains(""""center":{"latitude":27.45,"longitude":77.7}"""))
        MiniJson.parse(body) // valid JSON
    }

    @Test fun `parses places and maps types`() {
        val json = """
            {"places":[
              {"id":"P1","displayName":{"text":"Pracheen Hanuman Mandir","languageCode":"en"},"location":{"latitude":28.63,"longitude":77.21},"types":["hindu_temple","place_of_worship"]},
              {"id":"P2","displayName":{"text":"Gurudwara Singh Sabha"},"location":{"latitude":28.64,"longitude":77.22},"types":["place_of_worship"]},
              {"id":"P3","displayName":{"text":"Govt Primary School"},"location":{"latitude":28.65,"longitude":77.23},"types":["primary_school","school"]},
              {"id":"P4","displayName":{"text":"No location"}},
              {"id":"P5","displayName":{"text":"Sharma General Store"},"location":{"latitude":28.66,"longitude":77.24},"types":["grocery_store"]},
              {"id":"P6","displayName":{"text":"Some Bank"},"location":{"latitude":28.67,"longitude":77.25},"types":["bank"]}
            ]}
        """.trimIndent()
        val places = GooglePlacesParse.nearby(json)
        assertEquals(listOf("P1", "P2", "P3", "P5", "P6"), places.map { it.id })
        val spots = places.mapNotNull(GooglePlacesConvert::toSpot)
        assertEquals(listOf(SpotType.TEMPLE, SpotType.GURUDWARA, SpotType.SCHOOL, SpotType.SHOP), spots.map { it.type })
        assertEquals("google:P1", spots[0].id)
        assertEquals(SpotSource.GOOGLE, spots[0].source)
        assertTrue(spots[0].isReligious && spots[1].isReligious)
        assertEquals(0, GooglePlacesParse.nearby("{}").size)
    }

    @Test fun `unknown worship place stays religious, API errors surface`() {
        val p = GooglePlace("X", "Baba Ki Samadhi", 1.0, 1.0, listOf("place_of_worship"))
        val s = GooglePlacesConvert.toSpot(p)!!
        assertEquals(SpotType.OTHER, s.type)
        assertTrue(s.isReligious)
        assertNull(GooglePlacesConvert.toSpot(p.copy(name = "AB")))
        assertFailsWith<IllegalStateException> {
            GooglePlacesParse.nearby("""{"error":{"code":403,"status":"PERMISSION_DENIED","message":"API key not valid"}}""")
        }
    }

    @Test fun `never turns a home into a spot, even when Google tags it as a temple`() {
        for (name in listOf("हिमांशु'स हाउस", "Sharma House", "Gupta Niwas", "वर्मा निवास", "Raj Kothi", "Ramesh ka ghar".replace("ghar", "घर").let { "रमेश का घर" })) {
            assertNull(GooglePlacesConvert.toSpot(GooglePlace("H", name, 1.0, 1.0, listOf("hindu_temple"))), name)
        }
        assertTrue(GooglePlacesConvert.toSpot(GooglePlace("T", "शिव मंदिर", 1.0, 1.0, listOf("hindu_temple"))) != null)
        GooglePlacesConfig.GROUPS.flatten().forEach { assertTrue(it != "place_of_worship") }
    }
}
