package com.gullyhunt.spots

import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.HuntMode
import com.gullyhunt.engine.HuntRequest
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.generateHunt
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Opt-in: runs real Overpass responses through the parser and engine. Skipped unless
 * GULLYHUNT_AREA_DIR points at a folder with spots.json, hazards.json and origin.txt ("lat,lng").
 * Keep such data out of the repo (it is a real place).
 */
class RealDataSmokeTest {
    @Test fun `real Overpass data parses and gives a hunt`() {
        val dir = System.getenv("GULLYHUNT_AREA_DIR")?.let(::File) ?: return
        val (lat, lng) = File(dir, "origin.txt").readText().trim().split(",").map { it.trim().toDouble() }
        val osm = buildArea(File(dir, "spots.json").readText(), File(dir, "hazards.json").readText())
        // Optional Google Places responses: google_1.json, google_2.json, ...
        val google = dir.listFiles { f -> f.name.startsWith("google_") }.orEmpty().sortedBy { it.name }
            .flatMap { GooglePlacesParse.nearby(it.readText()) }.mapNotNull(GooglePlacesConvert::toSpot)
        val area = osm.copy(spots = MapplsConvert.merge(osm.spots, google))
        println("osm=${osm.spots.size} google=${google.size} merged=${area.spots.size} hazards=${area.hazards.size}")
        for (d in Difficulty.entries) {
            val r = generateHunt(HuntRequest(LatLng(lat, lng), d, HuntMode.SOLO, area.spots, area.hazards, nowMillis = 1_794_889_800_000L, seed = "smoke"))
            println("  " + r.spots.joinToString { "${it.type.wire}:${it.source}" })
            println("$d ok=${r.ok} stops=${r.stops.size} spots=${r.spots.size} km=${r.totalMeters / 1000.0} min=${r.estimatedMinutes} relax=${r.relaxations} stats=${r.filterStats}")
            assertTrue(r.ok)
        }
    }
}
