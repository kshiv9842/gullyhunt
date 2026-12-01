package com.gullyhunt.app.ui.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gullyhunt.app.R
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.LocalVerifier
import com.gullyhunt.app.core.UiText
import com.gullyhunt.app.data.repository.AiHuntRepository
import com.gullyhunt.app.data.repository.EmpireRepository
import com.gullyhunt.app.data.repository.LandDoc
import com.gullyhunt.app.data.repository.MyFlag
import com.gullyhunt.app.data.repository.SpotRepository
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.LatLng
import com.gullyhunt.play.CheckinBlock
import com.gullyhunt.play.ClaimBlock
import com.gullyhunt.play.Decision
import com.gullyhunt.play.EmpireDifficulty
import com.gullyhunt.engine.Hazard
import com.gullyhunt.engine.Spot
import com.gullyhunt.play.EmpireLand
import com.gullyhunt.play.EmpireProgress
import com.gullyhunt.play.EmpireRank
import com.gullyhunt.play.FlagRecord
import com.gullyhunt.play.LandStatus
import com.gullyhunt.play.LocalVerdict
import com.gullyhunt.play.canMarkWholeDay
import com.gullyhunt.play.checkinBlock
import com.gullyhunt.play.claimBlock
import com.gullyhunt.play.colorForTag
import com.gullyhunt.play.decide
import com.gullyhunt.play.empireDayKey
import com.gullyhunt.play.empireLands
import com.gullyhunt.play.empireProgress
import com.gullyhunt.play.landStatus
import com.gullyhunt.play.rankUp
import com.gullyhunt.play.shieldLeftMinutes
import com.gullyhunt.play.typeNameEn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LandRow(
    val land: EmpireLand,
    val status: LandStatus,
    val color: String?,
    val shieldMinutes: Int,
    val isCapital: Boolean,
    val doc: LandDoc?,
)

data class EmpireUi(
    val loading: Boolean = true,
    val error: UiText? = null,
    val rows: List<LandRow> = emptyList(),
    val progress: EmpireProgress = empireProgress(emptyList(), emptySet()),
    val myColor: String = "#8B1A1A",
    val difficulty: EmpireDifficulty = EmpireDifficulty.EASY,
    val dayKey: String = "",
    val night: Boolean = false,
    val held: Int = 0,
    val shieldMinutes: Int = 0,
    val origin: LatLng? = null,
)

sealed interface ClaimState {
    data object Idle : ClaimState
    data object Verifying : ClaimState
    data class Error(val message: UiText) : ClaimState
}

