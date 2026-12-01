package com.gullyhunt.play

import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Point
import com.gullyhunt.engine.createRng
import com.gullyhunt.spots.OsmConfig
import com.gullyhunt.spots.OsmElement

/**
 * Friend quiz from home (owner, 21 Nov 2026), three sources of questions, at least 5 in all:
 * - famous places of the friend's area (typed by the creator: "Rawatpur, Kanpur"), riddles
 *   about history and what the place is known for; the place is the answer, picked from map
 *   data, never by the AI;
 * - classic desi paheliyan;
 * - "about me": questions about the creator, who marks the right answer.
 * Never recent incidents (made up or painful), never religious places as answers.
 */
object FriendQuizRules {
    const val minQuestions = 5
    const val maxQuestions = 8
    /** Around the friend's area name (a town or a neighbourhood). */
    const val famousRadiusMeters = 8000
    const val maxFamous = 6
}

/** A well-known place (has a Wikipedia/Wikidata page, or is a fort, museum, monument…). */
data class FamousPlace(
    val id: String,
    val name: String,
    override val lat: Double,
    override val lng: Double,
    val kindHi: String,
    val kindEn: String,
    /** 3 = Wikipedia + Wikidata, 2 = one of them, 1 = only tagged as a sight. */
    val fame: Int,
    /**
     * Facts from the place's Wikipedia introduction ([WikiFacts]), the only facts the AI may use
     * for its riddle. Blank = the AI may describe only the kind of place, never its history.
     */
    val facts: String = "",
) : Point

object OsmFamous {
    private val SIGHT_TOURISM = setOf("attraction", "museum", "zoo", "viewpoint", "theme_park", "gallery")
    private val SIGHT_HISTORIC = setOf("fort", "castle", "monument", "memorial", "palace", "ruins", "archaeological_site", "city_gate", "tomb", "building")
    /**
     * Roads, boundaries, whole localities: not "a place" to guess. Stations too: metro stations
     * are named after monuments ("Taj Mahal", "Agra Fort") and would pose as the real thing.
     */
    private val SKIP_KEYS = setOf("highway", "boundary", "place", "route", "admin_level", "railway", "public_transport", "aeroway")

    fun query(c: LatLng, radius: Int = FriendQuizRules.famousRadiusMeters): String {
        val around = "(around:$radius,${c.lat},${c.lng})"
        // Sights only (a bare "wikidata" search also returns roads, boundaries and stations, and is slow).
        return "[out:json][timeout:${OsmConfig.timeoutSeconds}];(" +
            "nwr[\"name\"][\"tourism\"~\"^(attraction|museum|zoo|viewpoint|theme_park|gallery)$\"]$around;" +
            "nwr[\"name\"][\"historic\"~\"^(fort|castle|monument|memorial|palace|ruins|archaeological_site|city_gate|tomb)$\"]$around;" +
            ");out center tags 150;"
    }

    private fun religious(t: Map<String, String>) =
        t["amenity"] == "place_of_worship" || "religion" in t || t["building"] in setOf("temple", "mosque", "church", "gurudwara", "shrine", "religious") ||
            t["historic"] == "wayside_shrine"

    /** (hi, en) words for the kind of place, for riddles and labels. */
    private fun kind(t: Map<String, String>): Pair<String, String> = when {
        t["historic"] == "fort" || t["historic"] == "castle" -> "क़िला" to "fort"
        t["historic"] == "palace" -> "महल" to "palace"
        t["historic"] == "tomb" -> "मक़बरा" to "tomb"
        t["historic"] in setOf("monument", "memorial") -> "स्मारक" to "monument"
        t["historic"] in setOf("ruins", "archaeological_site") -> "पुरानी विरासत" to "heritage site"
        t["historic"] == "city_gate" -> "पुराना दरवाज़ा" to "old city gate"
        t["tourism"] == "museum" || t["tourism"] == "gallery" -> "संग्रहालय" to "museum"
        t["tourism"] == "zoo" -> "चिड़ियाघर" to "zoo"
        t["leisure"] == "park" || t["leisure"] == "garden" -> "पार्क / बाग़" to "park / garden"
        t["leisure"] == "stadium" -> "स्टेडियम" to "stadium"
        t["amenity"] in setOf("university", "college") -> "शिक्षा संस्थान" to "university / college"
        t["amenity"] == "marketplace" || t["shop"] == "mall" -> "बाज़ार" to "market"
        t["natural"] == "water" || t["water"] != null -> "झील / तालाब" to "lake"
        t["waterway"] == "river" -> "नदी" to "river"
        t["bridge"] != null || t["man_made"] == "bridge" -> "पुल" to "bridge"
        t["building"] == "train_station" || t["public_transport"] == "station" -> "स्टेशन" to "station"
        else -> "मशहूर जगह" to "famous place"
    }

    fun fromElements(els: List<OsmElement>): List<FamousPlace> = els.mapNotNull { el ->
        val t = el.tags
        val name = (t["name:hi"] ?: t["name"] ?: t["name:en"])?.trim().orEmpty()
        if (name.isBlank() || religious(t) || SKIP_KEYS.any { it in t } || name.any { it.isDigit() }) return@mapNotNull null
        val sight = t["tourism"] in SIGHT_TOURISM || t["historic"] in SIGHT_HISTORIC
        val fame = (if ("wikipedia" in t) 1 else 0) + (if ("wikidata" in t) 1 else 0) + (if (sight) 1 else 0)
        if (fame == 0) return@mapNotNull null
        val lat = el.lat ?: el.center?.lat ?: return@mapNotNull null
        val lng = el.lon ?: el.center?.lon ?: return@mapNotNull null
        val (hi, en) = kind(t)
        FamousPlace("osm:${el.type}/${el.id}", name, lat, lng, hi, en, fame.coerceAtMost(3))
    }.sortedByDescending { it.fame }.distinctBy { it.name.lowercase() }
}

