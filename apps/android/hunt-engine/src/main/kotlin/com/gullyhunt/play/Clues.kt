package com.gullyhunt.play

import com.gullyhunt.engine.SpotType
import com.gullyhunt.engine.createRng
import kotlin.math.floor

/**
 * The text a player sees for a stop. The riddle never contains the spot's name (that is the
 * answer). The hint (level 1) gives the kind of place and the name's first letter.
 */
data class Clue(val riddleHi: String, val riddleEn: String, val hintHi: String, val hintEn: String)

private data class R(val hi: String, val en: String)

/**
 * Offline riddles, used when the AI is unavailable and as the AI's fallback.
 * Several per type, so players in one village rarely get the same text (answers shared
 * on WhatsApp). Safety: never ask to go inside, touch water, climb or approach animals.
 */
private val RIDDLES: Map<SpotType, List<R>> = mapOf(
    SpotType.TEMPLE to listOf(
        R("घंटी बजती सुबह-शाम, फूल चढ़ें और जलते दीप। बाहर से एक फ़ोटो लो, अंदर जाने की ज़रूरत नहीं।",
            "Bells ring morning and evening, flowers and lamps are offered. Take a photo from outside; no need to go in."),
        R("जहाँ आरती की आवाज़ गूँजे और प्रसाद बँटे, उस जगह का दरवाज़ा ढूँढो।",
            "Find the doorway of the place where the aarti echoes and prasad is shared."),
        R("ऊपर झंडा लहराए, नीचे चप्पल उतरें। बाहर से पहचानो!",
            "A flag flies on top, shoes come off below. Recognise it from outside!"),
    ),
    SpotType.MOSQUE to listOf(
        R("जहाँ से अज़ान की आवाज़ आती है, उस इमारत को बाहर से ढूँढो।",
            "Find, from outside, the building the call to prayer comes from."),
        R("ऊँची मीनार, हरा या सफ़ेद रंग। गेट के बाहर से फ़ोटो लो।",
            "A tall minaret, often green or white. Take a photo from outside the gate."),
    ),
    SpotType.CHURCH to listOf(
        R("ऊपर एक क्रॉस, अंदर प्रार्थना। बाहर से इस इमारत को पहचानो।",
            "A cross on top, prayers inside. Recognise this building from outside."),
    ),
    SpotType.GURUDWARA to listOf(
        R("निशान साहिब लहराए और लंगर सबके लिए। गेट के बाहर से फ़ोटो लो।",
            "The Nishan Sahib flies and the langar is for everyone. Take a photo from outside the gate."),
    ),
    SpotType.SCHOOL to listOf(
        R("सुबह प्रार्थना, घंटी, और बच्चों का शोर। उसका गेट या बोर्ड ढूँढो।",
            "Morning assembly, a bell and children's noise. Find its gate or board."),
        R("जहाँ ABCD और क-ख-ग सीखते हैं, उस जगह का नाम-बोर्ड ढूँढो।",
            "Find the name board of the place where ABC and ka-kha-ga are learnt."),
        R("ब्लैकबोर्ड, चॉक और बेंच: इनका घर कहाँ है? गेट के बाहर से फ़ोटो लो।",
            "Blackboard, chalk and benches: where do they live? Photo from outside the gate."),
    ),
    SpotType.HAND_PUMP to listOf(
        R("हैंडल ऊपर-नीचे करो तो ठंडा पानी आए। गाँव का यह पुराना दोस्त ढूँढो।",
            "Move the handle up and down and cool water comes out. Find this old village friend."),
        R("न बिजली, न मोटर, फिर भी पानी देता है। क्या है?",
            "No electricity, no motor, still gives water. What is it?"),
    ),
    SpotType.WELL to listOf(
        R("गहरा, गोल और पुराना; कभी सब यहीं से पानी भरते थे। दूर से फ़ोटो लो, किनारे पर मत जाओ।",
            "Deep, round and old; everyone once drew water here. Photo from a distance, don't go to the edge."),
    ),
    SpotType.SHOP to listOf(
        R("नमक से टॉफ़ी तक सब मिलता है यहाँ। इस दुकान का बोर्ड ढूँढो।",
            "Everything from salt to toffee is sold here. Find this shop's board."),
        R("तराज़ू, थैली और हिसाब की कॉपी। उस दुकान तक पहुँचो।",
            "Scales, bags and an account book. Reach that shop."),
    ),
    SpotType.PANCHAYAT_BHAWAN to listOf(
        R("गाँव के फ़ैसले यहाँ होते हैं, प्रधान जी की बैठक। इस भवन का बोर्ड ढूँढो।",
            "Village decisions are made here, where the pradhan meets. Find this building's board."),
    ),
    SpotType.TREE to listOf(
        R("इतना पुराना कि दादा-दादी के ज़माने से खड़ा है। इस मशहूर पेड़ को ढूँढो।",
            "So old it has stood since grandparents' days. Find this famous tree."),
        R("गर्मी में सबको छाँव देता है, चौपाल इसके नीचे लगती है। कौन?",
            "Gives everyone shade in summer, people gather under it. Which one?"),
    ),
    SpotType.STATUE to listOf(
        R("न हिलता है, न बोलता, फिर भी सब उसे पहचानते हैं। इस मूर्ति या स्मारक को ढूँढो।",
            "Never moves, never speaks, yet everyone knows it. Find this statue or memorial."),
    ),
    SpotType.PLAYGROUND to listOf(
        R("झूला, फिसलपट्टी और ख़ूब शोर। खेलने की यह जगह ढूँढो।",
            "Swings, a slide and lots of noise. Find this place to play."),
    ),
    SpotType.WATER_TANK to listOf(
        R("सबसे ऊँचा खड़ा है और पूरे गाँव को पानी पिलाता है। दूर से फ़ोटो लो, ऊपर मत चढ़ो।",
            "Stands tallest and gives the whole village water. Photo from a distance, never climb it."),
    ),
    SpotType.BUS_STOP to listOf(
        R("यहाँ लोग इंतज़ार करते हैं, फिर पहिए उन्हें ले जाते हैं। कौन सी जगह?",
            "People wait here, then wheels take them away. Which place?"),
    ),
    SpotType.POND to listOf(
        R("दूर से देखो: पानी, कमल और किनारे पर बगुले। किनारे पर मत जाओ।",
            "Look from a distance: water, lotuses and herons. Don't go to the edge."),
    ),
    SpotType.OTHER to listOf(
        R("गाँव की एक ख़ास जगह जिसे सब जानते हैं। पास पहुँचकर देखो।",
            "A special place everyone in the village knows. Get close and look."),
    ),
)

