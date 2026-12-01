package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Synthetic pixels only.
class VerifyTest {
    private fun solid(rgb: Int, n: Int = 400) = IntArray(n) { (0xFF shl 24) or rgb }
    private fun mix(a: Int, b: Int, shareA: Double, n: Int = 400) =
        IntArray(n) { i -> (0xFF shl 24) or if (i < n * shareA) a else b }

    @Test fun `blank or dark photos are bad`() {
        assertEquals(LocalVerdict.BAD_PHOTO, localVerdict("book", solid(0x000000), emptyList()))
        assertEquals(LocalVerdict.BAD_PHOTO, localVerdict("book", solid(0xFFFFFF), emptyList()))
    }

    @Test fun `colour challenges count pixels`() {
        assertEquals(LocalVerdict.MATCH, localVerdict("red_object", mix(0xD32F2F, 0x777777, 0.3), emptyList()))
        // Not enough of the colour is never a reject on its own: the AI decides.
        assertEquals(LocalVerdict.UNSURE, localVerdict("red_object", mix(0x1E88E5, 0x777777, 0.5), emptyList()))
        assertEquals(LocalVerdict.MATCH, localVerdict("blue_door", mix(0x1E88E5, 0x777777, 0.4), emptyList()))
        assertTrue(colorShare(solid(0x808080), ColorTarget.RED) == 0.0) // grey has no colour
        assertTrue(hueOf((0xFF shl 24) or 0xFF0000) in 0f..1f || hueOf((0xFF shl 24) or 0xFF0000) >= 359f)
    }

    @Test fun `green under a warm indoor bulb still counts`() {
        // Olive/yellowish green object (as a yellow bulb shows it) on a warm, orange-ish wall.
        val warm = mix(0x8C9A3C, 0xC9A27A, 0.25)
        assertEquals(LocalVerdict.MATCH, localVerdict("green_object", warm, emptyList()))
        // Dark bottle green on a grey table.
        assertEquals(LocalVerdict.MATCH, localVerdict("green_object", mix(0x2E5E3A, 0x8A8A8A, 0.2), emptyList()))
        // A plain white/grey wall has no green.
        assertTrue(colorShare(mix(0xEEEEEE, 0x999999, 0.5), ColorTarget.GREEN) == 0.0)
    }

    @Test fun `labels confirm, but missing labels never reject`() {
        val grey = solid(0x6D6D6D)
        assertEquals(LocalVerdict.MATCH, localVerdict("clock", grey, listOf("Clock" to 0.82f)))
        assertEquals(LocalVerdict.UNSURE, localVerdict("clock", grey, listOf("Clock" to 0.3f)))
        assertEquals(LocalVerdict.UNSURE, localVerdict("clock", grey, listOf("Cat" to 0.95f)))
        assertEquals(LocalVerdict.UNSURE, localVerdict("unknown_label", grey, listOf("Cat" to 0.95f)))
    }

    @Test fun `nothing is accepted blindly`() {
        assertEquals(Decision.ACCEPT_AI, decide(LocalVerdict.UNSURE, true))
        assertEquals(Decision.REJECT, decide(LocalVerdict.MATCH, false))
        assertEquals(Decision.ACCEPT_LOCAL, decide(LocalVerdict.MATCH, null))
        assertEquals(Decision.QUEUE, decide(LocalVerdict.UNSURE, null))
        assertEquals(Decision.REJECT, decide(LocalVerdict.BAD_PHOTO, true))
        assertEquals(Decision.REJECT, decide(LocalVerdict.MISMATCH, null))
    }

    @Test fun `the same photo can't be used twice`() {
        val g = IntArray(72) { (it * 37) % 256 }
        val h = dHash(g)
        val nearlySame = dHash(IntArray(72) { i -> if (i == 5) g[i] + 1 else g[i] })
        assertTrue(isDuplicate(nearlySame, listOf(h)))
        val other = dHash(IntArray(72) { 255 - g[it] })
        assertFalse(isDuplicate(other, listOf(h)))
        assertEquals(0, hammingBits(h, h))
    }

    @Test fun `every colour and label key is a real verify label`() {
        val known = com.gullyhunt.engine.GENERIC_CHALLENGES.map { it.verifyLabel }.toSet() +
            HOME_CHALLENGES.map { it.verifyLabel }.toSet() +
            com.gullyhunt.engine.SpotType.entries.map { it.wire }.toSet()
        (COLOR_TARGETS.keys + LABEL_MATCHES.keys).forEach { assertTrue(it in known, "unknown verify label $it") }
    }
}
