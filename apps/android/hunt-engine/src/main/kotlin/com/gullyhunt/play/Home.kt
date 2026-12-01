package com.gullyhunt.play

import com.gullyhunt.engine.createRng
import kotlin.math.floor

/**
 * Ghar Mode: find everyday things inside your own home, no GPS, no walking outside.
 * Owner decisions (20 Nov 2026): allowed at any hour (the 19:00–06:00 rule is for outdoor
 * play), and a home photo may go to the feed only with the player's explicit consent each
 * time. Worth less than outdoor play, with a daily cap, so the leaderboard stays about
 * exploring the village.
 */
object HomeRules {
    const val stopsPerRound = 4
    /** Equal to PlayRules.minStopPoints (the floor every stop keeps). */
    const val stopPoints = 25L
    const val completionBonus = 30L
    /** Rounds per day that earn points (more can be played for fun, at 0 points). */
    const val maxScoredRoundsPerDay = 2

    /** Family hunt (someone hides things for others, one phone passed around). */
    const val familyMinStops = 2
    const val familyMaxStops = 5
    const val familyHintMaxChars = 120
    /** Reference photos of hiding spots are deleted after this, played or not. */
    const val familyKeepDays = 7
}

data class HomeChallenge(val id: String, val hi: String, val en: String, val verifyLabel: String)

private fun h(id: String, hi: String, en: String, label: String) = HomeChallenge("home_$id", hi, en, label)

/**
 * Safe household finds. Never: stoves, gas, knives, medicines, electrical sockets, climbing,
 * water tanks, roofs, other people (no faces), documents or anything with an address.
 */
val HOME_CHALLENGES: List<HomeChallenge> = listOf(
    h("steel_glass", "स्टील का गिलास ढूँढो", "Find a steel glass", "steel_glass"),
    h("calendar", "दीवार पर लगा कैलेंडर ढूँढो", "Find a wall calendar", "wall_calendar"),
    h("blue_thing", "कोई नीली चीज़ ढूँढो", "Find something blue", "blue_object"),
    h("green_thing", "कोई हरी चीज़ ढूँढो", "Find something green", "green_object"),
    h("round_thing", "कोई गोल चीज़ ढूँढो", "Find something round", "round_object"),
    h("old_coin", "कोई सिक्का ढूँढो", "Find a coin", "coin"),
    h("clock", "घड़ी ढूँढो (दीवार या हाथ की)", "Find a clock or watch", "clock"),
    h("broom", "झाड़ू ढूँढो", "Find a broom", "broom"),
    h("bucket", "बाल्टी ढूँढो", "Find a bucket", "bucket"),
    h("plant", "कोई पौधा या गमला ढूँढो", "Find a plant or flower pot", "potted_plant"),
    h("book", "कोई किताब ढूँढो", "Find a book", "book"),
    h("pillow", "तकिया ढूँढो", "Find a pillow", "pillow"),
    h("slippers", "चप्पल की जोड़ी ढूँढो", "Find a pair of slippers", "slippers"),
    h("umbrella", "छाता ढूँढो", "Find an umbrella", "umbrella"),
    h("comb", "कंघी ढूँढो", "Find a comb", "comb"),
    h("spoon", "चम्मच ढूँढो", "Find a spoon", "spoon"),
    h("three_colours", "तीन रंगों वाली कोई चीज़ ढूँढो", "Find something with three colours", "multicolour_object"),
    h("letter_a", "जिस पर \"A\" या \"अ\" लिखा हो, ऐसी चीज़", "Find something with the letter A (or अ) on it", "letter_a"),
    h("toy", "कोई खिलौना ढूँढो", "Find a toy", "toy"),
    h("mirror_frame", "कोई फ़्रेम या शीशे का किनारा (चेहरा नहीं)", "Find a picture frame (no faces)", "picture_frame"),
)

/**
 * `n` distinct home challenges in a seeded order, preferring ones not in `doneIds`.
 */
