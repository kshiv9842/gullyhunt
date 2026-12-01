package com.gullyhunt.play

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FanfareTest {
    private val rate = 22050

    private fun loudestWindowMs(pcm: ShortArray): Int {
        val win = rate / 50 // 20 ms
        var best = 0; var bestSum = -1L
        var i = 0
        while (i + win <= pcm.size) {
            var sum = 0L
            for (j in i until i + win) sum += abs(pcm[j].toInt())
            if (sum > bestSum) { bestSum = sum; best = i }
            i += win
        }
        return best * 1000 / rate
    }

    /** Every size of award in every tune. */
    private fun all(block: (Fanfare, FanfareTune, ShortArray) -> Unit) =
        Fanfare.entries.forEach { k -> FanfareTune.entries.forEach { t -> block(k, t, fanfarePcm(k, rate, tune = t)) } }

    @Test
    fun lengthMatchesKind() = all { k, t, pcm ->
        assertEquals(rate * k.lengthMs / 1000, pcm.size, "$k $t")
    }

    @Test
    fun loudNeverClipsAndNotSilent() = all { k, t, pcm ->
        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue(peak > Short.MAX_VALUE * 0.6, "$k $t too quiet: $peak")
        assertTrue(peak <= (Short.MAX_VALUE * 0.9).toInt() + 1, "$k $t clips: $peak")
    }

    @Test
    fun biggestHitLandsWithTheAnimation() = all { k, t, pcm ->
        val at = loudestWindowMs(pcm)
        assertTrue(at in (k.impactMs - 40)..(k.impactMs + 120), "$k $t loudest at $at, impact ${k.impactMs}")
    }

    @Test
    fun tunesReallyDiffer() {
        val sounds = FanfareTune.entries.map { fanfarePcm(Fanfare.BIG, rate, tune = it).toList() }
        assertEquals(sounds.size, sounds.toSet().size)
    }

    @Test
    fun nextTune_unheardFirst_neverTheLastTwo() {
        val rng = kotlin.random.Random(1)
        val heard = mutableSetOf<FanfareTune>()
        val played = mutableListOf<FanfareTune>()
        // The first six wins play six different tunes (a little collection).
        repeat(6) {
            val t = nextTune(heard, played, rng)
            assertTrue(t !in heard, "repeated $t before all were heard")
            heard += t; played += t
        }
        assertEquals(FanfareTune.entries.toSet(), heard)
        // Afterwards: never one of the last two.
        repeat(200) {
            val t = nextTune(heard, played, rng)
            assertTrue(t !in played.takeLast(2), "$t right after ${played.takeLast(2)}")
            played += t
        }
    }

    @Test
    fun sameSeedSameSound() {
        assertContentEquals(fanfarePcm(Fanfare.BIG, rate, 3), fanfarePcm(Fanfare.BIG, rate, 3))
    }

    @Test
    fun endsQuiet() = all { k, t, pcm ->
        val tail = pcm.takeLast(rate / 50).maxOf { abs(it.toInt()) }
        assertTrue(tail < Short.MAX_VALUE * 0.05, "$k $t tail $tail")
    }
}
