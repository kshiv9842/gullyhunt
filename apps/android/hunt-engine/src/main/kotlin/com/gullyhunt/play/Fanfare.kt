package com.gullyhunt.play

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * The award sounds: six desi tunes ([FanfareTune]), each a short build-up that ends in one big
 * hit, then a ringing tail. Made from maths, with no sound files and nothing to license. The
 * award animation lands on [Fanfare.impactMs], so the screen and the hit match.
 *
 * BIG is for a check-in or a new stamp, SMALL for the other awards (quiz, post, bonus).
 */
enum class Fanfare(val lengthMs: Int, val impactMs: Int) {
    BIG(lengthMs = 2400, impactMs = 860),
    SMALL(lengthMs = 1400, impactMs = 420),
}

/**
 * Six tunes, so a win sounds (and looks) different each time (owner, 1 Dec 2026). Names in
 * both app languages; the app pairs each with its own animation.
 */
enum class FanfareTune(val en: String, val hi: String) {
    DHOL("Dhol-Nagada", "ढोल-नगाड़ा"),
    SHEHNAI("Shehnai", "शहनाई"),
    GHANTI("Temple bell", "मंदिर की घंटी"),
    BANSURI("Bansuri", "बाँसुरी"),
    TABLA("Tabla tihai", "तबला तिहाई"),
    GHUNGROO("Ghungroo", "घुँघरू"),
}

/**
 * The next tune: one the player hasn't heard yet if any is left (a little collection to
 * finish), otherwise any tune except the last two played. Pure; `rng` injected for tests.
 */
fun nextTune(heard: Set<FanfareTune>, recent: List<FanfareTune>, rng: Random): FanfareTune {
    val notRecent = FanfareTune.entries.filter { it !in recent.takeLast(2) }
    val fresh = notRecent.filter { it !in heard }
    val pool = fresh.ifEmpty { notRecent }.ifEmpty { FanfareTune.entries }
    return pool[rng.nextInt(pool.size)]
}

/** Mono 16-bit PCM for [kind] played as [tune]. The same [seed] always gives the same samples. */
fun fanfarePcm(kind: Fanfare, sampleRate: Int = 22050, seed: Long = 7L, tune: FanfareTune = FanfareTune.DHOL): ShortArray {
    val out = FloatArray(sampleRate * kind.lengthMs / 1000)
    val rng = Random(seed)
    val s = Synth(out, sampleRate, rng)
    val impact = kind.impactMs / 1000.0
    val big = kind == Fanfare.BIG
    // Build-up times are written for BIG (hit at 0.86 s) and squeezed for SMALL.
    val k = impact / 0.86
    fun at(t: Double) = t * k
    // After the hit: time left before the end, minus a little silence.
    val tail = (kind.lengthMs / 1000.0 - impact - 0.12).coerceAtLeast(0.3)
    // Sa = D4; Bhupali-like steps (Sa Re Ga Pa Dha Sa').
    val sa = 293.66
    val re = sa * 9 / 8; val ga = sa * 5 / 4; val pa = sa * 3 / 2; val dha = sa * 5 / 3; val sa2 = sa * 2

    when (tune) {
        FanfareTune.DHOL -> {
            if (big) {
                s.dha(0.0); s.ti(0.15, 0.5); s.ti(0.30, 0.5); s.dha(0.45)
                // The roll speeds up into the hit.
                listOf(0.58, 0.66, 0.72, 0.77, 0.81, 0.84).forEachIndexed { i, t -> s.ti(t, 0.35 + i * 0.08) }
            } else {
                s.ti(0.0, 0.45); s.ti(0.12, 0.5); s.ti(0.22, 0.55); s.ti(0.30, 0.6); s.ti(0.36, 0.65)
            }
            // Nagada: deep hit, a thump of low noise, and a long brassy shimmer (jhanjh).
            s.hit(impact, 110.0, 42.0, if (big) 1.3 else 0.8, 1.0)
            s.noise(impact, 0.12, 0.6, Synth.Filter.LOW, 400.0)
            s.noise(impact + 0.02, if (big) 1.4 else 0.7, 0.22, Synth.Filter.HIGH, 5000.0)
            val chimes = if (big) listOf(880.0, 1175.0, 1320.0, 1760.0) else listOf(1175.0, 1760.0)
            chimes.forEachIndexed { i, f -> s.chime(impact + 0.19 + i * 0.09, f) }
        }
        FanfareTune.SHEHNAI -> {
            // A rising wedding phrase on the reed, then the hit lands on high Sa.
            val notes = if (big) listOf(sa, re, ga, pa, dha) else listOf(ga, pa, dha)
            val step = (impact - 0.04) / notes.size
            notes.forEachIndexed { i, f -> s.reed(i * step, f, step * 1.05, 0.22) }
            s.hit(impact, 130.0, 60.0, 0.5, 0.9)
            s.reed(impact, sa2, tail * 0.9, 0.42)
            s.chime(impact + 0.15, 1175.0)
        }
        FanfareTune.GHANTI -> {
            // Small temple bells ring faster and faster, then the big bell.
            listOf(0.0, 0.3, 0.52, 0.68, 0.78).forEach { t -> s.bell(at(t), 1320.0, 0.45, 0.2) }
            s.bell(impact, 440.0, tail, 0.85)
            s.hit(impact, 120.0, 55.0, 0.35, 0.7)
            s.bell(impact + 0.25, 880.0, tail * 0.6, 0.22)
        }
        FanfareTune.BANSURI -> {
            // A quick flute run up the scale, then a long high note over a soft hit.
            val run = if (big) listOf(sa, re, ga, pa, dha, sa2) else listOf(pa, dha, sa2)
            val start = if (big) 0.18 else 0.05
            val step = (impact - start - 0.02) / run.size
            run.forEachIndexed { i, f -> s.flute(start + i * step, f, step * 1.1, 0.24) }
            s.hit(impact, 100.0, 50.0, 0.4, 0.85)
            s.flute(impact, sa2 * 1.5, tail * 0.85, 0.36)
            s.chime(impact + 0.2, 1760.0)
        }
        FanfareTune.TABLA -> {
            // Tihai: the same little phrase three times, the third "dha" lands on the hit.
            val phrase = if (big) 0.28 else 0.13
            for (r in 0 until 3) {
                val t0 = impact - (3 - r) * phrase
                s.na(t0, 0.3); s.ti(t0 + phrase * 0.33, 0.35); s.ti(t0 + phrase * 0.55, 0.35); s.na(t0 + phrase * 0.75, 0.3)
            }
            s.hit(impact, 150.0, 70.0, if (big) 0.9 else 0.5, 1.0)
            s.noise(impact, 0.08, 0.5, Synth.Filter.BAND, 1800.0)
            s.na(impact + 0.25, 0.25)
            s.chime(impact + 0.3, 1320.0)
        }
        FanfareTune.GHUNGROO -> {
            // Ankle bells shake faster and faster, a stamp of the foot, then a shimmer.
            var t = 0.0
            var gap = if (big) 0.16 else 0.09
            while (t < impact - 0.05) { s.jingle(t, 0.18 + 0.2 * t / impact); t += gap; gap *= 0.86 }
            s.hit(impact, 120.0, 50.0, 0.45, 0.95)
            s.jingle(impact, 0.6)
            s.noise(impact + 0.02, tail * 0.8, 0.2, Synth.Filter.HIGH, 6500.0)
            listOf(1760.0, 2350.0).forEachIndexed { i, f -> s.chime(impact + 0.2 + i * 0.12, f) }
        }
    }
    return s.finish()
}