fun pickHomeChallenges(n: Int, seed: String, doneIds: Set<String> = emptySet()): List<HomeChallenge> {
    val rng = createRng("home|$seed")
    fun shuffled(list: List<HomeChallenge>): List<HomeChallenge> {
        val a = list.toMutableList()
        for (i in a.indices.reversed()) {
            val j = floor(rng.next() * (i + 1)).toInt()
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
        return a
    }
    val fresh = shuffled(HOME_CHALLENGES.filter { it.id !in doneIds })
    val done = shuffled(HOME_CHALLENGES.filter { it.id in doneIds })
    return (fresh + done).take(n.coerceIn(0, HOME_CHALLENGES.size))
}

/** Whether a new Ghar Mode round today still earns points. */
fun homeRoundScores(roundsStartedToday: Int): Boolean = roundsStartedToday < HomeRules.maxScoredRoundsPerDay

/** A family-hunt hint is cleaned like a caption (no phone numbers, links) and kept short. */
fun cleanFamilyHint(raw: String): String = Privacy.cleanCaption(raw).take(HomeRules.familyHintMaxChars)

/**
 * Riddles for Ghar Mode finds (owner, 21 Nov 2026): the stop reads as a paheli, the plain
 * "find a comb" stays as the hint. Two per item where possible, so rounds don't repeat.
 */
val HOME_RIDDLES: Map<String, List<Pair<String, String>>> = mapOf(
    "home_comb" to listOf(
        "दाँत हैं पर काटती नहीं, रोज़ बालों से मिलती है। ढूँढो!" to "It has teeth but never bites, and meets your hair every day. Find it!",
        "बालों की उलझन सुलझाऊँ, जेब में भी आ जाऊँ। ढूँढो!" to "I untangle your hair and even fit in a pocket. Find me!"),
    "home_clock" to listOf(
        "पैर नहीं फिर भी चलती है, हाथ हैं पर कुछ पकड़ती नहीं। ढूँढो!" to "No legs but it runs, hands but holds nothing. Find it!",
        "टिक-टिक करती, सबको समय बताती। ढूँढो!" to "Tick-tock, I tell everyone the time. Find me!"),
    "home_umbrella" to listOf(
        "बारिश में खुलता हूँ, बाक़ी दिन कोने में बंद पड़ा रहता हूँ। ढूँढो!" to "I open in the rain and sit folded in a corner the rest of the time. Find me!",
        "सिर के ऊपर छत बनूँ, जहाँ भी तुम चलो। ढूँढो!" to "I become a roof over your head wherever you walk. Find me!"),
    "home_broom" to listOf(
        "घर साफ़ करती हूँ, ख़ुद गंदी हो जाती हूँ; कोने में खड़ी रहती हूँ। ढूँढो!" to "I clean the house, get dirty myself, and stand in a corner. Find me!",
        "सींकों से बनी, धूल की दुश्मन। ढूँढो!" to "Made of thin sticks, the enemy of dust. Find me!"),
    "home_bucket" to listOf(
        "एक हत्था, पेट में पानी, नहाने में साथी। ढूँढो!" to "One handle, water in my belly, your bath-time friend. Find me!"),
    "home_book" to listOf(
        "पत्ते हैं पर पेड़ नहीं, खोलो तो कहानी बोलूँ। ढूँढो!" to "I have leaves but I'm no tree; open me and I tell a story. Find me!",
        "मेरी रीढ़ है पर हड्डी नहीं, पन्नों में ज्ञान भरा है। ढूँढो!" to "I have a spine but no bones, and pages full of knowledge. Find me!"),
    "home_pillow" to listOf(
        "रात भर तुम्हारा सिर सँभालूँ, सुबह किनारे कर दिया जाऊँ। ढूँढो!" to "I hold your head all night and get pushed aside in the morning. Find me!"),
    "home_slippers" to listOf(
        "हम दो जुड़वाँ भाई, हमेशा साथ, घर में तुम्हारे पैरों के नीचे। ढूँढो!" to "We're twin brothers, always together, under your feet at home. Find us!"),
    "home_spoon" to listOf(
        "रोज़ खाने के साथ मुँह तक जाता हूँ, पर ख़ुद कुछ नहीं खाता। ढूँढो!" to "I go to your mouth with every meal but never eat a bite. Find me!"),
    "home_old_coin" to listOf(
        "गोल हूँ, एक तरफ़ शेर, दूसरी तरफ़ गिनती; गुल्लक में रहता हूँ। ढूँढो!" to "I'm round, lions on one side, a number on the other; I live in the piggy bank. Find me!"),
    "home_calendar" to listOf(
        "मेरे बारह पन्ने, हर पन्ने में दिन ही दिन; दीवार पर लटकता हूँ। ढूँढो!" to "Twelve pages, each full of days; I hang on the wall. Find me!"),
    "home_steel_glass" to listOf(
        "पानी पीते हो मुझसे, गिरूँ तो टन-टन बजूँ। ढूँढो!" to "You drink water from me; drop me and I go clang-clang. Find me!"),
    "home_plant" to listOf(
        "रोज़ पानी माँगूँ, धूप में ख़ुश रहूँ, मिट्टी के घर में रहूँ। ढूँढो!" to "I ask for water daily, love the sun and live in a house of soil. Find me!"),
)

/** A fresh riddle for this find, or null (then the plain "find …" text is used). */
fun homeRiddleFor(challengeId: String, seed: String, seen: Set<String>): Pair<String, String>? {
    val list = HOME_RIDDLES[challengeId] ?: return null
    val fresh = list.filter { it.first !in seen }.ifEmpty { list }
    return fresh[floor(createRng("homeriddle|$seed|$challengeId").next() * fresh.size).toInt().coerceIn(0, fresh.size - 1)]
}
