package com.gullyhunt.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Synthetic test data only. Mirrors packages/hunt-engine/test/helpers.ts.

/** Demo origin somewhere in Kanpur Nagar district. */
val ORIGIN = LatLng(26.45, 80.33)

/** 10:00 IST on 2026-11-17 (04:30 UTC). */
const val MORNING = 1_794_889_800_000L

/** Epoch millis for a UTC time on 2026-11-17. */
fun utc(hour: Int, minute: Int): Long = 1_794_873_600_000L + (hour * 60L + minute) * 60_000L

private val TYPES = listOf(
    SpotType.TEMPLE, SpotType.SCHOOL, SpotType.HAND_PUMP, SpotType.WELL,
    SpotType.SHOP, SpotType.TREE, SpotType.POND, SpotType.PANCHAYAT_BHAWAN,
)

/** Moves `p` by dx/dy meters. */
fun offset(p: Point, dxMeters: Double, dyMeters: Double): LatLng {
    val dLat = dyMeters / 111_320
    val dLng = dxMeters / (111_320 * cos(p.lat * PI / 180))
    return LatLng(p.lat + dLat, p.lng + dLng)
}

fun spot(id: String, type: SpotType, at: Point): Spot =
    Spot(id, id, type, SpotSource.SPOT_BANK, SpotStatus.VERIFIED, at.lat, at.lng)

/** `n` verified spots scattered uniformly inside `radius` meters of `center`. */
fun scatterSpots(center: Point, n: Int, radius: Double, seed: Long = 1): List<Spot> {
    val rng = createRng(seed)
    return (0 until n).map { i ->
        val r = radius * sqrt(rng.next())
        val a = rng.next() * 2 * PI
        val p = offset(center, r * cos(a), r * sin(a))
        val type = TYPES[i % TYPES.size]
        Spot(
            id = "s$i", name = "Spot $i", type = type, source = SpotSource.SPOT_BANK,
            status = SpotStatus.VERIFIED, lat = p.lat, lng = p.lng,
            isReligious = type == SpotType.TEMPLE, religiousApproved = true,
        )
    }
}
