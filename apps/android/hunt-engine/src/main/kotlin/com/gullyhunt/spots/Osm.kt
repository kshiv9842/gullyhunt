package com.gullyhunt.spots

import com.gullyhunt.engine.Hazard
import com.gullyhunt.engine.HazardKind
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.SpotSource
import com.gullyhunt.engine.SpotStatus
import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.haversine
import kotlin.math.abs

/**
 * OpenStreetMap → engine spots and hazards. Port of apps/backend/src/osm (TypeScript);
 * keep the two in sync. Network calls live in the app (OverpassClient), not here.
 */
object OsmConfig {
    /** Public Overpass servers are often busy (502/504); tried in turn. */
    val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )
    /** Extra tries after the first (each on the next server). */
    const val retries = 3
    /** Wait before retry n is n × this. */
    const val retryDelayMs = 500L
    /** Generic client name only; never put personal details here. */
    const val userAgent = "GullyHunt-android/0.1"
    /** Server-side timeout; the client gives up a little later. Keep hunts fast. */
    const val timeoutSeconds = 25
    /** Hazards (roads, rail, water) rarely change: reuse a fetched area this long. */
    const val hazardCacheDays = 30
    /** Covers the engine's largest fallback radius (5 km) plus margin. */
    const val defaultRadiusMeters = 6000
    const val maxRadiusMeters = 10000
    /** Hazards are fetched this much further out than spots. */
    const val hazardExtraMeters = 200
    /** Same type + same (or missing) name within this distance = one place. */
    const val dedupeMeters = 30.0
    /** Secondary included: often state highways in UP. */
    val hazardHighways = listOf("motorway", "trunk", "primary", "secondary")
    val hazardRailways = listOf("rail", "light_rail", "narrow_gauge")
    val hazardWaterways = listOf("river", "canal")
}

data class OsmPoint(val lat: Double, val lon: Double)

data class OsmElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OsmPoint? = null,
    val tags: Map<String, String> = emptyMap(),
    val geometry: List<OsmPoint>? = null,
    /** Relation members' geometries (one polyline per member). */
    val memberGeometries: List<List<OsmPoint>>? = null,
)

data class SpotClass(val type: SpotType, val isReligious: Boolean)

private val RELIGION_TYPE = mapOf(
    "hindu" to SpotType.TEMPLE,
    "muslim" to SpotType.MOSQUE,
    "christian" to SpotType.CHURCH,
    "sikh" to SpotType.GURUDWARA,
)

object OsmClassify {
    fun isGone(t: Map<String, String>): Boolean =
        listOf("disused", "abandoned", "demolished", "ruins").any { t[it] == "yes" }

    fun isPrivateAccess(t: Map<String, String>): Boolean = t["access"] == "private" || t["access"] == "no"

    /**
     * OSM tags → spot type, or null when not a hunt spot.
     * NOT spots: ponds/lakes (open water is a hazard); unnamed shops, trees, schools,
     * water tanks (a clue cannot point at "some shop").
     */
    fun classifySpot(t: Map<String, String>): SpotClass? {
        if (isGone(t)) return null
        val name = t["name"]
        fun religious() = SpotClass(RELIGION_TYPE[t["religion"]] ?: SpotType.OTHER, true)
        return when {
            t["amenity"] == "place_of_worship" -> religious()
            t["historic"] == "wayside_shrine" -> religious()
            t["amenity"] == "school" && !name.isNullOrEmpty() -> SpotClass(SpotType.SCHOOL, false)
            t["man_made"] == "water_well" ->
                SpotClass(if (t["pump"] == "manual") SpotType.HAND_PUMP else SpotType.WELL, false)
            // A townhall is the panchayat only when unnamed or named like one; a district or
            // department office would make the "pradhan ji's meeting" riddle wrong.
            t["amenity"] == "townhall" ->
                SpotClass(if (name.isNullOrBlank() || looksLikePanchayat(name)) SpotType.PANCHAYAT_BHAWAN else SpotType.OTHER, false)
            t["shop"] != null && t["shop"] != "vacant" && !name.isNullOrEmpty() -> SpotClass(SpotType.SHOP, false)
            t["natural"] == "tree" &&
                (!name.isNullOrEmpty() || t["denotation"] == "landmark" || t["denotation"] == "natural_monument") ->
                SpotClass(SpotType.TREE, false)
            t["historic"] == "monument" ||
                (t["historic"] == "memorial" && t["memorial"] == "statue") ||
                (t["tourism"] == "artwork" && t["artwork_type"] == "statue") -> SpotClass(SpotType.STATUE, false)
            t["leisure"] == "playground" -> SpotClass(SpotType.PLAYGROUND, false)
            !name.isNullOrEmpty() &&
                (t["man_made"] == "water_tower" || (t["man_made"] == "storage_tank" && t["content"] == "water")) ->
                SpotClass(SpotType.WATER_TANK, false)
            t["highway"] == "bus_stop" || t["amenity"] == "bus_station" -> SpotClass(SpotType.BUS_STOP, false)
            else -> null
        }
    }

