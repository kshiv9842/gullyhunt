package com.gullyhunt.spots

import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotStatus
import com.gullyhunt.engine.SpotType

/**
 * Google Places API (New) "searchNearby" → engine spots. Network lives in the app.
 *
 * Terms that shape this code (Google Maps Platform service terms):
 * - Place ID may be stored indefinitely; latitude/longitude at most 30 days → hunts that use
 *   Google places must drop coordinates after [GooglePlacesConfig.maxCoordinateDays].
 * - Google place data may only be shown on a Google map (the hint-3 map is Google Maps).
 * Only name, types, position and place ID are requested (field mask), nothing personal.
 */
object GooglePlacesConfig {
    const val url = "https://places.googleapis.com/v1/places:searchNearby"
    const val fieldMask = "places.id,places.displayName,places.location,places.types"
    /** Results per request (API max is 20). */
    const val maxResults = 20
    const val radiusMeters = 6000.0
    const val maxCoordinateDays = 30

    /** One request per group (each request is billed), nearest first. */
    val GROUPS: List<List<String>> = listOf(
        // "place_of_worship" is not accepted as a filter (Places API: unsupported type).
        listOf("hindu_temple", "mosque", "church"),
        listOf("school", "primary_school", "secondary_school"),
        listOf("grocery_store", "convenience_store", "supermarket"),
        listOf("playground", "bus_stop", "bus_station", "city_hall", "local_government_office", "historical_landmark", "monument"),
    )

    fun requestBody(lat: Double, lng: Double, types: List<String>): String =
        """{"includedTypes":[${types.joinToString(",") { "\"$it\"" }}],"maxResultCount":$maxResults,""" +
            """"rankPreference":"DISTANCE","languageCode":"hi",""" +
            """"locationRestriction":{"circle":{"center":{"latitude":$lat,"longitude":$lng},"radius":$radiusMeters}}}"""
}

data class GooglePlace(val id: String, val name: String, val lat: Double, val lng: Double, val types: List<String>)

object GooglePlacesParse {
    fun nearby(json: String): List<GooglePlace> {
        val root = MiniJson.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("Places: not an object")
        (root["error"] as? Map<*, *>)?.let { throw IllegalStateException("Places: ${it["status"]} ${it["message"]}") }
        val places = root["places"] as? List<*> ?: return emptyList()
        return places.mapNotNull { p ->
            val m = p as? Map<*, *> ?: return@mapNotNull null
            val id = m["id"] as? String ?: return@mapNotNull null
            val loc = m["location"] as? Map<*, *> ?: return@mapNotNull null
            val lat = loc["latitude"] as? Double ?: return@mapNotNull null
            val lng = loc["longitude"] as? Double ?: return@mapNotNull null
            val name = ((m["displayName"] as? Map<*, *>)?.get("text") as? String).orEmpty().trim()
            val types = (m["types"] as? List<*>)?.filterIsInstance<String>().orEmpty()
            GooglePlace(id, name, lat, lng, types)
        }
    }
}

object GooglePlacesConvert {
    private val NAME_RELIGION = listOf(
        SpotType.GURUDWARA to listOf("gurudwara", "gurdwara", "गुरुद्वारा"),
        SpotType.MOSQUE to listOf("masjid", "mosque", "मस्जिद", "dargah"),
        SpotType.CHURCH to listOf("church", "चर्च"),
        SpotType.TEMPLE to listOf("mandir", "temple", "मंदिर", "shivalaya", "dham"),
    )

    fun typeOf(place: GooglePlace): SpotType? {
        val t = place.types.toSet()
        val name = place.name.lowercase()
        return when {
            "hindu_temple" in t -> SpotType.TEMPLE
            "mosque" in t -> SpotType.MOSQUE
            "church" in t -> SpotType.CHURCH
            "place_of_worship" in t -> NAME_RELIGION.firstOrNull { (_, words) -> words.any { name.contains(it) } }?.first ?: SpotType.OTHER
            t.any { it == "school" || it == "primary_school" || it == "secondary_school" } -> SpotType.SCHOOL
            t.any { it == "grocery_store" || it == "convenience_store" || it == "supermarket" } -> SpotType.SHOP
            "playground" in t -> SpotType.PLAYGROUND
            "bus_stop" in t || "bus_station" in t -> SpotType.BUS_STOP
            "city_hall" in t || "local_government_office" in t ->
                if (looksLikePanchayat(name)) SpotType.PANCHAYAT_BHAWAN else SpotType.OTHER
            "monument" in t || "historical_landmark" in t -> SpotType.STATUE
            else -> null
        }
    }

    /**
     * Names that point at someone's home. Google has user-added "places" such as
     * "Himanshu's House" tagged as a temple; homes are never hunt spots (PRODUCT.md).
     */
    private val PRIVATE_WORDS = listOf(
        "house", "'s home", "residence", "niwas", "nivas", "kothi", "villa", "apartment", "flat no",
        "हाउस", "निवास", "कोठी", "का घर", "की हवेली", "भवन नं",
    )

    fun looksPrivate(name: String): Boolean {
        val n = name.lowercase()
        return PRIVATE_WORDS.any { n.contains(it) }
    }

    fun toSpot(place: GooglePlace): Spot? {
        if (place.name.length < 3 || looksPrivate(place.name)) return null
        val type = typeOf(place) ?: return null
        val religious = type.isReligious || "place_of_worship" in place.types
        return Spot(
            id = "google:${place.id}",
            name = place.name,
            type = type,
            source = SpotSource.GOOGLE,
            status = SpotStatus.VERIFIED,
            lat = place.lat,
            lng = place.lng,
            isReligious = religious,
            religiousApproved = false,
        )
    }
}