/**
 * Famous places from Wikipedia's "articles near here" search (fast and reliable, unlike the
 * busy public Overpass servers). Fame = article length (a long article = a well-known place).
 * Stations, constituencies, localities, schools, hospitals, religious places and events
 * (battles, bombings…) are left out by their title and Wikipedia's short description.
 */
object WikiFamous {
    const val radiusMeters = 10000

    /** `colimit=max`: without it Wikipedia gives coordinates for only 10 of the pages. */
    fun url(c: LatLng): String =
        "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=geosearch" +
            "&ggscoord=${c.lat}%7C${c.lng}&ggsradius=$radiusMeters&ggslimit=80&prop=info%7Ccoordinates%7Cdescription&colimit=max"

    private val SKIP = listOf(
        "station", "metro", "constituency", "assembly", "lok sabha", "division", "district", "province", "tehsil",
        "locality", "neighbourhood", "neighborhood", "village", "place in", "suburb", "business district", "municipal",
        "metropolis", "city in", "town in", "battle", "siege", "capture", "bombing", "attack", "incident", "riot",
        "massacre", "disaster", "accident", "school", "college", "university", "institute", "hospital", "airport",
        "mosque", "masjid", "temple", "mandir", "church", "cathedral", "gurudwara", "gurdwara", "dargah", "shrine",
        "list of", "company", "hotel", "railway", "road", "highway", "newspaper", "media", "television", "power station",
        "cemetery", "graveyard", "headquarters", "loco shed", "undertaking", "ashram", "mission", "residential",
        "area in", "area of", "hub", "ward", "colony",
    )

    private fun kindOf(d: String): Pair<String, String> = when {
        "fort" in d -> "क़िला" to "fort"
        "mausoleum" in d || "tomb" in d -> "मक़बरा" to "tomb"
        "palace" in d -> "महल" to "palace"
        "garden" in d -> "बाग़" to "garden"
        "park" in d -> "पार्क" to "park"
        "museum" in d -> "संग्रहालय" to "museum"
        "stadium" in d -> "स्टेडियम" to "stadium"
        "lake" in d || "reservoir" in d -> "झील" to "lake"
        "river" in d -> "नदी" to "river"
        "zoo" in d || "zoological" in d -> "चिड़ियाघर" to "zoo"
        "dam" in d || "barrage" in d -> "बाँध" to "dam"
        "mall" in d -> "मॉल" to "market"
        "tower" in d || "minaret" in d -> "मीनार / बुर्ज" to "tower"
        "gate" in d -> "दरवाज़ा" to "gate"
        "bridge" in d -> "पुल" to "bridge"
        "market" in d || "bazaar" in d -> "बाज़ार" to "market"
        "monument" in d || "historic" in d || "memorial" in d -> "स्मारक" to "monument"
        else -> "मशहूर जगह" to "famous place"
    }

    /** "Aram Bagh, Agra" → "Aram Bagh"; "Chauburji (Agra)" → "Chauburji". */
    private fun clean(title: String): String = title.replace(Regex("\\s*\\(.*?\\)"), "").substringBefore(",").trim()

    fun fromJson(json: String, area: String = ""): List<FamousPlace> {
        val root = com.gullyhunt.spots.MiniJson.parse(json) as? Map<*, *> ?: return emptyList()
        val pages = ((root["query"] as? Map<*, *>)?.get("pages") as? Map<*, *>)?.values ?: return emptyList()
        val areaWord = area.substringBefore(",").trim().lowercase()
        val rows = pages.mapNotNull { p ->
            val m = p as? Map<*, *> ?: return@mapNotNull null
            val title = m["title"] as? String ?: return@mapNotNull null
            val desc = (m["description"] as? String).orEmpty().lowercase()
            val text = title.lowercase() + " " + desc
            // No description: usually a locality; we can't tell what it is, so it's no answer.
            if (desc.isBlank() || SKIP.any { it in text } || title.any { it.isDigit() }) return@mapNotNull null
            val name = clean(title)
            if (name.length < 3 || name.lowercase() == areaWord) return@mapNotNull null
            val c = (m["coordinates"] as? List<*>)?.firstOrNull() as? Map<*, *> ?: return@mapNotNull null
            val lat = c["lat"] as? Double ?: return@mapNotNull null
            val lng = c["lon"] as? Double ?: return@mapNotNull null
            val length = (m["length"] as? Double) ?: 0.0
            val (hi, en) = kindOf(desc)
            Triple(FamousPlace("wiki:${(m["pageid"] as? Double)?.toLong() ?: title}", name, lat, lng, hi, en, 1), length, title)
        }
        // Fame by article length: top third 3, middle 2, rest 1.
        val sorted = rows.sortedByDescending { it.second }
        return sorted.mapIndexed { i, r ->
            r.first.copy(fame = when { i < sorted.size / 3 -> 3; i < 2 * sorted.size / 3 -> 2; else -> 1 })
        }.distinctBy { it.name.lowercase() }
    }
}

