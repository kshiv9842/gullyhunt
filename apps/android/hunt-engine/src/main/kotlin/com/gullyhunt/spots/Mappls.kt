package com.gullyhunt.spots

import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotStatus
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.haversine

/**
 * Mappls (MapmyIndia) Nearby → engine spots. Network + OAuth live in the app (MapplsClient).
 *
 * Why: in villages Mappls lists far more places than OSM (~200 vs ~13 in a 3 km test area).
 * Coordinates need the OAuth APIs (atlas.mappls.com); the keyless search API returns none.
 * We keep only what a clue needs (name, kind, position, eLoc id), never phone numbers or emails.
 * TODO(legal): confirm Mappls terms allow storing these in hunt documents.
 */
object MapplsConfig {
    const val tokenUrl = "https://outpost.mappls.com/api/security/oauth/token"
    const val nearbyUrl = "https://atlas.mappls.com/api/places/nearby/json"
    /** Mappls Nearby accepts 500..10000 m. */
    const val radiusMeters = 6000
    /** Pages per keyword group (each ~10 results); bounds API usage per hunt. */
    const val maxPages = 3
    /** A Mappls place this close to an OSM place of the same type is the same place. */
    const val mergeMeters = 40.0

    /** Spot type → Mappls keywords (";" = OR). Hospitals etc. deliberately not searched. */
    val QUERIES: List<Pair<SpotType, String>> = listOf(
        SpotType.TEMPLE to "temple;mandir",
        SpotType.MOSQUE to "mosque;masjid",
        SpotType.CHURCH to "church",
        SpotType.GURUDWARA to "gurudwara",
        SpotType.SCHOOL to "school",
        SpotType.PLAYGROUND to "playground",
        SpotType.WELL to "hand pump;well",
        SpotType.WATER_TANK to "water tank",
        SpotType.PANCHAYAT_BHAWAN to "panchayat",
        SpotType.BUS_STOP to "bus stop",
        SpotType.STATUE to "statue",
        SpotType.SHOP to "kirana;general store",
    )
}

data class MapplsPlace(
    val eLoc: String,
    val name: String,
    val lat: Double,
    val lng: Double,
)

data class MapplsPage(val places: List<MapplsPlace>, val totalPages: Int)

object MapplsParse {
    /** OAuth token response → (access token, seconds until expiry). */
    fun token(json: String): Pair<String, Long> {
        val m = MiniJson.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("Mappls token: not an object")
        val token = m["access_token"] as? String ?: throw IllegalArgumentException("Mappls token: ${m["error"] ?: "no access_token"}")
        return token to ((m["expires_in"] as? Double)?.toLong() ?: 3600L)
    }

    /**
     * Nearby response → places. Uses the entry point (gate on the road) when Mappls has one:
     * that is where a player stands to take the photo. Skips entries without a usable position.
     */
    fun nearby(json: String): MapplsPage {
        val m = MiniJson.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("Mappls nearby: not an object")
        val list = m["suggestedLocations"] as? List<*> ?: emptyList<Any?>()
        val places = list.mapNotNull { e ->
            val o = e as? Map<*, *> ?: return@mapNotNull null
            val eLoc = o["eLoc"] as? String ?: return@mapNotNull null
            val lat = num(o["entryLatitude"])?.takeIf { it != 0.0 } ?: num(o["latitude"])
            val lng = num(o["entryLongitude"])?.takeIf { it != 0.0 } ?: num(o["longitude"])
            if (lat == null || lng == null || lat == 0.0 || lng == 0.0 || !lat.isFinite() || !lng.isFinite()) return@mapNotNull null
            MapplsPlace(eLoc, (o["placeName"] as? String).orEmpty().trim(), lat, lng)
        }
        val totalPages = num((m["pageInfo"] as? Map<*, *>)?.get("totalPages"))?.toInt() ?: 1
        return MapplsPage(places, totalPages)
    }

    /** Mappls sends numbers either as JSON numbers or as strings. */
    private fun num(x: Any?): Double? = when (x) {
        is Double -> x
        is String -> x.toDoubleOrNull()
        else -> null
    }
}

object MapplsConvert {
    private val PUMP_WORDS = listOf("pump", "handpump", "nal", "हैंडपंप", "नल")

    /** A place found by the keyword group for `type` → engine Spot, or null when unusable. */
    fun toSpot(place: MapplsPlace, type: SpotType): Spot? {
        // A clue cannot point at a nameless place.
        if (place.name.length < 3) return null
        val finalType = if (type == SpotType.WELL && PUMP_WORDS.any { place.name.lowercase().contains(it) }) SpotType.HAND_PUMP else type
        return Spot(
            id = "mappls:${place.eLoc}",
            name = place.name,
            type = finalType,
            source = SpotSource.MAPPLS,
            status = SpotStatus.VERIFIED,
            lat = place.lat,
            lng = place.lng,
            isReligious = finalType.isReligious,
            religiousApproved = false,
        )
    }

    /**
     * OSM + Mappls → one list. OSM wins when both have the same place (same type within
     * [MapplsConfig.mergeMeters]); Mappls duplicates of each other (same eLoc) are dropped.
     */
    fun merge(osm: List<Spot>, mappls: List<Spot>): List<Spot> {
        val out = osm.toMutableList()
        val seen = HashSet<String>()
        for (m in mappls) {
            if (!seen.add(m.id)) continue
            val dup = out.any { it.type == m.type && haversine(it, m) < MapplsConfig.mergeMeters }
            if (!dup) out.add(m)
        }
        return out
    }
}