private class Synth(val out: FloatArray, val rate: Int, val rng: Random) {
    enum class Filter { LOW, HIGH, BAND }

    fun dha(t: Double) { hit(t, 150.0, 70.0, 0.32, 0.8); noise(t, 0.05, 0.25, Filter.BAND, 1800.0) }
    fun ti(t: Double, gain: Double) = noise(t, 0.06, gain, Filter.BAND, 2400.0)

    /** Drum skin: a sine that falls from [f0] to [f1] while it fades. */
    fun hit(t: Double, f0: Double, f1: Double, dur: Double, gain: Double) {
        val start = (t * rate).toInt()
        val n = (dur * rate).toInt()
        val sweep = dur * 0.6
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val time = i.toDouble() / rate
            val f = if (time < sweep) f0 * (f1 / f0).pow(time / sweep) else f1
            phase += 2 * PI * f / rate
            out[idx] += (sin(phase) * envelope(time, dur) * gain).toFloat()
        }
    }

    /** Filtered noise burst that dies away (slap, thump or cymbal). */
    fun noise(t: Double, dur: Double, gain: Double, filter: Filter, freq: Double) {
        val start = (t * rate).toInt()
        val n = (dur * rate).toInt()
        val bq = Biquad(filter, freq, rate.toDouble())
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val raw = (rng.nextDouble() * 2 - 1) * (1.0 - i.toDouble() / n).pow(3)
            out[idx] += (bq.step(raw) * gain).toFloat()
        }
    }

    /** Tabla "na": a short ringing pitched stroke. */
    fun na(t: Double, gain: Double) { hit(t, 620.0, 560.0, 0.18, gain); noise(t, 0.03, gain * 0.5, Filter.BAND, 3000.0) }

    /** Shehnai-like reed: bright harmonics with a quick vibrato, held then faded. */
    fun reed(t: Double, freq: Double, dur: Double, gain: Double) {
        val amps = doubleArrayOf(1.0, 0.7, 0.5, 0.35, 0.22, 0.12)
        tone(
            t, dur, gain, attack = 0.02,
            shape = { time, phase ->
                var v = 0.0
                for (h in amps.indices) v += amps[h] * sin(phase * (h + 1) + 0.03 * sin(2 * PI * 5.5 * time))
                v / 2.9
            },
            freqAt = { time -> freq * (1 + 0.012 * sin(2 * PI * 5.5 * time)) },
        )
    }

    /** Bansuri-like flute: a pure tone with a little second harmonic and breath. */
    fun flute(t: Double, freq: Double, dur: Double, gain: Double) {
        tone(
            t, dur, gain, attack = 0.04,
            shape = { _, phase -> (sin(phase) + 0.18 * sin(2 * phase)) / 1.18 },
            freqAt = { time -> freq * (1 + 0.006 * sin(2 * PI * 4.5 * time)) },
        )
        noise(t, dur * 0.5, gain * 0.08, Filter.BAND, freq * 2)
    }

    /** Temple bell: inharmonic partials that ring and fade at different speeds. */
    fun bell(t: Double, freq: Double, dur: Double, gain: Double) {
        val parts = doubleArrayOf(1.0, 2.4, 3.9, 5.4, 6.8)
        val amps = doubleArrayOf(1.0, 0.6, 0.4, 0.25, 0.15)
        val start = (t * rate).toInt()
        val n = (dur * rate).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val time = i.toDouble() / rate
            var v = 0.0
            for (p in parts.indices) v += amps[p] * sin(2 * PI * freq * parts[p] * time) * exp(-time * (2.5 + p * 1.8) / dur)
            val attack = if (time < 0.003) time / 0.003 else 1.0
            out[idx] += (v / 2.4 * attack * gain * envelope(time, dur).coerceAtLeast(0.0)).toFloat()
        }
    }

    /** Ghungroo: a cluster of tiny high bells plus a rattle. */
    fun jingle(t: Double, gain: Double) {
        noise(t, 0.08, gain * 0.6, Filter.HIGH, 6000.0)
        listOf(4200.0, 5300.0, 6100.0).forEachIndexed { i, f -> ping(t + i * 0.008, f, 0.12, gain * 0.35) }
    }

    private fun ping(t: Double, freq: Double, dur: Double, gain: Double) {
        val start = (t * rate).toInt()
        val n = (dur * rate).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val time = i.toDouble() / rate
            out[idx] += (sin(2 * PI * freq * time) * envelope(time, dur) * gain).toFloat()
        }
    }

    /** A held tone: [shape] (time, phase) → -1..1 at [freqAt] (time), soft attack, faded end. */
    private inline fun tone(t: Double, dur: Double, gain: Double, attack: Double, shape: (Double, Double) -> Double, freqAt: (Double) -> Double) {
        val start = (t * rate).toInt()
        val n = (dur * rate).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val time = i.toDouble() / rate
            phase += 2 * PI * freqAt(time) / rate
            val env = when {
                time < attack -> time / attack
                time > dur * 0.55 -> exp(ln(1e-3) * (time - dur * 0.55) / (dur * 0.45))
                else -> 1.0
            }
            out[idx] += (shape(time, phase) * env * gain).toFloat()
        }
    }

    /** Soft triangle bell for the "gold" sparkle. */
    fun chime(t: Double, freq: Double) {
        val start = (t * rate).toInt()
        val dur = 0.7
        val n = (dur * rate).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx !in out.indices) break
            val time = i.toDouble() / rate
            val p = (time * freq) % 1.0
            val tri = 4 * kotlin.math.abs(p - 0.5) - 1
            out[idx] += (tri * envelope(time, dur) * 0.18).toFloat()
        }
    }

    /** 6 ms attack, then an exponential fade to silence at [dur]. */
    private fun envelope(time: Double, dur: Double): Double {
        val attack = 0.006
        return if (time < attack) time / attack else exp(ln(1e-4) * ((time - attack) / (dur - attack)))
    }

    /** Peak to 90 %, a gentle tanh so stacked hits never clip, then 16-bit. */
    fun finish(): ShortArray {
        var peak = 1e-9f
        for (v in out) peak = maxOf(peak, kotlin.math.abs(v))
        val norm = 1.0 / peak
        return ShortArray(out.size) { i ->
            val v = tanh(out[i] * norm * 1.2) / tanh(1.2) * 0.9
            (v * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

/** RBJ cookbook biquad (one channel). */
private class Biquad(type: Synth.Filter, freq: Double, rate: Double) {
    private val b0: Double; private val b1: Double; private val b2: Double
    private val a1: Double; private val a2: Double
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    init {
        val w = 2 * PI * freq / rate
        val q = if (type == Synth.Filter.BAND) 1.5 else 0.707
        val alpha = sin(w) / (2 * q)
        val c = cos(w)
        val a0 = 1 + alpha
        val (n0, n1, n2) = when (type) {
            Synth.Filter.LOW -> Triple((1 - c) / 2, 1 - c, (1 - c) / 2)
            Synth.Filter.HIGH -> Triple((1 + c) / 2, -(1 + c), (1 + c) / 2)
            Synth.Filter.BAND -> Triple(alpha, 0.0, -alpha)
        }
        b0 = n0 / a0; b1 = n1 / a0; b2 = n2 / a0
        a1 = -2 * c / a0; a2 = (1 - alpha) / a0
    }

    fun step(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }
}
