package com.gullyhunt.app.ui.viewmodel

import com.gullyhunt.play.ABOUT_ME
import com.gullyhunt.play.FriendQuizRules
import com.gullyhunt.play.aboutMeStage
import com.gullyhunt.play.famousFallbackRiddle
import com.gullyhunt.play.famousStage
import com.gullyhunt.play.paheliStage
import com.gullyhunt.play.pickFamous
import com.gullyhunt.play.pickPaheliyan
import com.gullyhunt.play.gaonQuizStage
import com.gullyhunt.app.data.model.withAasPass
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gullyhunt.app.R
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.UiText
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.HuntMode
import com.gullyhunt.app.data.model.HuntSpot
import com.gullyhunt.app.data.model.SpotCategory
import com.gullyhunt.app.data.repository.AiHuntRepository
import com.gullyhunt.app.data.repository.GullyHuntRepository
import com.gullyhunt.app.data.repository.SpotRepository
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.haversine
import com.gullyhunt.play.FriendRiddleProblem
import com.gullyhunt.play.FriendRules
import com.gullyhunt.play.PlannedStop
import com.gullyhunt.play.PlayRules
import com.gullyhunt.play.StopKind
import com.gullyhunt.play.friendCandidates
import com.gullyhunt.play.friendRiddleProblem
import com.gullyhunt.play.templateClue
import com.gullyhunt.play.revealsName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom

sealed interface FriendDraft {
    data object Idle : FriendDraft
    data object Loading : FriendDraft
    data class Pick(val candidates: List<Spot>, val selected: List<String>, val distances: Map<String, Int>) : FriendDraft
    data class Write(
        val stops: List<Spot>,
        val riddles: Map<String, String>,
        val aiIds: Set<String>,
        val title: String,
        val aiWriting: Boolean = false,
        val problem: UiText? = null,
        /** The friend plays from home: Gaon Quiz questions instead of riddles to walk to. */
        val quiz: Boolean = false,
        /** The safe places around, for the quiz's other choices. */
        val pool: List<Spot> = emptyList(),
    ) : FriendDraft
    /** Quiz played from home: famous places of the friend's area, paheliyan, "about me". */
    data class Quiz(
        val items: List<QuizItem>,
        val title: String,
        val area: String = "",
        val note: UiText? = null,
        val problem: UiText? = null,
    ) : FriendDraft
    data class Created(val code: String, val title: String) : FriendDraft
    data class Error(val message: UiText) : FriendDraft
}

enum class QuizSource { FAMOUS, PAHELI, ABOUT_ME }

/** One question of a friend quiz; `place` only for famous places. */
data class QuizItem(val source: QuizSource, val stage: com.gullyhunt.play.AasPassStage, val place: com.gullyhunt.play.FamousPlace? = null)

/**
 * "Make a hunt for a friend": pick 3–5 places from the engine's safe list near you, write
 * (or let the AI write) a riddle for each, share a code. The friend plays it as a normal hunt
 * and earns the points; the creator never does.
 */