private fun <T> List<T>.shuffledBy(seed: String): List<T> {
    val rng = createRng(seed)
    val out = toMutableList()
    for (i in out.indices.reversed()) {
        val j = (rng.next() * (i + 1)).toInt().coerceAtMost(i)
        val x = out[i]; out[i] = out[j]; out[j] = x
    }
    return out
}

/** The best-known places first (a different mix per seed among equally famous ones). */
fun pickFamous(places: List<FamousPlace>, seed: String, n: Int = FriendQuizRules.maxFamous): List<FamousPlace> =
    places.groupBy { it.fame }.toSortedMap(compareByDescending { it }).values
        .flatMap { it.sortedBy { p -> p.id }.shuffledBy("$seed|${it.size}") }
        .take(n)

/** "Which famous place is this?": the answer plus 3 other famous places of the same area. */
fun famousStage(place: FamousPlace, pool: List<FamousPlace>, riddleHi: String, riddleEn: String, seed: String): AasPassStage? {
    // No look-alikes: "Taj Mahal View Point" can't be a wrong choice for "Taj Mahal".
    val decoys = pool.filter { it.name != place.name && !famousLeaks(it.name, place.name) && !famousLeaks(place.name, it.name) }
        .sortedBy { it.id }.shuffledBy("$seed|decoys").take(AasPassRules.choices - 1)
    if (decoys.size < AasPassRules.choices - 1) return null
    val options = (decoys + place).shuffledBy("$seed|order").map { it.name }
    return AasPassStage(AasPassKind.NAME, options, place.name, riddleHi, riddleEn)
}

private val KIND_WORDS = setOf(
    "fort", "qila", "quila", "tomb", "maqbara", "mausoleum", "bagh", "baag", "garden", "park", "mahal", "palace",
    "museum", "sangrahalaya", "gate", "darwaza", "lake", "jheel", "tower", "minar", "burj", "stadium", "market",
    "bazaar", "bazar", "bridge", "pul", "memorial", "smarak", "monument", "ghat", "chowk", "the", "of", "and",
)

/**
 * Wikipedia introductions for the picked famous places, so riddles are written from real facts
 * instead of the model's memory (which can be wrong, more so with smaller free models).
 * Sentences about violence, crime, politics, religion or disputes are dropped.
 */
object WikiFacts {
    const val maxChars = 700
    const val maxPages = 20

    private val SENSITIVE = listOf(
        "kill", "death", "died", "murder", "massacre", "riot", "attack", "bomb", "terror", "crime", "accident",
        "disaster", "politic", "party", "election", "minister", "mla", "parliament", "court", "dispute",
        "controvers", "protest", "communal", "caste", "religio", "hindu", "muslim", "islam", "christian", "sikh",
        "war ", "battle", "siege", "demolish", "encroach",
    )

    fun pageId(place: FamousPlace): Long? = if (place.id.startsWith("wiki:")) place.id.removePrefix("wiki:").toLongOrNull() else null

    fun url(pageIds: List<Long>): String =
        "https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1" +
            "&exlimit=$maxPages&pageids=" + pageIds.take(maxPages).joinToString("%7C")

    /** page id → cleaned facts (only pages with something left after cleaning). */
    fun fromJson(json: String): Map<Long, String> {
        val root = com.gullyhunt.spots.MiniJson.parse(json) as? Map<*, *> ?: return emptyMap()
        val pages = ((root["query"] as? Map<*, *>)?.get("pages") as? Map<*, *>)?.values ?: return emptyMap()
        return pages.mapNotNull { p ->
            val m = p as? Map<*, *> ?: return@mapNotNull null
            val id = (m["pageid"] as? Double)?.toLong() ?: return@mapNotNull null
            val text = clean(m["extract"] as? String ?: return@mapNotNull null)
            if (text.isBlank()) null else id to text
        }.toMap()
    }

    /** No pronunciation brackets, no sensitive sentences, at most [maxChars] (whole sentences). */
    fun clean(extract: String): String {
        val plain = extract.replace(Regex("\\s*\\([^()]*\\)"), "").replace(Regex("\\s+"), " ").trim()
        val out = StringBuilder()
        for (sentence in plain.split(Regex("(?<=[.!?])\\s+"))) {
            val lower = " ${sentence.lowercase()} "
            if (SENSITIVE.any { it in lower }) continue
            if (out.length + sentence.length + 1 > maxChars) break
            if (out.isNotEmpty()) out.append(' ')
            out.append(sentence)
        }
        return out.toString()
    }

    fun withFacts(places: List<FamousPlace>, facts: Map<Long, String>): List<FamousPlace> =
        places.map { p -> pageId(p)?.let { facts[it] }?.let { p.copy(facts = it) } ?: p }
}

/**
 * A riddle may only use numbers (years, heights, counts) that are in the place's facts: a number
 * the facts don't have is most likely made up. Hindi digits count too.
 */
fun famousNumbersOk(text: String, facts: String): Boolean {
    fun ascii(s: String) = s.map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")
    val known = Regex("\\d+").findAll(ascii(facts).replace(",", "")).map { it.value }.toSet()
    return Regex("\\d{2,}").findAll(ascii(text).replace(",", "")).all { it.value in known }
}

/**
 * Does `text` give away the famous place's name? Kind words ("fort", "bagh", "mahal") don't
 * count: "a famous fort" is a fair clue for "Agra Fort", "Agra" is not.
 */