/** The Raj Tilak moment: a flag went up, a land stayed all day, or a new rank. */
data class EmpireMoment(val landName: String, val rank: EmpireRank?, val wholeDay: Boolean, val district: String, val dayKey: String)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EmpireViewModel(
    private val repo: EmpireRepository,
    private val spots: SpotRepository,
    private val ai: AiHuntRepository,
    private val verifier: LocalVerifier?,
    private val location: StateFlow<ExplorerLocation>,
    private val isOnline: StateFlow<Boolean>,
) : ViewModel() {

    private val tag = MutableStateFlow<String?>(null)
    private val area = MutableStateFlow<List<EmpireLand>>(emptyList())
    private val origin = MutableStateFlow<LatLng?>(null)
    private val loadError = MutableStateFlow<UiText?>(null)
    private val loading = MutableStateFlow(true)
    private val now = MutableStateFlow(System.currentTimeMillis())
    private val difficulty = MutableStateFlow(EmpireDifficulty.EASY)
    /** Last fetched places (6 km), so changing difficulty needs no new download. */
    private var raw: Pair<List<Spot>, List<Hazard>>? = null

    /** Bumped by load(): listeners that failed (e.g. offline) start again. */
    private val refresh = MutableStateFlow(0)
    private val flags = refresh.flatMapLatest { repo.observeFlags().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<MyFlag>())
    private val lands = combine(area, refresh) { a, _ -> a }.flatMapLatest { list ->
        repo.observeLands(list.map { it.landId }).catch { emit(emptyMap()) }
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _claim = MutableStateFlow<ClaimState>(ClaimState.Idle)
    val claim: StateFlow<ClaimState> = _claim.asStateFlow()

    private val _moment = MutableStateFlow<EmpireMoment?>(null)
    val moment: StateFlow<EmpireMoment?> = _moment.asStateFlow()
    fun dismissMoment() { _moment.value = null }

    private val marking = mutableSetOf<String>()

    val ui: StateFlow<EmpireUi> = combine(
        combine(tag, area, lands, flags, now) { t, a, l, f, n -> Inputs(t, a, l, f, n) },
        combine(loading, loadError, origin, difficulty) { lo, er, o, d -> Extra(lo, er, o, d) },
    ) { i, x -> build(i, x) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EmpireUi())

    private data class Inputs(val tag: String?, val area: List<EmpireLand>, val lands: Map<String, LandDoc>, val flags: List<MyFlag>, val now: Long)
    private data class Extra(val loading: Boolean, val error: UiText?, val origin: LatLng?, val difficulty: EmpireDifficulty)

    init {
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                now.value = System.currentTimeMillis()
                checkWholeDay()
            }
        }
        viewModelScope.launch { lands.collect { checkWholeDay() } }
        // The screen may open before the GPS fix (e.g. the app reopened on this screen):
        // load as soon as the location becomes known.
        viewModelScope.launch {
            location.map { it.isKnown }.distinctUntilChanged().drop(1).collect { known -> if (known) load() }
        }
    }

    fun hasLocation(): Boolean = location.value.isKnown

    fun load() {
        val loc = location.value
        if (!loc.isKnown) {
            loadError.value = UiText.of(R.string.empire_need_location)
            loading.value = false
            return
        }
        loading.value = true
        loadError.value = null
        refresh.value++
        viewModelScope.launch {
            if (tag.value == null) {
                repo.ensureTag().onSuccess { tag.value = it }.onFailure { e ->
                    loadError.value = UiText.of(serverErrorText(e))
                }
            }
            val o = LatLng(loc.latitude, loc.longitude)
            origin.value = o
            spots.fetchArea(o)
                .onSuccess {
                    raw = it.spots to it.hazards
                    area.value = empireLands(it.spots, it.hazards, o, difficulty.value)
                }
                .onFailure { loadError.value = UiText.of(R.string.error_spots_fetch) }
            loading.value = false
        }
    }

    private fun build(i: Inputs, x: Extra): EmpireUi {
        val myTag = i.tag.orEmpty()
        val held = i.lands.filterValues { myTag.isNotEmpty() && it.state.ownerTag == myTag }.keys
        val progress = empireProgress(i.flags.map { it.record }, held, x.difficulty)
        val day = empireDayKey(i.now)
        val rows = i.area.map { land ->
            val doc = i.lands[land.landId]
            val st = landStatus(land, doc?.state, myTag)
            LandRow(
                land = land,
                status = st,
                color = doc?.state?.color?.takeIf { st == LandStatus.MINE || st == LandStatus.RIVAL },
                shieldMinutes = shieldLeftMinutes(doc?.state, i.now),
                isCapital = land.landId == progress.capitalLandId,
                doc = doc,
            )
        }
        return EmpireUi(
            loading = x.loading,
            error = x.error,
            rows = rows,
            progress = progress,
            myColor = if (myTag.isEmpty()) "#8B1A1A" else colorForTag(myTag),
            difficulty = x.difficulty,
            dayKey = day,
            night = CurfewManager.isCurfewTime(i.now),
            held = held.size,
            shieldMinutes = rows.filter { it.status == LandStatus.MINE }.maxOfOrNull { it.shieldMinutes } ?: 0,
            origin = x.origin,
        )
    }

    /** Why the flag can't go up on this land right now, as text; null when it can. */
    fun blockText(row: LandRow, u: EmpireUi): UiText? {
        val b = claimBlock(row.land, row.doc?.state, tag.value.orEmpty(), System.currentTimeMillis(), CurfewManager.isCurfewNow())
            ?: return null
        return when (b) {
            ClaimBlock.CLOSED -> UiText.of(R.string.empire_block_closed)
            ClaimBlock.NIGHT -> UiText.of(R.string.empire_block_night)
            ClaimBlock.ALREADY_YOURS -> UiText.of(R.string.empire_block_yours)
            ClaimBlock.SHIELDED -> UiText.of(R.string.empire_block_shield, row.shieldMinutes / 60, row.shieldMinutes % 60)
        }
    }

    fun clearClaimError() { if (_claim.value is ClaimState.Error) _claim.value = ClaimState.Idle }

    /** Easy 500 m … Expand 5 km: the lands shown, and the crown they can give. */
    fun selectDifficulty(d: EmpireDifficulty) {
        if (difficulty.value == d) return
        difficulty.value = d
        val o = origin.value ?: return
        raw?.let { (sp, hz) -> area.value = empireLands(sp, hz, o, d) }
    }

    /** Same checks as a check-in: 100 m, good GPS, no fake GPS, then the layered photo check. */
    fun claim(row: LandRow, bitmap: Bitmap, fix: ExplorerLocation) {
        val u = ui.value
        val myTag = tag.value
        if (myTag == null || !isOnline.value) { _claim.value = ClaimState.Error(UiText.of(R.string.empire_need_internet)); return }
        blockText(row, u)?.let { _claim.value = ClaimState.Error(it); return }
        val block = checkinBlock(
            player = fix.takeIf { it.isKnown }?.let { LatLng(it.latitude, it.longitude) },
            accuracyMeters = fix.accuracyMeters,
            target = LatLng(row.land.spot.lat, row.land.spot.lng),
            curfew = CurfewManager.isCurfewNow(),
            mockLocation = fix.isMock,
        )
        if (block != null) {
            _claim.value = ClaimState.Error(
                when (block) {
                    CheckinBlock.CURFEW -> UiText.of(R.string.empire_block_night)
                    CheckinBlock.NO_FIX -> UiText.of(R.string.checkin_no_fix)
                    CheckinBlock.GPS_INACCURATE -> UiText.of(R.string.checkin_gps_inaccurate)
                    CheckinBlock.TOO_FAR -> UiText.of(R.string.checkin_too_far, Engine.checkinRadiusMeters.toInt())
                    CheckinBlock.MOCK_LOCATION -> UiText.of(R.string.checkin_mock_location)
                }
            )
            return
        }
        _claim.value = ClaimState.Verifying
        viewModelScope.launch {
            val spot = row.land.spot
            val local = verifier?.check(bitmap, spot.type.wire)
            if (local?.duplicate == true) { _claim.value = ClaimState.Error(UiText.of(R.string.verify_duplicate)); return@launch }
            val expected = "the ${typeNameEn(spot.type)} \"${spot.name}\""
            val aiResult = if (local?.verdict == LocalVerdict.BAD_PHOTO || local?.verdict == LocalVerdict.MISMATCH) null
            else ai.verifyCheckInPhoto(bitmap, expected, isChallenge = false, indoor = false).getOrNull()
            when (decide(local?.verdict ?: LocalVerdict.UNSURE, aiResult?.verified)) {
                Decision.ACCEPT_AI, Decision.ACCEPT_LOCAL -> Unit
                Decision.REJECT -> {
                    _claim.value = ClaimState.Error(
                        when (local?.verdict) {
                            LocalVerdict.BAD_PHOTO -> UiText.of(R.string.verify_bad_photo)
                            LocalVerdict.MISMATCH -> UiText.of(R.string.verify_mismatch)
                            else -> UiText.of(R.string.empire_photo_rejected)
                        }
                    )
                    return@launch
                }
                // A flag can't wait in a queue (someone else could be there): try again online.
                Decision.QUEUE -> { _claim.value = ClaimState.Error(UiText.of(R.string.empire_photo_unsure)); return@launch }
            }
            val before = u.progress
            val day = empireDayKey(System.currentTimeMillis())
            val d = difficulty.value
            repo.claim(row.land, myTag, colorForTag(myTag), row.doc, fix.district, day, d)
                .onSuccess {
                    local?.let { verifier?.remember(it.hash) }
                    _claim.value = ClaimState.Idle
                    val heldAfter = u.rows.filter { it.status == LandStatus.MINE }.map { it.land.landId }.toSet() + row.land.landId
                    val after = empireProgress(
                        flags.value.map { it.record } + FlagRecord(day, row.land.landId, System.currentTimeMillis(), took = row.doc != null, wholeDay = false, difficulty = d, id = "new"),
                        heldAfter,
                        d,
                    )
                    _moment.value = EmpireMoment(spot.name, rankUp(before, after), wholeDay = false, district = fix.district, dayKey = day)
                }
                .onFailure { e ->
                    _claim.value = ClaimState.Error(
                        UiText.of(if (isDenied(e)) R.string.empire_server_denied else R.string.empire_claim_failed)
                    )
                }
        }
    }

    /** At/after 19:00, a flag that is still mine becomes "whole day" (and maybe Malik). */
    private fun checkWholeDay() {
        val myTag = tag.value ?: return
        val t = System.currentTimeMillis()
        val l = lands.value
        flags.value.forEach { f ->
            val id = f.record.id
            if (id in marking) return@forEach
            if (!canMarkWholeDay(f.record, l[f.record.landId]?.state, myTag, t)) return@forEach
            marking += id
            viewModelScope.launch {
                val before = ui.value.progress
                repo.markWholeDay(id).onSuccess {
                    val held = l.filterValues { it.state.ownerTag == myTag }.keys
                    val after = empireProgress(flags.value.map { if (it.record.id == id) it.record.copy(wholeDay = true) else it.record }, held, difficulty.value)
                    _moment.value = EmpireMoment(f.spotName, rankUp(before, after), wholeDay = true, district = location.value.district, dayKey = f.record.dayKey)
                }.onFailure { marking -= id }
            }
        }
    }

    private fun isDenied(e: Throwable): Boolean = generateSequence(e) { it.cause }.any {
        it is com.google.firebase.firestore.FirebaseFirestoreException &&
            it.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
    }

    /** "No internet" only when it really is the network; a refusal by the server says so. */
    private fun serverErrorText(e: Throwable): Int = when {
        isDenied(e) -> R.string.empire_server_denied
        !isOnline.value -> R.string.empire_need_internet
        else -> R.string.empire_server_busy
    }
}