    /** Overpass selectors matching everything [classifySpot] can accept. Keep in sync with it. */
    val SPOT_SELECTORS = listOf(
        """nwr["amenity"="place_of_worship"]""",
        """node["historic"="wayside_shrine"]""",
        """nwr["amenity"="school"]["name"]""",
        """node["man_made"="water_well"]""",
        """nwr["amenity"="townhall"]""",
        """nwr["shop"]["name"]""",
        """node["natural"="tree"]["name"]""",
        """node["natural"="tree"]["denotation"~"^(landmark|natural_monument)$"]""",
        """nwr["historic"~"^(monument|memorial)$"]""",
        """nwr["tourism"="artwork"]["artwork_type"="statue"]""",
        """nwr["leisure"="playground"]""",
        """nwr["man_made"~"^(water_tower|storage_tank)$"]["name"]""",
        """node["highway"="bus_stop"]""",
        """nwr["amenity"="bus_station"]""",
    )

    fun classifyHazard(t: Map<String, String>): HazardKind? {
        val hw = t["highway"]
        return when {
            hw != null && OsmConfig.hazardHighways.any { hw == it || hw == "${it}_link" } -> HazardKind.HIGHWAY
            t["railway"] in OsmConfig.hazardRailways -> HazardKind.RAILWAY
            t["natural"] == "water" -> HazardKind.WATER
            t["waterway"] in OsmConfig.hazardWaterways -> HazardKind.WATER
            else -> null
        }
    }

    val HAZARD_SELECTORS: List<String> = listOf(
        """way["highway"~"^(${OsmConfig.hazardHighways.joinToString("|")})(_link)?$"]""",
        """way["railway"~"^(${OsmConfig.hazardRailways.joinToString("|")})$"]""",
        """way["natural"="water"]""",
        """relation["natural"="water"]""",
        """way["waterway"~"^(${OsmConfig.hazardWaterways.joinToString("|")})$"]""",
    )
}

object OsmQuery {
    private fun around(selectors: List<String>, c: LatLng, radius: Int) =
        selectors.joinToString("") { "$it(around:$radius,${c.lat},${c.lng});" }

    fun spots(c: LatLng, radiusMeters: Int): String =
        "[out:json][timeout:${OsmConfig.timeoutSeconds}];(${around(OsmClassify.SPOT_SELECTORS, c, radiusMeters)});out center tags;"

    fun hazards(c: LatLng, radiusMeters: Int): String =
        "[out:json][timeout:${OsmConfig.timeoutSeconds}];(${around(OsmClassify.HAZARD_SELECTORS, c, radiusMeters)});out geom;"

    fun validate(c: LatLng, radiusMeters: Int) {
        require(c.lat.isFinite() && c.lng.isFinite() && abs(c.lat) <= 90 && abs(c.lng) <= 180) { "invalid location" }
        require(radiusMeters in 1..OsmConfig.maxRadiusMeters) { "radius must be 1..${OsmConfig.maxRadiusMeters} m" }
    }
}

object OsmConvert {
    fun osmId(type: String, id: Long) = "osm:$type/$id"

    fun position(el: OsmElement): LatLng? {
        if (el.type == "node") {
            val lat = el.lat ?: return null
            val lon = el.lon ?: return null
            return if (lat.isFinite() && lon.isFinite()) LatLng(lat, lon) else null
        }
        return el.center?.let { LatLng(it.lat, it.lon) }
    }

    /**
     * OSM element → engine Spot. status = VERIFIED: public, mapped places (players can
     * still report them; 2+ reports hide them). Religious places start unapproved.
     */
    fun toSpot(el: OsmElement): Spot? {
        val cls = OsmClassify.classifySpot(el.tags) ?: return null
        val pos = position(el) ?: return null
        return Spot(
            id = osmId(el.type, el.id),
            name = el.tags["name:hi"] ?: el.tags["name"] ?: el.tags["name:en"] ?: "",
            type = cls.type,
            source = SpotSource.OSM,
            status = SpotStatus.VERIFIED,
            lat = pos.lat,
            lng = pos.lng,
            isPrivate = OsmClassify.isPrivateAccess(el.tags),
            isReligious = cls.isReligious,
            religiousApproved = false,
        )
    }