fun famousLeaks(text: String, name: String): Boolean {
    val words = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 && it !in KIND_WORDS }
    if (words.isEmpty()) return false
    val lower = text.lowercase()
    return words.any { lower.contains(it) }
}

/** One playful line per kind of place, for riddles written without the AI. */
private val KIND_LINES: Map<String, Pair<String, String>> = mapOf(
    "fort" to ("ऊँची दीवारें, बड़े-बड़े दरवाज़े; कभी यहाँ राजा का दरबार लगता था।" to "Tall walls and giant gates; once a king held court here."),
    "tomb" to ("किसी की याद में बना, पत्थर का शांत महल; गुंबद आसमान से बातें करे।" to "Built in someone's memory, a quiet palace of stone; its dome chats with the sky."),
    "palace" to ("राजा-रानी का घर था, अब सैलानी घूमते हैं।" to "Once home to kings and queens, now visitors wander its halls."),
    "garden" to ("फव्वारे, क्यारियाँ और लंबी सीधी पगडंडियाँ; पुराने ज़माने का हरा-भरा बाग़।" to "Fountains, flower beds and long straight paths: a garden from olden days."),
    "park" to ("सुबह की सैर, शाम की ठंडी हवा; शहर का हरा कोना।" to "Morning walks, cool evening breeze: the green corner of town."),
    "museum" to ("पुरानी चीज़ें काँच के पीछे, हर चीज़ की अपनी कहानी।" to "Old treasures behind glass, each with its own story."),
    "monument" to ("इतिहास की गवाही देता खड़ा पत्थर; लोग रुककर फ़ोटो लेते हैं।" to "Stone that stands witness to history; people stop for a photo."),
    "stadium" to ("यहाँ शोर तब होता है जब चौका या गोल लगता है!" to "This place roars when someone hits a four or scores a goal!"),
    "lake" to ("किनारे बैठो तो हवा ठंडी, पानी में आसमान दिखे।" to "Sit by its edge for a cool breeze; the sky shows up in the water."),
    "tower" to ("ऊँचा खड़ा, दूर से दिख जाए; पुराने ज़माने का पहरेदार।" to "Stands tall, seen from far away: a watchman from olden times."),
    "gate" to ("शहर में आने का पुराना रास्ता, बड़ा सा मेहराब।" to "An old way into the city, under a grand arch."),
    "market" to ("मोल-भाव, चाट और भीड़; यहाँ सब कुछ मिलता है।" to "Bargaining, chaat and crowds: you get everything here."),
    "river" to ("बहती रहती है, कभी रुकती नहीं; किनारे पर शाम सुहानी।" to "It keeps flowing, never stops; evenings on its bank are lovely."),
    "zoo" to ("यहाँ शेर दहाड़ता है और बंदर नक़ल उतारते हैं!" to "Here the lion roars and the monkeys copy you!"),
    "dam" to ("नदी को रोककर खड़ा, पानी का पहरेदार।" to "It stands across the river, the guardian of the water."),
)

/** Offline riddle for a famous place when the AI can't write one (never names it). */
fun famousFallbackRiddle(place: FamousPlace, area: String): Pair<String, String> {
    val shape = nameShape(place.name)
    val words = place.name.trim().split(Regex("\\s+")).size
    // "Agra Fort": saying "Agra" would give away a word of the answer.
    val named = famousLeaks(area, place.name)
    val hiArea = if (named) "इस शहर" else area
    val enArea = if (named) "this town" else area
    val line = KIND_LINES.entries.firstOrNull { it.key in place.kindEn }?.value
    val generic = place.kindEn == "famous place"
    val hiKind = if (generic) "मशहूर जगह" else "मशहूर ${place.kindHi}"
    val enKind = if (generic) "famous place" else "famous ${place.kindEn}"
    return ((line?.first?.plus(" ") ?: "") + "$hiArea की यह $hiKind कौन सी है? (नाम में $words शब्द: $shape)") to
        ((line?.second?.plus(" ") ?: "") + "Which $enKind of $enArea is this? (Name: $words word(s), $shape)")
}

// ---- Desi paheliyan ---------------------------------------------------------------------------

/** Theme packs (owner, 21 Nov 2026). MASTI = light fun about yourself, never roasting others. */
enum class PaheliPack { DESI, STUDENT, OFFICE, GAMING, MASTI }

/** Options are stored "हिंदी|English"; the app shows the player's language. */
data class Paheli(val hi: String, val en: String, val answer: String, val decoys: List<String>, val pack: PaheliPack = PaheliPack.DESI) {
    /** Stable id, so a player's "already seen" list survives app updates. */
    val id: String get() = paheliIdOf(hi)
}

/** The id of the riddle with this Hindi text (a stop keeps the text, not the id). */
fun paheliIdOf(riddleHi: String): String = "p" + riddleHi.hashCode().toUInt().toString(36)