class FriendHuntViewModel(
    private val repository: GullyHuntRepository,
    private val spots: SpotRepository,
    private val ai: AiHuntRepository,
    private val location: StateFlow<ExplorerLocation>,
    private val myName: () -> String,
    private val english: () -> Boolean,
    /** Town / neighbourhood name → its centre and a display name (Android geocoder). */
    private val geocode: suspend (String) -> Pair<LatLng, String>? = { null },
    private val paheliMemory: com.gullyhunt.app.core.PaheliMemory? = null,
) : ViewModel() {
    /** Fresh AI riddles waiting to be used by "+ Paheli" (per pack). */
    private val aiPaheliyan = mutableListOf<com.gullyhunt.play.Paheli>()
    private val _draft = MutableStateFlow<FriendDraft>(FriendDraft.Idle)
    val draft: StateFlow<FriendDraft> = _draft.asStateFlow()

    fun start() {
        val loc = location.value
        if (!loc.isKnown) {
            _draft.value = FriendDraft.Error(UiText.of(R.string.error_no_location))
            return
        }
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
            val origin = LatLng(loc.latitude, loc.longitude)
            val area = spots.fetchArea(origin).getOrElse {
                _draft.value = FriendDraft.Error(UiText.of(R.string.error_spots_fetch))
                return@launch
            }
            val list = friendCandidates(area.spots, area.hazards, origin)
            _draft.value = if (list.size < FriendRules.minStops) FriendDraft.Error(UiText.of(R.string.friend_too_few, FriendRules.minStops))
            else FriendDraft.Pick(list, emptyList(), list.associate { it.id to haversine(origin, it).toInt() })
        }
    }

    fun toggle(id: String) {
        val p = _draft.value as? FriendDraft.Pick ?: return
        val sel = if (id in p.selected) p.selected - id
        else if (p.selected.size < FriendRules.maxStops) p.selected + id else p.selected
        _draft.value = p.copy(selected = sel)
    }

    fun toWrite() {
        val p = _draft.value as? FriendDraft.Pick ?: return
        if (p.selected.size < FriendRules.minStops) return
        val stops = p.selected.mapNotNull { id -> p.candidates.firstOrNull { it.id == id } }
        _draft.value = FriendDraft.Write(stops, emptyMap(), emptySet(), "", pool = p.candidates)
    }

    fun backToPick() = start()

    fun setRiddle(id: String, text: String) {
        val w = _draft.value as? FriendDraft.Write ?: return
        _draft.value = w.copy(riddles = w.riddles + (id to text.take(FriendRules.riddleMaxChars)), aiIds = w.aiIds - id, problem = null)
    }

    fun setQuiz(on: Boolean) {
        val w = _draft.value as? FriendDraft.Write ?: return
        _draft.value = w.copy(quiz = on, problem = null)
    }

    fun setTitle(text: String) {
        val w = _draft.value as? FriendDraft.Write ?: return
        _draft.value = w.copy(title = text.take(FriendRules.titleMaxChars))
    }

    /** Fills empty riddles with AI ones (it never sees anything but name + kind of place). */
    fun aiFill() {
        val w = _draft.value as? FriendDraft.Write ?: return
        _draft.value = w.copy(aiWriting = true)
        viewModelScope.launch {
            val planned = w.stops.mapIndexed { i, s -> planned(i, s) }
            val clues = ai.writeClues(planned, "friend:${System.currentTimeMillis()}")
            val en = english()
            val filled = w.stops.mapIndexedNotNull { i, s ->
                if (w.riddles[s.id].isNullOrBlank()) clues[i + 1]?.let { s.id to if (en) it.riddleEn else it.riddleHi } else null
            }.toMap()
            val cur = _draft.value as? FriendDraft.Write ?: return@launch
            _draft.value = cur.copy(riddles = cur.riddles + filled, aiIds = cur.aiIds + filled.keys, aiWriting = false)
        }
    }

    fun create() {
        val w = _draft.value as? FriendDraft.Write ?: return
        if (w.quiz) return createQuiz(w)
        for (s in w.stops) {
            val problem = friendRiddleProblem(w.riddles[s.id].orEmpty(), s.name)
            if (problem != null) {
                _draft.value = w.copy(
                    problem = when (problem) {
                        FriendRiddleProblem.EMPTY -> UiText.of(R.string.friend_riddle_empty, s.name)
                        FriendRiddleProblem.TOO_LONG -> UiText.of(R.string.friend_riddle_long, s.name)
                        FriendRiddleProblem.NAMES_PLACE -> UiText.of(R.string.friend_riddle_names, s.name)
                    }
                )
                return
            }
        }
        val loc = location.value
        val start = LatLng(loc.latitude, loc.longitude)
        var meters = 0.0
        var prev: com.gullyhunt.engine.Point = start
        w.stops.forEach { meters += haversine(prev, it); prev = it }
        meters += haversine(prev, start)
        val code = (1..6).map { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }.joinToString("")
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
        // The friend reads the riddles in their own app language: translate to the other one.
        // A translation that names the place (or any failure) falls back to the original.
        val originals = w.stops.map { w.riddles[it.id].orEmpty().trim() }
        val writerEnglish = english()
        val translated = ai.translateRiddles(originals, toEnglish = !writerEnglish)
        val huntSpots = w.stops.mapIndexed { i, s ->
            val riddle = originals[i]
            val other = translated?.getOrNull(i)?.takeIf { !revealsName(it, s.name) } ?: riddle
            val hint = templateClue(s.type, s.name, code)
            HuntSpot(
                orderIndex = (i + 1).toLong(),
                name = s.name,
                category = SpotCategory.of(s.type).name,
                latitude = s.lat,
                longitude = s.lng,
                riddleHi = if (writerEnglish) other else riddle,
                riddleEn = if (writerEnglish) riddle else other,
                hintHi = hint.hintHi,
                hintEn = hint.hintEn,
                points = PlayRules.spotPoints,
                kind = "SPOT",
                sourceId = s.id,
                verifyLabel = s.type.wire,
            )
        }
        val title = w.title.trim().ifBlank { "GullyHunt" }
        val hunt = Hunt(
            memberUids = emptyList(),
            title = "$title".take(100).padEnd(3, '.'),
            mode = HuntMode.FRIEND.name,
            localityName = loc.localityName.ifBlank { "—" }.padEnd(2, '.'),
            joinCode = code,
            openToJoin = true,
            status = "ACTIVE",
            totalDistanceKm = meters / 1000.0,
            startLat = start.lat,
            startLng = start.lng,
            spotCount = huntSpots.size.toLong(),
            spots = huntSpots,
            fromName = myName().take(40),
        )
            repository.createHunt(hunt)
                .onSuccess { _draft.value = FriendDraft.Created(code, title) }
                .onFailure { _draft.value = FriendDraft.Error(UiText.of(R.string.error_save_hunt)) }
        }
    }

    /**
     * Gaon Quiz for a friend (owner, 21 Nov 2026): the same picked places, answered from home.
     * Questions come from the map (nearest place, direction), never about people.
     */
    private fun createQuiz(w: FriendDraft.Write) {
        val loc = location.value
        val code = (1..6).map { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }.joinToString("")
        val huntSpots = w.stops.mapIndexed { i, s ->
            val stage = gaonQuizStage(s, w.pool, "$code:$i")
            HuntSpot(
                orderIndex = (i + 1).toLong(),
                name = s.name,
                category = SpotCategory.of(s.type).name,
                latitude = s.lat,
                longitude = s.lng,
                riddleHi = stage.riddleHi,
                riddleEn = stage.riddleEn,
                points = PlayRules.spotPoints,
                kind = "QUIZ",
                sourceId = s.id,
                verifyLabel = s.type.wire,
            ).withAasPass(stage)
        }
        val title = w.title.trim().ifBlank { "GullyHunt" }
        val hunt = Hunt(
            memberUids = emptyList(),
            title = title.take(100).padEnd(3, '.'),
            mode = HuntMode.FRIEND.name,
            localityName = loc.localityName.ifBlank { "—" }.padEnd(2, '.'),
            joinCode = code,
            openToJoin = true,
            status = "ACTIVE",
            totalDistanceKm = 0.5,
            startLat = loc.latitude,
            startLng = loc.longitude,
            spotCount = huntSpots.size.toLong(),
            spots = huntSpots,
            fromName = myName().take(40),
        )
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
            repository.createHunt(hunt)
                .onSuccess { _draft.value = FriendDraft.Created(code, title) }
                .onFailure { _draft.value = FriendDraft.Error(UiText.of(R.string.error_save_hunt)) }
        }
    }

    /**
     * The friend's area ("Rawatpur, Kanpur", "Agra"): its best-known places become riddles about
     * their history and fame. Fewer than 5? The creator adds paheliyan or "about me" questions.
     */
    fun startArea(name: String) {
        val query = name.trim()
        if (query.length < 2) return
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
            val found = geocode(query)
            if (found == null) {
                _draft.value = FriendDraft.Quiz(emptyList(), "", query, note = UiText.of(R.string.fq_area_not_found, query))
                return@launch
            }
            val (center, label) = found
            val fetched = spots.fetchFamous(center, label)
            val famous = fetched.getOrNull().orEmpty()
            // Real facts from Wikipedia go with each place: the AI may only use those.
            val picked = spots.withFacts(pickFamous(famous, "$query:${System.currentTimeMillis() / 86_400_000L}"))
            val riddles = ai.writeFamousRiddles(picked, label)
            val items = picked.mapIndexedNotNull { i, p ->
                val r = riddles[i]
                val (hi, en) = if (r != null) r.riddleHi to r.riddleEn else famousFallbackRiddle(p, label)
                famousStage(p, famous, hi, en, "$query:$i")?.let { QuizItem(QuizSource.FAMOUS, it, p) }
            }
            _draft.value = FriendDraft.Quiz(
                items, "", label,
                note = if (items.size < FriendQuizRules.minQuestions) UiText.of(R.string.fq_few_famous, items.size, FriendQuizRules.minQuestions) else null,
            )
        }
    }

    /**
     * Paheliyan, always fresh: new AI riddles when the AI answers, otherwise the hand-written
     * packs, skipping the ones this phone has already seen. One from each theme to start.
     */
    fun startPaheliyan() {
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
            val seed = "p:${System.currentTimeMillis()}"
            val seen = paheliMemory?.seenIds().orEmpty()
            val avoid = com.gullyhunt.play.ALL_PAHELIYAN.map { it.answer.substringAfter('|') }
            aiPaheliyan.clear()
            aiPaheliyan += ai.writePaheliyan(com.gullyhunt.play.PaheliPack.entries.random(), FriendQuizRules.minQuestions, avoid)
            val picked = com.gullyhunt.play.PaheliPack.entries.flatMap { pack ->
                com.gullyhunt.play.pickFresh(1, "$seed:$pack", seen, setOf(pack), aiPaheliyan)
            }.take(FriendQuizRules.minQuestions)
            _draft.value = FriendDraft.Quiz(picked.mapIndexed { i, p -> QuizItem(QuizSource.PAHELI, paheliStage(p, "$seed:$i")) }, "")
        }
    }

    /** One more riddle from the chosen theme, never one already in this quiz or seen before. */
    fun addPaheli(pack: com.gullyhunt.play.PaheliPack? = null) {
        val q = _draft.value as? FriendDraft.Quiz ?: return
        if (q.items.size >= FriendQuizRules.maxQuestions) return
        val inQuiz = q.items.filter { it.source == QuizSource.PAHELI }.map { it.stage.riddleHi }.toSet()
        val seen = paheliMemory?.seenIds().orEmpty()
        val packs = pack?.let { setOf(it) } ?: com.gullyhunt.play.PaheliPack.entries.toSet()
        val p = com.gullyhunt.play.pickFresh(20, "add:${System.currentTimeMillis()}", seen, packs, aiPaheliyan)
            .firstOrNull { it.hi !in inQuiz } ?: return
        _draft.value = q.copy(items = q.items + QuizItem(QuizSource.PAHELI, paheliStage(p, "add:${q.items.size}")), problem = null)
    }

    fun addAboutMe(template: Int, options: List<String>, answer: Int): Boolean {
        val q = _draft.value as? FriendDraft.Quiz ?: return false
        val t = ABOUT_ME.getOrNull(template) ?: return false
        if (q.items.size >= FriendQuizRules.maxQuestions) return false
        val stage = aboutMeStage(options, answer, t.hi, t.en) ?: return false
        _draft.value = q.copy(items = q.items + QuizItem(QuizSource.ABOUT_ME, stage), problem = null)
        return true
    }

    fun removeQuizItem(index: Int) {
        val q = _draft.value as? FriendDraft.Quiz ?: return
        _draft.value = q.copy(items = q.items.filterIndexed { i, _ -> i != index })
    }

    fun setQuizTitle(text: String) {
        val q = _draft.value as? FriendDraft.Quiz ?: return
        _draft.value = q.copy(title = text.take(FriendRules.titleMaxChars))
    }

    /** Saves the quiz as a friend hunt: every stop is answered from home (`kind: "QUIZ"`). */
    fun createQuizHunt() {
        val q = _draft.value as? FriendDraft.Quiz ?: return
        if (q.items.size < FriendQuizRules.minQuestions) {
            _draft.value = q.copy(problem = UiText.of(R.string.fq_need_more, FriendQuizRules.minQuestions))
            return
        }
        val loc = location.value
        val code = (1..6).map { CODE_CHARS[rnd.nextInt(CODE_CHARS.length)] }.joinToString("")
        val huntSpots = q.items.mapIndexed { i, it ->
            HuntSpot(
                orderIndex = (i + 1).toLong(),
                name = it.stage.answer.take(80),
                category = SpotCategory.OTHER.name,
                latitude = it.place?.lat ?: 0.0,
                longitude = it.place?.lng ?: 0.0,
                riddleHi = it.stage.riddleHi,
                riddleEn = it.stage.riddleEn,
                points = PlayRules.spotPoints,
                kind = "QUIZ",
                sourceId = it.place?.id ?: "${it.source.name.lowercase()}:$i",
            ).withAasPass(it.stage)
        }
        val title = q.title.trim().ifBlank { "GullyHunt Quiz" }
        val hunt = Hunt(
            memberUids = emptyList(),
            title = title.take(100).padEnd(3, '.'),
            mode = HuntMode.FRIEND.name,
            localityName = q.area.ifBlank { loc.localityName }.ifBlank { "—" }.padEnd(2, '.'),
            joinCode = code,
            openToJoin = true,
            status = "ACTIVE",
            totalDistanceKm = 0.5,
            startLat = 0.0,
            startLng = 0.0,
            spotCount = huntSpots.size.toLong(),
            spots = huntSpots,
            fromName = myName().take(40),
        )
        _draft.value = FriendDraft.Loading
        viewModelScope.launch {
            repository.createHunt(hunt)
                .onSuccess { _draft.value = FriendDraft.Created(code, title) }
                .onFailure { _draft.value = FriendDraft.Error(UiText.of(R.string.error_save_hunt)) }
        }
    }

    fun reset() { _draft.value = FriendDraft.Idle }

    private fun planned(i: Int, s: Spot) = PlannedStop(
        order = i + 1, kind = StopKind.SPOT, sourceId = s.id, name = s.name, type = s.type,
        lat = s.lat, lng = s.lng, verifyLabel = s.type.wire, points = PlayRules.spotPoints,
    )

    private companion object {
        const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
    }
}
