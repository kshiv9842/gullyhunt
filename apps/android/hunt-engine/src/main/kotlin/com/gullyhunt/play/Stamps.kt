package com.gullyhunt.play

import com.gullyhunt.engine.SpotType

/**
 * "Mera Gaon" stamp book: one stamp per kind of place found. Collecting the set is the reason
 * to come back, not points. Designed so most villages can complete it: all religious places
 * share one stamp (and are photographed from outside only), wells and ponds share one
 * "from a distance" stamp, and photo challenges have their own.
 */
enum class Stamp(val types: Set<SpotType>) {
    RELIGIOUS(setOf(SpotType.TEMPLE, SpotType.MOSQUE, SpotType.CHURCH, SpotType.GURUDWARA)),
    SCHOOL(setOf(SpotType.SCHOOL)),
    HAND_PUMP(setOf(SpotType.HAND_PUMP)),
    SHOP(setOf(SpotType.SHOP)),
    PANCHAYAT(setOf(SpotType.PANCHAYAT_BHAWAN)),
    TREE(setOf(SpotType.TREE)),
    STATUE(setOf(SpotType.STATUE)),
    PLAYGROUND(setOf(SpotType.PLAYGROUND)),
    WATER_TANK(setOf(SpotType.WATER_TANK)),
    BUS_STOP(setOf(SpotType.BUS_STOP)),
    WATER_FROM_AFAR(setOf(SpotType.WELL, SpotType.POND)),
    CHALLENGE(emptySet());

    companion object {
        /** The stamp a checked-in outdoor stop gives (none for Ghar Mode or "other" places). */
        fun forStop(type: SpotType?, isChallenge: Boolean, isHome: Boolean): Stamp? = when {
            isHome -> null
            isChallenge -> CHALLENGE
            type == null -> null
            else -> entries.firstOrNull { type in it.types }
        }
    }
}


/** Stamp a new check-in adds, or null when it's not new (or gives none). */
fun newStamp(collected: Set<Stamp>, stop: Stamp?): Stamp? = stop?.takeIf { it !in collected }
