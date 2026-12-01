package com.gullyhunt.play

/**
 * Hindi (Devanagari) → readable Roman letters, for showing place names to players who chose
 * English. Many mapped places only have a Hindi name ("गीता किराना स्टोर" → "Gita Kirana Stor").
 * Display only: stored names and answer checks keep the original text.
 *
 * Simple Hindi rules: the hidden "a" after a consonant is dropped at the end of a word and
 * between two sounded consonants ("सिद्धार्थम" → "Siddhartham", "एसडीयू" → "Esdiyu").
 * Text without Devanagari comes back unchanged.
 */
object Roman {
    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        // Letters with a nukta, precomposed (क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़).
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y",
    )

    /** With a nukta (U+093C) after them, as two characters. */
    private val NUKTA = mapOf('क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'य' to "y")

    private val VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e",
    )

    private val SIGNS = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e",
    )

    private const val VIRAMA = '्'
    private const val NUKTA_SIGN = '़'

    private fun isDevanagari(c: Char) = c in 'ऀ'..'ॿ'

    fun hasDevanagari(text: String): Boolean = text.any(::isDevanagari)

    /** [text] with every Devanagari word written in Roman letters, each word capitalised. */
    fun of(text: String): String {
        if (!hasDevanagari(text)) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            if (isWordChar(text[i])) {
                var j = i
                while (j < text.length && isWordChar(text[j])) j++
                out.append(word(text.substring(i, j)).replaceFirstChar { it.uppercaseChar() })
                i = j
            } else {
                out.append(
                    when (val c = text[i]) {
                        '।', '॥' -> '.'
                        in '०'..'९' -> '0' + (c - '०')
                        else -> c
                    },
                )
                i++
            }
        }
        return out.toString()
    }

    private fun isWordChar(c: Char) = isDevanagari(c) && c != '।' && c != '॥' && c !in '०'..'९'

    /** One sound: a consonant (with its vowel, or none) or a standalone vowel, plus a nasal. */
    private class Unit(val consonant: String?, var vowel: String?, val inherent: Boolean, var nasal: String = "")

    private fun word(w: String): String {
        val units = mutableListOf<Unit>()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            when {
                c in CONSONANTS -> {
                    var cons = CONSONANTS.getValue(c)
                    i++
                    if (i < w.length && w[i] == NUKTA_SIGN) { cons = NUKTA[c] ?: cons; i++ }
                    when {
                        i < w.length && w[i] == VIRAMA -> { units += Unit(cons, null, inherent = false); i++ }
                        i < w.length && w[i] in SIGNS -> { units += Unit(cons, SIGNS.getValue(w[i]), inherent = false); i++ }
                        else -> units += Unit(cons, "a", inherent = true)
                    }
                }
                c in VOWELS -> { units += Unit(null, VOWELS.getValue(c), inherent = false); i++ }
                c == 'ं' || c == 'ँ' -> { units.lastOrNull()?.let { it.nasal = "n" }; i++ }
                c == 'ः' -> { units.lastOrNull()?.let { it.nasal = "h" }; i++ }
                else -> i++ // stray signs
            }
        }
        dropSchwas(units)
        val sb = StringBuilder()
        units.forEachIndexed { k, u ->
            sb.append(u.consonant.orEmpty()).append(u.vowel.orEmpty())
            if (u.nasal == "n") {
                // "m" before p/b/m sounds: "चंपा" → "Champa".
                val next = units.getOrNull(k + 1)?.consonant
                sb.append(if (next != null && next[0] in "pbm") "m" else "n")
            } else sb.append(u.nasal)
        }
        return sb.toString()
    }

    /** Hindi drops the hidden "a" at a word's end and in V C(a) C V, scanning right to left. */
    private fun dropSchwas(units: List<Unit>) {
        if (units.size < 2) return
        fun sounded(u: Unit?) = u != null && u.vowel != null
        val last = units.lastIndex
        if (units[last].inherent && units[last].nasal.isEmpty()) units[last].vowel = null
        for (k in last - 1 downTo 1) {
            val u = units[k]
            if (!u.inherent || u.vowel == null || u.nasal.isNotEmpty()) continue
            val next = units[k + 1]
            if (sounded(units[k - 1]) && next.consonant != null && sounded(next)) u.vowel = null
        }
    }
}