/** Classic, well-known riddles; answers checked by hand. Funny, safe, need a little thinking. */
val PAHELIYAN: List<Paheli> = listOf(
    Paheli("शहर हैं पर घर नहीं, नदियाँ हैं पर पानी नहीं, जंगल हैं पर पेड़ नहीं। मैं कौन?",
        "Cities but no houses, rivers but no water, forests but no trees. What am I?",
        "नक़्शा|Map", listOf("रेडियो|Radio", "टीवी|TV", "सपना|Dream")),
    Paheli("काला घोड़ा, सफ़ेद सवारी; एक उतरी तो दूसरी की बारी।",
        "A black horse with a white rider; one gets off, the next one's turn.",
        "तवा और रोटी|Tawa and roti", listOf("सड़क और गाड़ी|Road and car", "बादल और बारिश|Cloud and rain", "स्लेट और चॉक|Slate and chalk")),
    Paheli("एक थाल मोतियों से भरा, सबके सिर पर औंधा धरा; चारों ओर वो थाल फिरे, मोती उससे एक न गिरे।",
        "A plate full of pearls, upside down over everyone's head; it turns all around, yet not one pearl falls.",
        "आसमान और तारे|Sky and stars", listOf("छाता|Umbrella", "पेड़ और फूल|Tree and flowers", "छत और बल्ब|Roof and bulbs")),
    Paheli("एक कहानी मैं कहूँ, सुन ले मेरे पूत; बिना परों के उड़ गई, बाँध गले में सूत।",
        "Listen to my story, child: it flew away without wings, with a thread tied to its neck.",
        "पतंग|Kite", listOf("चिड़िया|Bird", "गुब्बारा|Balloon", "हवाई जहाज़|Aeroplane")),
    Paheli("दाँत हैं पर काटती नहीं, रोज़ बालों से मिलती है।",
        "It has teeth but never bites, and meets your hair every day.",
        "कंघी|Comb", listOf("आरी|Saw", "ज़िपर|Zipper", "कैंची|Scissors")),
    Paheli("पैर नहीं फिर भी चलती है, हाथ हैं पर कुछ पकड़ती नहीं, सबको समय बताती है।",
        "No legs but it runs, it has hands but holds nothing, and tells everyone the time.",
        "घड़ी|Clock", listOf("कैलेंडर|Calendar", "मोबाइल|Mobile", "सूरज|Sun")),
    Paheli("जितना सुखाओ, उतना ही गीला होता जाए।",
        "The more it dries, the wetter it gets.",
        "तौलिया|Towel", listOf("कपड़ा धोने का साबुन|Soap", "पानी की बोतल|Water bottle", "छाता|Umbrella")),
    Paheli("जितना खोदो, उतना बड़ा होता जाए।",
        "The more you dig out of it, the bigger it gets.",
        "गड्ढा|Hole", listOf("पहाड़|Mountain", "पेड़|Tree", "रेत का ढेर|Sand pile")),
    Paheli("मुझे इस्तेमाल करने से पहले तोड़ना पड़ता है।",
        "You have to break me before you can use me.",
        "अंडा|Egg", listOf("ताला|Lock", "पेंसिल|Pencil", "केला|Banana")),
    Paheli("गर्दन है पर सिर नहीं, बाँहें हैं पर हाथ नहीं।",
        "It has a neck but no head, arms but no hands.",
        "कमीज़|Shirt", listOf("बोतल|Bottle", "कुर्सी|Chair", "पुतला|Scarecrow")),
    Paheli("हमेशा आगे बढ़ती है, कभी पीछे नहीं लौटती।",
        "It always goes forward and never comes back.",
        "उम्र / समय|Age / time", listOf("चाँद|Moon", "रेलगाड़ी|Train", "पतंग|Kite")),
    Paheli("एक आँख है पर देख नहीं सकती, धागे से दोस्ती है।",
        "It has one eye but can't see, and is best friends with thread.",
        "सुई|Needle", listOf("बटन|Button", "मछली|Fish", "कैमरा|Camera")),
    Paheli("काली है पर कौआ नहीं, लंबी है पर साँप नहीं; बल खाती है पर डोर नहीं, बाँधते हैं पर रस्सी नहीं।",
        "Black but not a crow, long but not a snake, it twists but isn't a string, it's tied but isn't a rope.",
        "चोटी|Braid (choti)", listOf("सड़क|Road", "बेल|Creeper", "बेल्ट|Belt")),
    Paheli("हरी थी, मन भरी थी, लाख मोती जड़ी थी; राजा जी के बाग़ में दुशाला ओढ़े खड़ी थी।",
        "She was green, full of pearls; standing in the king's garden wrapped in a shawl.",
        "भुट्टा|Corn cob (bhutta)", listOf("मटर|Peas", "अनार|Pomegranate", "केला|Banana")),
    Paheli("ऐसा क्या है जो आपका है, पर दूसरे उसे आपसे ज़्यादा इस्तेमाल करते हैं?",
        "What belongs to you, but other people use it more than you do?",
        "आपका नाम|Your name", listOf("आपका फ़ोन|Your phone", "आपकी साइकिल|Your bicycle", "आपकी कुर्सी|Your chair")),
    Paheli("जितना बड़ा होता है, उतना कम दिखाई देता है।",
        "The bigger it gets, the less you can see.",
        "अँधेरा|Darkness", listOf("पहाड़|Mountain", "पेड़|Tree", "दीया|Lamp")),
)

private fun pk(pack: PaheliPack, hi: String, en: String, answer: String, vararg decoys: String) = Paheli(hi, en, answer, decoys.toList(), pack)

