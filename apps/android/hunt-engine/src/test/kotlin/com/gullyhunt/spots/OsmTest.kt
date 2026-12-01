package com.gullyhunt.spots

import com.gullyhunt.engine.HazardKind
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic Overpass responses only.
class OsmTest {
    private fun cls(vararg tags: Pair<String, String>) = OsmClassify.classifySpot(tags.toMap())?.type

    @Test fun `classifies religious places by religion`() {
        assertEquals(SpotType.TEMPLE, cls("amenity" to "place_of_worship", "religion" to "hindu"))
        assertEquals(SpotType.MOSQUE, cls("amenity" to "place_of_worship", "religion" to "muslim"))
        assertEquals(SpotType.GURUDWARA, cls("amenity" to "place_of_worship", "religion" to "sikh"))
        assertEquals(SpotType.OTHER, cls("amenity" to "place_of_worship"))
        assertTrue(OsmClassify.classifySpot(mapOf("amenity" to "place_of_worship"))!!.isReligious)
    }

    @Test fun `needs a name where a clue would be vague, never imports ponds or gone places`() {
        assertNull(cls("amenity" to "school"))
        assertEquals(SpotType.SCHOOL, cls("amenity" to "school", "name" to "Prathmik Vidyalaya"))
        assertNull(cls("shop" to "general"))
        assertNull(cls("shop" to "vacant", "name" to "X"))
        assertNull(cls("man_made" to "water_tower"))
        assertEquals(SpotType.WATER_TANK, cls("man_made" to "water_tower", "name" to "Tanki"))
        assertNull(cls("natural" to "water", "water" to "pond", "name" to "Talab"))
        assertNull(cls("amenity" to "place_of_worship", "disused" to "yes"))
        assertEquals(SpotType.HAND_PUMP, cls("man_made" to "water_well", "pump" to "manual"))
        assertEquals(SpotType.WELL, cls("man_made" to "water_well"))
        assertEquals(SpotType.PANCHAYAT_BHAWAN, cls("amenity" to "townhall"))
        assertEquals(SpotType.PANCHAYAT_BHAWAN, cls("amenity" to "townhall", "name" to "Gram Panchayat Bhawan"))
        assertEquals(SpotType.OTHER, cls("amenity" to "townhall", "name" to "Tehsil Karyalay"))
    }

    @Test fun `classifies hazards`() {
        assertEquals(HazardKind.HIGHWAY, OsmClassify.classifyHazard(mapOf("highway" to "trunk_link")))
        assertEquals(HazardKind.HIGHWAY, OsmClassify.classifyHazard(mapOf("highway" to "secondary")))
        assertNull(OsmClassify.classifyHazard(mapOf("highway" to "residential")))
        assertEquals(HazardKind.RAILWAY, OsmClassify.classifyHazard(mapOf("railway" to "rail")))
        assertEquals(HazardKind.WATER, OsmClassify.classifyHazard(mapOf("natural" to "water")))
        assertEquals(HazardKind.WATER, OsmClassify.classifyHazard(mapOf("waterway" to "canal")))
        assertNull(OsmClassify.classifyHazard(mapOf("waterway" to "ditch")))
    }

    @Test fun `builds queries with around filters and validates input`() {
        val q = OsmQuery.spots(LatLng(27.45, 77.7), 3000)
        assertTrue(q.startsWith("[out:json][timeout:${OsmConfig.timeoutSeconds}];("))
        assertTrue(q.contains("""nwr["amenity"="place_of_worship"](around:3000,27.45,77.7);"""))
        assertTrue(q.endsWith("out center tags;"))
        assertTrue(OsmQuery.hazards(LatLng(27.45, 77.7), 3200).endsWith("out geom;"))
        assertFailsWith<IllegalArgumentException> { OsmQuery.validate(LatLng(Double.NaN, 1.0), 100) }
        assertFailsWith<IllegalArgumentException> { OsmQuery.validate(LatLng(27.0, 77.0), 20_000) }
    }

    @Test fun `parses an Overpass response into deduplicated spots and hazards`() {
        val spots = """
            {"version":0.6,"elements":[
              {"type":"node","id":1,"lat":27.4500,"lon":77.7000,"tags":{"amenity":"place_of_worship","religion":"hindu","name":"Shiv Mandir","name:hi":"शिव मंदिर"}},
              {"type":"way","id":2,"center":{"lat":27.45005,"lon":77.70005},"tags":{"amenity":"place_of_worship","religion":"hindu","building":"yes"}},
              {"type":"node","id":3,"lat":27.4600,"lon":77.7100,"tags":{"shop":"general","name":"Gupta Kirana \"Store\"","access":"private"}},
              {"type":"node","id":4,"lat":27.4700,"lon":77.7200,"tags":{"shop":"general"}},
              {"type":"node","id":5,"tags":{"amenity":"townhall"}},
              {"type":"junk"}
            ]}
        """.trimIndent()
        val hazards = """
            {"elements":[
              {"type":"way","id":10,"tags":{"highway":"primary"},"geometry":[{"lat":27.44,"lon":77.69},{"lat":27.46,"lon":77.69}]},
              {"type":"relation","id":11,"tags":{"natural":"water"},"members":[{"type":"way","geometry":[{"lat":27.40,"lon":77.60},{"lat":27.41,"lon":77.61}]},{"type":"node"}]},
              {"type":"way","id":12,"tags":{"highway":"residential"},"geometry":[{"lat":27.44,"lon":77.69}]}
            ]}
        """.trimIndent()
        val area = buildArea(spots, hazards)
        assertEquals(5, area.osmElements) // the id-less "junk" entry is skipped
        assertEquals(listOf("osm:node/1", "osm:node/3"), area.spots.map { it.id })
        val temple = area.spots[0]
        assertEquals("शिव मंदिर", temple.name)
        assertEquals(SpotSource.OSM, temple.source)
        assertTrue(temple.isReligious)
        assertFalse(temple.religiousApproved)
        assertEquals("Gupta Kirana \"Store\"", area.spots[1].name)
        assertTrue(area.spots[1].isPrivate)
        assertEquals(listOf("osm:way/10", "osm:relation/11#0"), area.hazards.map { it.id })
        assertEquals(HazardKind.HIGHWAY, area.hazards[0].kind)
        assertEquals(2, area.hazards[0].path.size)
    }

    @Test fun `rejects responses that are not Overpass JSON`() {
        assertFailsWith<IllegalArgumentException> { OsmConvert.parseElements("""{"remark":"timeout"}""") }
        assertFailsWith<MiniJson.ParseException> { OsmConvert.parseElements("<html>502</html>") }
    }

    @Test fun `MiniJson handles escapes, numbers and nesting`() {
        val v = MiniJson.parse("""{"a":[1,-2.5e2,true,false,null],"b":{"c":"xA\n\\"}}""") as Map<*, *>
        assertEquals(listOf(1.0, -250.0, true, false, null), v["a"])
        assertEquals("xA\n\\", (v["b"] as Map<*, *>)["c"])
        assertFailsWith<MiniJson.ParseException> { MiniJson.parse("""{"a":1} x""") }
        assertFailsWith<MiniJson.ParseException> { MiniJson.parse("""{"a":"unterminated}""") }
    }
}
