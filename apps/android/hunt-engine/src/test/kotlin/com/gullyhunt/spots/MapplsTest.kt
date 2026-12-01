package com.gullyhunt.spots

import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotStatus
import com.gullyhunt.engine.SpotType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic Mappls responses only (shape per Mappls Nearby API docs).
class MapplsTest {
    @Test fun `parses an OAuth token and reports Mappls errors`() {
        assertEquals("abc" to 86399L, MapplsParse.token("""{"access_token":"abc","token_type":"bearer","expires_in":86399}"""))
        val e = assertFailsWith<IllegalArgumentException> { MapplsParse.token("""{"error":"invalid_client","error_description":"Bad client credentials"}""") }
        assertTrue(e.message!!.contains("invalid_client"))
    }

    @Test fun `parses nearby places, prefers the entry point, skips places without a position`() {
        val json = """
            {"suggestedLocations":[
              {"eLoc":"AAA111","placeName":"Shri Radha Krishna Mandir","latitude":27.4501,"longitude":77.7001,"entryLatitude":27.4502,"entryLongitude":77.7003,"mobileNo":"0000000000"},
              {"eLoc":"BBB222","placeName":"Gupta Kirana","latitude":"27.4600","longitude":"77.7100","entryLatitude":0,"entryLongitude":0},
              {"eLoc":"CCC333","placeName":"No Position"},
              {"placeName":"No eLoc","latitude":27.1,"longitude":77.1}
            ],"pageInfo":{"pageCount":4,"totalHits":24,"totalPages":3,"pageSize":10}}
        """.trimIndent()
        val page = MapplsParse.nearby(json)
        assertEquals(3, page.totalPages)
        assertEquals(listOf("AAA111", "BBB222"), page.places.map { it.eLoc })
        assertEquals(27.4502, page.places[0].lat)
        assertEquals(77.7003, page.places[0].lng)
        assertEquals(27.46, page.places[1].lat)
        assertEquals(0, MapplsParse.nearby("""{"suggestedLocations":[]}""").places.size)
    }

    @Test fun `converts places to spots without personal data`() {
        val temple = MapplsConvert.toSpot(MapplsPlace("AAA111", "Shri Radha Krishna Mandir", 27.45, 77.70), SpotType.TEMPLE)!!
        assertEquals("mappls:AAA111", temple.id)
        assertEquals(SpotSource.MAPPLS, temple.source)
        assertTrue(temple.isReligious)
        assertEquals(SpotType.HAND_PUMP, MapplsConvert.toSpot(MapplsPlace("P1", "Chaupal Hand Pump", 27.45, 77.70), SpotType.WELL)!!.type)
        assertEquals(SpotType.WELL, MapplsConvert.toSpot(MapplsPlace("W1", "Purana Kuan", 27.45, 77.70), SpotType.WELL)!!.type)
        assertNull(MapplsConvert.toSpot(MapplsPlace("X", "", 27.45, 77.70), SpotType.SHOP))
    }

    @Test fun `merge keeps OSM, adds new Mappls places, drops duplicates`() {
        fun s(id: String, type: SpotType, lat: Double, src: SpotSource) = Spot(id, id, type, src, SpotStatus.VERIFIED, lat, 77.70)
        val osm = listOf(s("osm:node/1", SpotType.TEMPLE, 27.4500, SpotSource.OSM))
        val mappls = listOf(
            s("mappls:A", SpotType.TEMPLE, 27.45010, SpotSource.MAPPLS), // ~11 m from the OSM temple → same place
            s("mappls:B", SpotType.SCHOOL, 27.45010, SpotSource.MAPPLS), // same spot, other type → keep
            s("mappls:C", SpotType.TEMPLE, 27.4600, SpotSource.MAPPLS),  // 1.1 km away → keep
            s("mappls:C", SpotType.TEMPLE, 27.4600, SpotSource.MAPPLS),  // repeated in two keyword groups
        )
        assertEquals(listOf("osm:node/1", "mappls:B", "mappls:C"), MapplsConvert.merge(osm, mappls).map { it.id })
    }
}