/** Theme packs; every answer checked by hand, wrong choices clearly wrong. */
val THEMED_PAHELIYAN: List<Paheli> = listOf(
    // Student
    pk(PaheliPack.STUDENT, "मेरे पन्ने हैं पर मैं किताब नहीं; रोज़ मुझे भरते हो, टीचर देखें तो डर लगता है।", "I have pages but I'm not a book; you fill me daily and fear the teacher checking me.", "होमवर्क की कॉपी|Homework notebook", "डायरी|Diary", "अख़बार|Newspaper", "कैलेंडर|Calendar"),
    pk(PaheliPack.STUDENT, "छोटा सा हूँ, तुम्हारी ग़लती मिटाता हूँ, और ख़ुद घिस-घिसकर ख़त्म हो जाता हूँ।", "Small, I wipe out your mistakes, and wear myself out doing it.", "रबड़|Eraser", "शार्पनर|Sharpener", "स्केल|Ruler", "पेन|Pen"),
    pk(PaheliPack.STUDENT, "हर साल आता हूँ, सब मुझसे डरते हैं; मेरे जाते ही छुट्टियाँ आती हैं।", "I come every year and everyone fears me; when I leave, the holidays begin.", "परीक्षा|Exams", "स्पोर्ट्स डे|Sports day", "स्कूल पिकनिक|School picnic", "गर्मी की छुट्टी|Summer holidays"),
    pk(PaheliPack.STUDENT, "घंटी बजते ही सब भागते हैं मेरी ओर; मैं सबका पसंदीदा पीरियड हूँ।", "When the bell rings everyone runs to me; I'm everyone's favourite period.", "लंच ब्रेक|Lunch break", "प्रार्थना|Assembly prayer", "गणित की क्लास|Maths class", "होमवर्क चेक|Homework check"),
    pk(PaheliPack.STUDENT, "छीलो तो छोटा होता हूँ, फिर भी लिखता रहता हूँ।", "Sharpen me and I get shorter, yet I keep on writing.", "पेंसिल|Pencil", "पेन|Pen", "मार्कर|Marker", "स्केल|Ruler"),
    pk(PaheliPack.STUDENT, "बोर्ड पर लिखती हूँ और हाथ सफ़ेद कर देती हूँ।", "I write on the blackboard and leave your hands white.", "चॉक|Chalk", "पेन|Pen", "पेंसिल|Pencil", "स्केल|Ruler"),
    pk(PaheliPack.STUDENT, "खिंचती नहीं, पर सेंटीमीटर में सब नापती हूँ।", "I don't stretch, but I measure everything in centimetres.", "स्केल|Ruler", "रबड़|Eraser", "शार्पनर|Sharpener", "पेंसिल बॉक्स|Pencil box"),
    pk(PaheliPack.STUDENT, "पीली हूँ, रोज़ सुबह घर के आगे आती हूँ और बच्चों को ले जाती हूँ।", "I'm yellow, I come to your door every morning and take the children away.", "स्कूल बस|School bus", "ऑटो|Auto", "एम्बुलेंस|Ambulance", "ट्रक|Truck"),
    // Office
    pk(PaheliPack.OFFICE, "हर मीटिंग का पहला सवाल मैं ही करवाती हूँ: \"क्या आप मुझे सुन पा रहे हैं?\"", "I make every meeting start with: \"Can you hear me?\"", "वीडियो कॉल|Video call", "ईमेल|Email", "नोटिस बोर्ड|Notice board", "लिफ़्ट|Lift"),
    pk(PaheliPack.OFFICE, "जितना \"Reply All\" करोगे, उतना लंबा होता जाऊँ।", "The more you hit \"Reply All\", the longer I get.", "ईमेल थ्रेड|Email thread", "सैलरी|Salary", "कॉफ़ी कप|Coffee cup", "लंच बॉक्स|Lunch box"),
    pk(PaheliPack.OFFICE, "महीने के आख़िर में सब मेरा इंतज़ार करते हैं; आते ही ग़ायब हो जाती हूँ।", "Everyone waits for me at the month's end; I vanish as soon as I arrive.", "सैलरी|Salary", "वीकेंड|Weekend", "मंडे|Monday", "मीटिंग|Meeting"),
    pk(PaheliPack.OFFICE, "छुट्टी के ठीक बाद आता हूँ और हफ़्ते का सबसे लंबा दिन लगता हूँ।", "I come right after the holiday and feel like the longest day of the week.", "सोमवार|Monday", "शुक्रवार|Friday", "रविवार|Sunday", "शनिवार|Saturday"),
    pk(PaheliPack.OFFICE, "गरम-गरम काग़ज़ देता हूँ, पर कभी भी \"paper jam\"!", "I hand out warm pages, but any moment: \"paper jam\"!", "प्रिंटर|Printer", "टोस्टर|Toaster", "पंखा|Fan", "केतली|Kettle"),
    pk(PaheliPack.OFFICE, "ठंडा पानी देता हूँ, और मेरे पास खड़े होकर सब गपशप करते हैं।", "I give cold water, and everyone gossips standing next to me.", "वॉटर कूलर|Water cooler", "प्रिंटर|Printer", "लिफ़्ट|Lift", "लॉकर|Locker"),
    pk(PaheliPack.OFFICE, "\"बस एक मिनट\" बोलकर एक घंटा ले लेती हूँ।", "I say \"just one minute\" and take an hour.", "मीटिंग|Meeting", "लिफ़्ट|Lift", "कॉफ़ी मशीन|Coffee machine", "प्रिंटर|Printer"),
    pk(PaheliPack.OFFICE, "सब मुझे भूल जाते हैं, फिर \"Forgot\" दबाते हैं।", "Everyone forgets me, then presses \"Forgot\".", "पासवर्ड|Password", "आईडी कार्ड|ID card", "चार्जर|Charger", "लंच बॉक्स|Lunch box"),
    // Gaming
    pk(PaheliPack.GAMING, "हार जाओ तो शुरू से नहीं, वहीं से खेल फिर शुरू करवाता हूँ जहाँ तुम पहुँचे थे।", "Lose, and I restart you not from the start but from where you reached.", "चेकपॉइंट|Checkpoint", "पॉज़ बटन|Pause button", "लेवल|Level", "स्कोर|Score"),
    pk(PaheliPack.GAMING, "लड़ाई से पहले हरी-भरी, चोट लगे तो लाल होती जाती हूँ।", "Green before the fight, I turn red as you get hurt.", "हेल्थ बार|Health bar", "नक़्शा|Map", "सिक्का|Coin", "टाइमर|Timer"),
    pk(PaheliPack.GAMING, "मैं ख़त्म तो खेल ख़त्म; फिर तुम चार्जर ढूँढते हो।", "When I run out the game ends; then you hunt for the charger.", "बैटरी|Battery", "जॉयस्टिक|Joystick", "हेडफ़ोन|Headphones", "स्कोर|Score"),
    pk(PaheliPack.GAMING, "हर लेवल के आख़िर में सबसे बड़ा और ख़तरनाक, सब मुझसे लड़ते हैं।", "Biggest and scariest at the end of every level; everyone fights me.", "बॉस|Boss", "सिक्का|Coin", "नक़्शा|Map", "दुकान|Shop"),
    pk(PaheliPack.GAMING, "एक बार दबाओ तो दुनिया रुक जाए, फिर दबाओ तो चल पड़े।", "Press me once and the world stops; press again and it moves.", "पॉज़ बटन|Pause button", "वॉल्यूम|Volume", "कैमरा|Camera", "टॉर्च|Torch"),
    pk(PaheliPack.GAMING, "तुम हार भी जाओ तो फिर ज़िंदा कर देती हूँ, पर उतनी ही बार जितनी बची हों।", "Even if you lose I bring you back, but only as many times as I have left.", "एक्स्ट्रा लाइफ़|Extra lives", "नक़्शा|Map", "ट्रॉफ़ी|Trophy", "गोली|Bullet"),
    pk(PaheliPack.GAMING, "पिंग बढ़े तो मैं धीमा, और सब मुझे ही कोसते हैं।", "When the ping goes up I'm slow, and everyone blames me.", "इंटरनेट|Internet", "चार्जर|Charger", "टॉर्च|Torch", "स्पीकर|Speaker"),
    pk(PaheliPack.GAMING, "ज़मीन पर पड़ी चीज़ें उठवाता हूँ; कभी हथियार, कभी दवा।", "I make you pick things up off the ground: sometimes gear, sometimes medicine.", "लूट (Loot)|Loot", "नक़्शा|Map", "स्कोर|Score", "टाइमर|Timer"),
    // Masti: light fun about yourself
    pk(PaheliPack.MASTI, "सुबह पाँच बार बजता हूँ, तुम पाँच बार मुझे चुप करा देते हो।", "I ring five times every morning, and five times you hush me.", "अलार्म|Alarm", "दरवाज़े की घंटी|Doorbell", "कुकर की सीटी|Cooker whistle", "फ़ोन कॉल|Phone call"),
    pk(PaheliPack.MASTI, "बार-बार खोलते हो, कुछ नया नहीं मिलता, फिर भी दस मिनट बाद फिर खोलते हो।", "You open me again and again, nothing new inside, yet ten minutes later you open me again.", "फ़्रिज|Fridge", "अलमारी|Wardrobe", "खिड़की|Window", "दरवाज़ा|Door"),
    pk(PaheliPack.MASTI, "मेहमान आएँ तो सबसे पहले मुझे छिपाया जाता है; कुर्सी पर मेरा ढेर लगा है।", "When guests come I'm the first thing hidden; I'm the heap on the chair.", "कपड़ों का ढेर|Pile of clothes", "जूते|Shoes", "किताबें|Books", "बर्तन|Dishes"),
    pk(PaheliPack.MASTI, "जितना मैं मोबाइल में बढ़ता हूँ, उतनी नींद कम होती जाती है।", "The more I grow on your phone, the less you sleep.", "स्क्रीन टाइम|Screen time", "बैटरी|Battery", "ब्राइटनेस|Brightness", "रिंगटोन|Ringtone"),
    pk(PaheliPack.MASTI, "बिना बुलाए आती है, खाना खाते ही पकड़ लेती है, ख़ासकर दोपहर में।", "It comes uninvited and grabs you right after lunch, especially in the afternoon.", "झपकी|Nap", "गुस्सा|Anger", "प्यास|Thirst", "ख़ुशी|Joy"),
    pk(PaheliPack.MASTI, "मैं वो प्लान हूँ जो हमेशा \"कल से\" शुरू होता है।", "I'm the plan that always starts \"from tomorrow\".", "डाइट|Diet", "परीक्षा|Exam", "छुट्टी|Holiday", "जन्मदिन|Birthday"),
    pk(PaheliPack.MASTI, "तुम मुझे म्यूट करके भी कभी छोड़ते नहीं।", "You keep me on mute, but never leave me.", "फ़ैमिली व्हाट्सऐप ग्रुप|Family WhatsApp group", "अलार्म|Alarm", "टीवी|TV", "रेडियो|Radio"),
    pk(PaheliPack.MASTI, "मैं दिख जाता हूँ पर जवाब नहीं आता।", "I show up, but the reply never comes.", "ब्लू टिक|Blue tick", "मिस्ड कॉल|Missed call", "रिंगटोन|Ringtone", "बैटरी आइकन|Battery icon"),
)