private val TYPE_NAME = mapOf(
    SpotType.TEMPLE to R("मंदिर", "temple"), SpotType.MOSQUE to R("मस्जिद", "mosque"),
    SpotType.CHURCH to R("चर्च", "church"), SpotType.GURUDWARA to R("गुरुद्वारा", "gurudwara"),
    SpotType.SCHOOL to R("स्कूल", "school"), SpotType.HAND_PUMP to R("हैंडपंप", "hand pump"),
    SpotType.WELL to R("कुआँ", "well"), SpotType.SHOP to R("दुकान", "shop"),
    SpotType.PANCHAYAT_BHAWAN to R("पंचायत भवन", "panchayat office"), SpotType.TREE to R("पेड़", "tree"),
    SpotType.STATUE to R("मूर्ति / स्मारक", "statue / memorial"), SpotType.PLAYGROUND to R("खेल का मैदान", "playground"),
    SpotType.WATER_TANK to R("पानी की टंकी", "water tank"), SpotType.BUS_STOP to R("बस स्टॉप", "bus stop"),
    SpotType.POND to R("तालाब", "pond"), SpotType.OTHER to R("जगह", "place"),
)

fun typeNameHi(t: SpotType): String = TYPE_NAME.getValue(t).hi
fun typeNameEn(t: SpotType): String = TYPE_NAME.getValue(t).en

/**
 * Offline clue for a real spot. `seed` should differ per player/hunt (e.g. hunt seed), so two
 * players heading to the same spot usually read different riddles.
 */
fun templateClue(type: SpotType, name: String, seed: String): Clue {
    val options = RIDDLES[type] ?: RIDDLES.getValue(SpotType.OTHER)
    val pick = options[floor(createRng("$seed|$type|$name").next() * options.size).toInt()]
    val t = TYPE_NAME.getValue(type)
    val shape = nameShape(name)
    val words = nameWords(name).size
    val hi = if (shape.isNotEmpty()) "यह एक ${t.hi} है। नाम में $words शब्द हैं: $shape" else "यह एक ${t.hi} है।"
    val en = if (shape.isNotEmpty()) "It's a ${t.en}. Its name has $words word(s): $shape" else "It's a ${t.en}."
    return Clue(pick.hi, pick.en, hi, en)
}

private fun nameWords(name: String): List<String> = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * First letter of every word, e.g. "कान्हा जनरल स्टोर" → "क… ज… स…". Tells look-alike places
 * apart ("S-something" vs "S-something Kirana") without giving the whole name away.
 */
fun nameShape(name: String): String =
    nameWords(name).joinToString(" ") { w -> w.first().uppercaseChar() + "…" }

/** Clue for a location-free photo challenge (the challenge text is the riddle). */
fun challengeClue(hi: String, en: String): Clue = Clue(
    riddleHi = hi,
    riddleEn = en,
    hintHi = "गली या सड़क के किनारे ध्यान से देखो। किसी के घर या खेत के अंदर मत जाओ।",
    hintEn = "Look carefully along the lane or road. Never go inside a home or field.",
)

/** True when `text` gives the answer away (contains the spot name or most of its words). */
fun revealsName(text: String, name: String): Boolean {
    val words = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in GENERIC_WORDS }
    if (words.isEmpty()) return false
    val lower = text.lowercase()
    return words.any { lower.contains(it) }
}

/** Words that appear in many names and are fine in a riddle ("mandir" is the type, not the answer). */
private val GENERIC_WORDS = setOf(
    "mandir", "temple", "masjid", "mosque", "school", "vidyalaya", "prathmik", "primary", "inter", "college",
    "shri", "sri", "shree", "ji", "the", "and", "kirana", "store", "shop", "general", "dukaan", "public",
    "government", "govt", "sarkari", "junior", "high", "bus", "stop", "stand", "gurudwara", "church",
    "मंदिर", "मस्जिद", "विद्यालय", "श्री",
)
