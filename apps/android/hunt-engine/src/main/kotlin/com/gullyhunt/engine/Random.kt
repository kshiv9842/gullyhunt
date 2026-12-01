package com.gullyhunt.engine

/** Seeded random numbers in [0, 1). */
fun interface Rng {
    fun next(): Double
}

/** Deterministic 32-bit FNV-1a hash of a string (UTF-16 code units, like JS `charCodeAt`). */
fun hashString(s: String): Long {
    var h = 0x811c9dc5.toInt()
    for (ch in s) {
        h = h xor ch.code
        h *= 0x01000193
    }
    return h.toLong() and 0xffffffffL
}

/** mulberry32, bit-identical to packages/hunt-engine/src/random.ts. */
fun createRng(seed: Long): Rng {
    var a = seed.toInt()
    return Rng {
        a += 0x6d2b79f5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }
}

fun createRng(seed: String): Rng = createRng(hashString(seed))

/** Picks an index with probability proportional to weights (all > 0). */
fun weightedPick(weights: List<Double>, rng: Rng): Int {
    val total = weights.sum()
    var r = rng.next() * total
    for (i in weights.indices) {
        r -= weights[i]
        if (r <= 0) return i
    }
    return weights.size - 1
}

/** Fisher–Yates shuffle (returns a new list). */
fun <T> shuffle(items: List<T>, rng: Rng): List<T> {
    val a = items.toMutableList()
    for (i in a.size - 1 downTo 1) {
        val j = kotlin.math.floor(rng.next() * (i + 1)).toInt()
        val tmp = a[i]; a[i] = a[j]; a[j] = tmp
    }
    return a
}