/** Every riddle the app knows (the desi ones are PaheliPack.DESI). */
val ALL_PAHELIYAN: List<Paheli> get() = PAHELIYAN + THEMED_PAHELIYAN

/**
 * Fresh riddles (owner, 21 Nov 2026): never one the player has seen (`seenIds`) while unseen
 * ones are left; when a pack is used up, the least recently seen come back first.
 */
fun pickFresh(n: Int, seed: String, seenIds: List<String>, packs: Set<PaheliPack> = PaheliPack.entries.toSet(), extra: List<Paheli> = emptyList()): List<Paheli> {
    val pool = (extra + ALL_PAHELIYAN).filter { it.pack in packs }.distinctBy { it.id }
    val seen = seenIds.toSet()
    val unseen = pool.filter { it.id !in seen }.shuffledBy("$seed|unseen")
    val oldestFirst = seenIds.mapNotNull { id -> pool.firstOrNull { it.id == id } }
    return (unseen + oldestFirst).distinctBy { it.id }.take(n)
}

fun paheliStage(p: Paheli, seed: String): AasPassStage =
    AasPassStage(AasPassKind.PAHELI, (p.decoys + p.answer).shuffledBy("$seed|order"), p.answer, p.hi, p.en)

/** `n` paheliyan, a different set per seed, never repeating one in `used` (riddle text). */
fun pickPaheliyan(n: Int, seed: String, used: Set<String> = emptySet()): List<Paheli> =
    PAHELIYAN.filter { it.hi !in used }.shuffledBy(seed).take(n)