    fun toHazards(el: OsmElement): List<Hazard> {
        val kind = OsmClassify.classifyHazard(el.tags) ?: return emptyList()
        fun path(g: List<OsmPoint>?) = g.orEmpty().map { LatLng(it.lat, it.lon) }
        return when (el.type) {
            "way" -> path(el.geometry).let { if (it.isEmpty()) emptyList() else listOf(Hazard(osmId(el.type, el.id), kind, it)) }
            "relation" -> el.memberGeometries.orEmpty().mapIndexedNotNull { i, g ->
                path(g).takeIf { it.isNotEmpty() }?.let { Hazard("${osmId(el.type, el.id)}#$i", kind, it) }
            }
            else -> position(el)?.let { listOf(Hazard(osmId(el.type, el.id), kind, listOf(it))) } ?: emptyList()
        }
    }

    /** Named spots first, then nodes (exact position) over way/relation centres. */
    private fun rank(s: Spot) = (if (s.name.isNotEmpty()) 0 else 2) + (if (s.id.startsWith("osm:node/")) 0 else 1)

    /**
     * The same place is often mapped twice (temple node + building outline). Keeps one
     * spot per type within `meters` when names match or one is unnamed.
     */
    fun dedupe(spots: List<Spot>, meters: Double = OsmConfig.dedupeMeters): List<Spot> {
        val kept = ArrayList<Spot>()
        for (s in spots.withIndex().sortedWith(compareBy({ rank(it.value) }, { it.index })).map { it.value }) {
            val dup = kept.any {
                it.type == s.type && (it.name.isEmpty() || s.name.isEmpty() || it.name == s.name) && haversine(it, s) < meters
            }
            if (!dup) kept.add(s)
        }
        return kept
    }

    /** Overpass JSON text → elements. Skips malformed entries instead of failing the whole area. */
    fun parseElements(json: String): List<OsmElement> {
        val root = MiniJson.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("Overpass: not an object")
        val els = root["elements"] as? List<*> ?: throw IllegalArgumentException("Overpass: no elements array")
        return els.mapNotNull { e ->
            val m = e as? Map<*, *> ?: return@mapNotNull null
            val type = m["type"] as? String ?: return@mapNotNull null
            val id = (m["id"] as? Double)?.toLong() ?: return@mapNotNull null
            OsmElement(
                type = type,
                id = id,
                lat = m["lat"] as? Double,
                lon = m["lon"] as? Double,
                center = point(m["center"]),
                tags = (m["tags"] as? Map<*, *>)?.entries
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }?.toMap().orEmpty(),
                geometry = points(m["geometry"]),
                memberGeometries = (m["members"] as? List<*>)?.map { mem -> points((mem as? Map<*, *>)?.get("geometry")).orEmpty() },
            )
        }
    }

    private fun point(x: Any?): OsmPoint? {
        val m = x as? Map<*, *> ?: return null
        val lat = m["lat"] as? Double ?: return null
        val lon = m["lon"] as? Double ?: return null
        return OsmPoint(lat, lon)
    }

    private fun points(x: Any?): List<OsmPoint>? = (x as? List<*>)?.mapNotNull(::point)
}

data class AreaData(
    val spots: List<Spot>,
    val hazards: List<Hazard>,
    val osmElements: Int,
    /** False when no hazard data could be loaded: the hunt is then not checked against roads/water. */
    val hazardsChecked: Boolean = true,
)

/** Overpass responses (spot query, hazard query) → engine input. */
fun buildArea(spotJson: String, hazardJson: String): AreaData {
    val spotEls = OsmConvert.parseElements(spotJson)
    val spots = OsmConvert.dedupe(spotEls.mapNotNull(OsmConvert::toSpot))
    val hazards = OsmConvert.parseElements(hazardJson).flatMap(OsmConvert::toHazards)
    return AreaData(spots, hazards, spotEls.size)
}

private val PANCHAYAT_WORDS = listOf("panchayat", "panchayath", "gram sabha", "gram sachivalay", "sachivalaya", "पंचायत", "ग्राम सभा", "सचिवालय", "ग्राम सचिवालय")

/** "Gram Panchayat Bhawan", "ग्राम पंचायत भवन", "Gram Sachivalay"… */
fun looksLikePanchayat(name: String): Boolean = name.lowercase().let { n -> PANCHAYAT_WORDS.any { it in n } }