// ---- About me (Cousins-Ka-Champion style) -------------------------------------------------------

/** A question about the creator; the creator marks the right option (and may edit them). */
data class AboutMe(val hi: String, val en: String, val options: List<String>)

val ABOUT_ME: List<AboutMe> = listOf(
    AboutMe("मेरी पसंदीदा मिठाई कौन सी है?", "Which is my favourite sweet?", listOf("गुलाब जामुन|Gulab jamun", "रसगुल्ला|Rasgulla", "जलेबी|Jalebi", "काजू कतली|Kaju katli")),
    AboutMe("छुट्टी के दिन मैं कितने बजे उठता/उठती हूँ?", "What time do I wake up on a holiday?", listOf("7 बजे|7 AM", "9 बजे|9 AM", "11 बजे|11 AM", "दोपहर 1 बजे|1 PM")),
    AboutMe("मुझे सबसे ज़्यादा डर किससे लगता है?", "What am I most scared of?", listOf("छिपकली|Lizard", "अँधेरा|The dark", "इंजेक्शन|Injections", "रिज़ल्ट|Exam results")),
    AboutMe("मेरा पसंदीदा त्योहार कौन सा है?", "Which is my favourite festival?", listOf("दिवाली|Diwali", "होली|Holi", "रक्षाबंधन|Raksha Bandhan", "ईद|Eid")),
    AboutMe("मेरा कम्फ़र्ट फ़ूड क्या है?", "What is my comfort food?", listOf("मैगी|Maggi", "दाल-चावल|Dal chawal", "पराठा|Paratha", "पिज़्ज़ा|Pizza")),
    AboutMe("बचपन में मैं क्या बनना चाहता/चाहती था/थी?", "What did I want to be as a child?", listOf("डॉक्टर|Doctor", "पायलट|Pilot", "क्रिकेटर|Cricketer", "टीचर|Teacher")),
    AboutMe("मेरी सबसे बुरी आदत?", "My worst habit?", listOf("देर से आना|Being late", "फ़ोन में घुसे रहना|Always on the phone", "ज़्यादा सोना|Sleeping too much", "गुस्सा|Getting angry")),
    AboutMe("मेरी ड्रीम ट्रिप कहाँ की है?", "Where is my dream trip?", listOf("गोवा|Goa", "मनाली|Manali", "दुबई|Dubai", "यूरोप|Europe")),
    AboutMe("मुझे कौन सी चीज़ बिल्कुल पसंद नहीं?", "What do I dislike the most?", listOf("करेला|Bitter gourd", "भीड़|Crowds", "इंतज़ार|Waiting", "ठंडा खाना|Cold food")),
    AboutMe("मेरी चाय कैसी होनी चाहिए?", "How do I like my tea?", listOf("कड़क, ज़्यादा पत्ती|Strong", "कम चीनी|Less sugar", "चाय नहीं, कॉफ़ी|Coffee, not tea", "दोनों नहीं|Neither")),
)

fun aboutMeStage(options: List<String>, answerIndex: Int, hi: String, en: String): AasPassStage? {
    val clean = options.map { it.trim() }.filter { it.isNotEmpty() }
    if (clean.size < 2 || clean.toSet().size != clean.size || answerIndex !in options.indices || options[answerIndex].isBlank()) return null
    return AasPassStage(AasPassKind.PAHELI, clean, options[answerIndex].trim(), hi, en)
}
