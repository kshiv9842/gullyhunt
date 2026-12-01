package com.gullyhunt.app.ui.viewmodel

import com.gullyhunt.play.HuntRoute
import com.gullyhunt.play.aasPassStage
import com.gullyhunt.play.aasPassCorrect
import com.gullyhunt.play.genericStage
import com.gullyhunt.app.data.model.AAS_PASS_DONE
import com.gullyhunt.app.data.model.withAasPass
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.UiText
import com.gullyhunt.app.core.CurfewStatus
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.HuntDifficulty
import com.gullyhunt.app.data.model.HuntMode
import com.gullyhunt.app.data.model.HuntSpot
import com.gullyhunt.app.data.model.SpotCategory
import com.gullyhunt.app.data.model.LeaderboardEntry
import com.gullyhunt.app.data.model.PhotoVerificationResult
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.app.data.repository.AiHuntRepository
import com.gullyhunt.app.data.repository.GullyHuntRepository
import com.gullyhunt.app.data.repository.SpotRepository
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.FailReason
import com.gullyhunt.engine.GENERIC_CHALLENGES
import com.gullyhunt.engine.HuntRequest
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.SpotType
import com.gullyhunt.spots.AreaData
import androidx.annotation.StringRes
import com.gullyhunt.engine.endsAfterCurfew
import com.gullyhunt.engine.generateHunt
import com.gullyhunt.play.CheckinBlock
import com.gullyhunt.play.checkinBlock
import com.gullyhunt.play.planStops
import com.gullyhunt.play.typeNameEn
import com.gullyhunt.engine.HuntMode as EngineHuntMode
import com.google.firebase.firestore.FirebaseFirestoreException
import com.gullyhunt.app.data.model.Crew
import com.gullyhunt.app.data.repository.ContentRepository
import com.gullyhunt.app.data.repository.PendingCheckinStore
import com.gullyhunt.play.CivicCheck
import com.gullyhunt.play.civicCheckFor
import com.gullyhunt.play.challengeClue
import com.gullyhunt.play.HomeRules
import com.gullyhunt.play.Decision
import com.gullyhunt.play.LocalVerdict
import com.gullyhunt.play.decide
import com.gullyhunt.play.homeRoundScores
import com.gullyhunt.play.pickHomeChallenges
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

sealed interface HuntGenerationState {
    data object Idle : HuntGenerationState
    data class Generating(val mode: HuntMode, val locality: String, @param:StringRes val stepRes: Int) : HuntGenerationState
    data class Error(val message: UiText) : HuntGenerationState
}

sealed interface PhotoCheckInState {
    data object Idle : PhotoCheckInState
    data object Verifying : PhotoCheckInState
    data class Verified(
        val result: PhotoVerificationResult,
        val pointsAwarded: Long
    ) : PhotoCheckInState
    data class Rejected(val result: PhotoVerificationResult) : PhotoCheckInState
    /** No internet: photo saved on the phone, checked automatically when back online. */
    /** Photo kept on the phone; `offline` = no internet, else the AI was busy/unreachable. */
    data class Queued(val offline: Boolean = true) : PhotoCheckInState
    data class Error(val message: UiText) : PhotoCheckInState
}

/**
 * A check-in that just succeeded: drives the "share to feed?" and civic question sheet.
 * The photo stays in memory only until the sheet closes (never written to storage).
 */
data class CheckinMoment(
    val huntId: String,
    val spotIndex: Int,
    val category: String,
    val sourceId: String,
    val civic: CivicCheck?,
    val photo: Bitmap?,
    val points: Long,
    /** Photo taken inside the player's home (Ghar Mode): sharing needs explicit consent. */
    val home: Boolean = false,
    /** First stamp of this kind ("Mera Gaon"), or null. */
    val newStamp: com.gullyhunt.play.Stamp? = null,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GullyHuntViewModel(
    private val repository: GullyHuntRepository,
    private val aiRepository: AiHuntRepository,
    private val spotRepository: SpotRepository,
    private val currentUserId: String,
    private val pendingStore: PendingCheckinStore? = null,
    private val content: ContentRepository? = null,
    onlineFlow: Flow<Boolean> = flowOf(true),
    /** On-phone first layer of the photo check (null in unit tests). */
    private val localVerifier: com.gullyhunt.app.core.LocalVerifier? = null,
    /** Server check-ins for real places in v2 hunts (null = off, e.g. unit tests). */
    private val serverCheckin: com.gullyhunt.app.data.repository.ServerCheckin? = null,
    /** Hunts build the empire: a Location check-in also raises a flag (null in unit tests). */
    private val empire: com.gullyhunt.app.data.repository.EmpireRepository? = null,
    /** Asks the phone right now; the flow can lag after the app was in the background (camera). */
    private val onlineNow: (() -> Boolean)? = null,
    /** Riddles this player has seen, so every game picks fresh ones. */
    private val paheliMemory: com.gullyhunt.app.core.PaheliMemory? = null,
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = onlineFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Keys ("huntId_index") of check-ins waiting for internet. */
    val pendingCheckins: StateFlow<Set<String>> = (pendingStore?.pending ?: flowOf(emptyList()))
        .map { list -> list.map { it.key }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _checkinMoment = MutableStateFlow<CheckinMoment?>(null)
    val checkinMoment: StateFlow<CheckinMoment?> = _checkinMoment.asStateFlow()

    fun dismissCheckinMoment() {
        _checkinMoment.value = null
    }

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreOrThrow(error)
                Log.w(TAG, "Error observing user profile", root)
                emit(UiState.Error(root.message ?: "Failed to load explorer profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val myHuntsState: StateFlow<UiState<List<Hunt>>> =
        repository.observeMyHunts(currentUserId)
            .map<List<Hunt>, UiState<List<Hunt>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreOrThrow(error)
                Log.w(TAG, "Error observing hunts", root)
                emit(UiState.Error(root.message ?: "Failed to load hunts"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    /**
     * Places / challenges this player finished, kept privately after their hunts are deleted
     * (time-bound hunts). Loaded once, then topped up from the hunts as stops get done.
     */
    private val placeHistory = MutableStateFlow<Pair<List<String>, List<String>>?>(null)

    init {
        viewModelScope.launch {
            val saved = repository.loadPlaceHistory(currentUserId)
            placeHistory.value = saved
            val backfilled = mutableSetOf<String>()
            val deleting = mutableSetOf<String>()
            myHuntsState.collect { st ->
                val hunts = (st as? UiState.Success)?.data ?: return@collect
                // Old hunts (made before hunts were time-bound): their creator gives them an end.
                hunts.filter { it.expiresAt == null && it.creatorUid == currentUserId && it.id.isNotBlank() && it.id !in backfilled }
                    .forEach { h -> backfilled += h.id; repository.backfillExpiry(h, System.currentTimeMillis()) }
                val (oldSpots, oldChallenges) = placeHistory.value ?: return@collect
                val done = hunts.flatMap { it.spots }.filter { it.spotCompleted && it.sourceId.isNotBlank() }
                val newSpots = done.filter { !it.isChallenge && !it.sourceId.startsWith("aas:") }.map { it.sourceId }.filterNot { it in oldSpots }
                val newChallenges = done.filter { it.isChallenge }.map { it.sourceId }.filterNot { it in oldChallenges }
                if (newSpots.isNotEmpty() || newChallenges.isNotEmpty()) {
                    val next = (oldSpots + newSpots).distinct() to (oldChallenges + newChallenges).distinct()
                    if (repository.savePlaceHistory(currentUserId, next.first, next.second)) placeHistory.value = next
                    else return@collect // keep the hunts until their places are in the history
                }
                // Time-bound games: the creator's app deletes a hunt [DELETE_GRACE_MS] after its end
                // (points for stops done in time are claimed in that window). Firestore's TTL policy
                // on hunts.expiresAt does the same on the server once the project has billing (Blaze).
                val now = System.currentTimeMillis()
                hunts.filter { h ->
                    h.creatorUid == currentUserId && h.id.isNotBlank() && h.id !in deleting &&
                        (h.expiresAtMillis ?: Long.MAX_VALUE) + DELETE_GRACE_MS < now
                }.forEach { h -> deleting += h.id; repository.deleteHunt(h.id) }
            }
        }
    }

    val leaderboardState: StateFlow<UiState<List<LeaderboardEntry>>> =
        repository.observeLeaderboard()
            .map<List<LeaderboardEntry>, UiState<List<LeaderboardEntry>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreOrThrow(error)
                Log.w(TAG, "Error observing leaderboard", root)
                emit(UiState.Error(root.message ?: "Failed to load leaderboard"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _selectedHuntId = MutableStateFlow<String?>(null)
    val selectedHuntId: StateFlow<String?> = _selectedHuntId.asStateFlow()

    val activeHuntState: StateFlow<UiState<Hunt?>> =
        _selectedHuntId.flatMapLatest { huntId ->
            if (huntId.isNullOrBlank()) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeHunt(huntId)
                    .map<Hunt?, UiState<Hunt?>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreOrThrow(error)
                        Log.w(TAG, "Error observing active hunt", root)
                        emit(UiState.Error(root.message ?: "Failed to load active hunt"))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Success(null)
        )

    /**
     * The open hunt's game time just ended (owner, 30 Nov 2026): it leaves the screen at once,
     * with a message why. The server cron deletes it within the hour.
     */
    fun onHuntTimeOver(huntId: String) {
        if (_selectedHuntId.value == huntId) _selectedHuntId.value = null
        _statusBannerMessage.value = UiText.failure(R.string.msg_hunt_expired)
    }

    private val _explorerLocation = MutableStateFlow(ExplorerLocation.UNKNOWN)
    val explorerLocation: StateFlow<ExplorerLocation> = _explorerLocation.asStateFlow()

    private val _curfewStatus = MutableStateFlow(CurfewManager.checkCurfewStatus())
    val curfewStatus: StateFlow<CurfewStatus> = _curfewStatus.asStateFlow()

    private val _huntGenerationState = MutableStateFlow<HuntGenerationState>(HuntGenerationState.Idle)
    val huntGenerationState: StateFlow<HuntGenerationState> = _huntGenerationState.asStateFlow()

    private val _photoCheckInState = MutableStateFlow<PhotoCheckInState>(PhotoCheckInState.Idle)
    val photoCheckInState: StateFlow<PhotoCheckInState> = _photoCheckInState.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<UiText?>(null)
    val statusBannerMessage: StateFlow<UiText?> = _statusBannerMessage.asStateFlow()

    /** A hint was just unlocked: shown as the little race-to-the-place card, not a toast. */
    private val _hintMoment = MutableStateFlow<com.gullyhunt.app.ui.components.HintMoment?>(null)
    val hintMoment: StateFlow<com.gullyhunt.app.ui.components.HintMoment?> = _hintMoment.asStateFlow()
    fun clearHintMoment() { _hintMoment.value = null }

    /** Debug builds only: shows the "building your hunt" popup through its steps (no hunt made). */
    fun debugBuilding() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            val loc = _explorerLocation.value.localityName
            for (res in listOf(R.string.gen_step_places, R.string.gen_step_riddles, R.string.gen_step_saving)) {
                _huntGenerationState.value = HuntGenerationState.Generating(HuntMode.SOLO, loc, res)
                kotlinx.coroutines.delay(5000)
            }
            _huntGenerationState.value = HuntGenerationState.Idle
        }
    }

    /** Debug builds only: shows the three hint cards one after another (nothing is spent). */
    fun debugHintMoments() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            for (lvl in 0..3) {
                _hintMoment.value = com.gullyhunt.app.ui.components.HintMoment(
                    System.nanoTime(), lvl.coerceAtLeast(1), com.gullyhunt.play.PlayRules.hintCosts[(lvl - 1).coerceAtLeast(0)], wrong = lvl == 0,
                )
                kotlinx.coroutines.delay(3600)
            }
        }
    }

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    init {
        // Once per session: reopen the newest active hunt (so "Active trail" isn't empty after
        // a restart), and clear expired Google coordinates (30-day rule) from old hunts.
        viewModelScope.launch {
            val hunts = myHuntsState.first { it is UiState.Success } as UiState.Success
            if (_selectedHuntId.value == null) {
                hunts.data.filter { it.status == "ACTIVE" }
                    .maxByOrNull { it.createdAt?.seconds ?: 0L }
                    ?.let { _selectedHuntId.value = it.id }
            }
            repository.scrubExpiredGoogleCoordinates(hunts.data)
        }
        viewModelScope.launch {
            while (true) {
                _curfewStatus.value = CurfewManager.checkCurfewStatus()
                delay(30_000L)
            }
        }
        // Back online (or app start): check the photos taken without internet.
        viewModelScope.launch {
            combine(isOnline, myHuntsState) { online, hunts -> online && hunts is UiState.Success }
                .collect { ready -> if (ready) syncPendingCheckins() }
        }
        // Online but the AI was busy: try the waiting photos again every minute.
        viewModelScope.launch {
            while (true) {
                delay(60_000L)
                if (isOnline.value && myHuntsState.value is UiState.Success && pendingCheckins.value.isNotEmpty()) syncPendingCheckins()
            }
        }
    }

    private val syncMutex = Mutex()

    private suspend fun syncPendingCheckins() = syncMutex.withLock {
        val store = pendingStore ?: return@withLock
        val hunts = (myHuntsState.value as? UiState.Success)?.data ?: return@withLock
        for (p in store.pending.value) {
            if (!isOnline.value) return@withLock
            val hunt = hunts.firstOrNull { it.id == p.huntId }
            val spot = hunt?.spots?.getOrNull(p.spotIndex)
            if (hunt == null || spot == null || spot.spotCompleted || hunt.status == "COMPLETED") {
                store.remove(p)
                continue
            }
            val bitmap = store.decode(p) ?: run { store.remove(p); null } ?: continue
            val local = localVerifier?.check(bitmap, spot.verifyLabel)
            // v2 place stops: the server decides (with where and when the photo was taken).
            val sc = serverCheckin
            if (sc != null && sc.enabled && hunt.serverChecksPlaces() && !spot.isChallenge && !hunt.isHome && p.lat != null && p.lng != null) {
                val r = runCatching {
                    sc.check(hunt.id, p.spotIndex, p.lat, p.lng, p.accuracy ?: 999.0, p.mock, p.takenAtMillis, bitmap)
                }.getOrNull() ?: return@withLock // server unreachable: try again later
                store.remove(p)
                if (r.verified) {
                    local?.let { localVerifier?.remember(it.hash) }
                    _statusBannerMessage.value = UiText.success(R.string.msg_offline_checkin_done, p.spotIndex + 1)
                } else {
                    _statusBannerMessage.value = UiText.failure(R.string.msg_offline_checkin_rejected, p.spotIndex + 1)
                }
                continue
            }
            val ai = aiRepository.verifyCheckInPhoto(bitmap, expectedFor(spot), spot.isChallenge, indoor = hunt.isHome).getOrNull()
            when (decide(local?.verdict ?: LocalVerdict.UNSURE, ai?.verified)) {
                Decision.QUEUE -> return@withLock // AI unreachable and the phone isn't sure: try again later
                Decision.ACCEPT_AI, Decision.ACCEPT_LOCAL -> {
                    val note = ai?.let { "${it.feedbackHi} / ${it.feedbackEn}" } ?: LOCAL_NOTE
                    repository.completeSpotCheckIn(hunt, p.spotIndex, note)
                    local?.let { localVerifier?.remember(it.hash) }
                    store.remove(p)
                    _statusBannerMessage.value = UiText.success(R.string.msg_offline_checkin_done, p.spotIndex + 1)
                }
                Decision.REJECT -> {
                    store.remove(p)
                    _statusBannerMessage.value = UiText.failure(R.string.msg_offline_checkin_rejected, p.spotIndex + 1)
                }
            }
        }
    }

    /** Shown on a stop accepted by the on-phone check while the AI was unavailable. */
    private val LOCAL_NOTE = "फ़ोन की जाँच से माना गया (AI उपलब्ध नहीं था) / Accepted by the on-phone check (AI unavailable)"

    private fun expectedFor(spot: HuntSpot): String = if (spot.sourceId.startsWith("home_")) {
        spot.riddleEn
    } else if (spot.isChallenge) {
        GENERIC_CHALLENGES.firstOrNull { it.id == spot.sourceId }?.en ?: spot.name.ifBlank { spot.verifyLabel }
    } else {
        val type = SpotType.entries.firstOrNull { it.name == spot.category }
        "the ${type?.let(::typeNameEn) ?: "place"} \"${spot.name}\""
    }

    fun updateExplorerLocation(location: ExplorerLocation) {
        _explorerLocation.value = location
        // Free sources only (OSM places + hazards saved on the phone), once per ~500 m: a hunt
        // here later starts fast. Paid Google Places is fetched only when a hunt dialog opens.
        if (location.isKnown) {
            val here = LatLng(location.latitude, location.longitude)
            if (warmedAt?.let { com.gullyhunt.engine.haversine(it, here) > WARM_AGAIN_METERS } != false) {
                warmedAt = here
                spotRepository.warmFreeSources(here)
            }
        }
    }

    private var warmedAt: LatLng? = null
    private var prefetchJob: kotlinx.coroutines.Job? = null

    /**
     * A hunt dialog just opened: fetch this area now, while the player picks a route and a
     * difficulty, so "Start" finds it ready (fetchArea keeps it in memory). Covers Easy–Hard
     * (6 km); Expand (8 km) fetches its wider area on start.
     */
    fun prefetchArea() {
        val loc = _explorerLocation.value
        if (!loc.isKnown || prefetchJob?.isActive == true) return
        prefetchJob = viewModelScope.launch {
            spotRepository.fetchArea(LatLng(loc.latitude, loc.longitude), areaRadiusFor(HuntDifficulty.EASY), enoughSpotsFor(HuntDifficulty.HARD))
        }
    }

    fun selectHunt(huntId: String) {
        _selectedHuntId.value = huntId
        _photoCheckInState.value = PhotoCheckInState.Idle
    }

    fun clearBannerMessage() {
        _statusBannerMessage.value = null
    }

    fun resetHuntGenerationState() {
        _huntGenerationState.value = HuntGenerationState.Idle
    }

    fun resetPhotoCheckInState() {
        _photoCheckInState.value = PhotoCheckInState.Idle
    }

    fun saveUserProfile(
        displayName: String,
        phoneNumber: String,
        preferredLanguage: String,
        ageVerified: Boolean,
        role: String
    ) {
        val currentProfile = (userProfileState.value as? UiState.Success)?.data
        viewModelScope.launch {
            _isSavingProfile.value = true
            val result = repository.saveUserProfile(
                displayName = displayName,
                phoneNumber = phoneNumber,
                preferredLanguage = preferredLanguage,
                ageVerified = ageVerified,
                role = role,
                existingProfile = currentProfile
            )
            _isSavingProfile.value = false
            result.onSuccess {
                _statusBannerMessage.value = UiText.success(R.string.msg_profile_saved)
            }.onFailure {
                _statusBannerMessage.value = UiText.failure(R.string.msg_profile_save_failed)
            }
        }
    }

    /**
     * GPS location → real spots (OSM) → Hunt Engine → riddles → save.
     * The engine alone decides which places are used; the AI only writes riddles.
     */
    fun startNewHunt(
        mode: HuntMode,
        difficulty: HuntDifficulty,
        crew: Crew? = null,
        route: HuntRoute = HuntRoute.LOCATION,
        onHuntCreated: (String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        _curfewStatus.value = CurfewManager.checkCurfewStatus(now)
        val loc = _explorerLocation.value
        val fail = { text: UiText -> _huntGenerationState.value = HuntGenerationState.Error(text) }

        // School Mode needs kid teams without accounts (PRODUCT.md); not built yet.
        if (mode == HuntMode.SCHOOL) return fail(UiText.of(R.string.error_school_mode_soon))
        if (route == HuntRoute.AAS_PASS && (mode == HuntMode.SOLO || mode == HuntMode.TEAM)) {
            return startAasPassHunt(mode, difficulty, crew, onHuntCreated)
        }
        if (!loc.isKnown) return fail(UiText.of(R.string.error_no_location))
        // "Approximate" location (Android 12+) is km-wide: spots and the 100 m camera unlock
        // would never work. Ask for precise location instead of building a broken hunt.
        if (mode != HuntMode.DAILY && (loc.accuracyMeters ?: 0.0) > MAX_START_ACCURACY_METERS) {
            return fail(UiText.of(R.string.error_precise_location))
        }
        if (!BuildConfig.DEBUG && !loc.fromGps) return fail(UiText.of(R.string.error_no_location))
        if (CurfewManager.isCurfewNow(now)) return fail(UiText.of(R.string.curfew_subtitle))
        if (_huntGenerationState.value is HuntGenerationState.Generating) return

        viewModelScope.launch {
            val step = { res: Int -> _huntGenerationState.value = HuntGenerationState.Generating(mode, loc.localityName, res) }
            val origin = LatLng(loc.latitude, loc.longitude)
            // Daily Challenge is object-based (engine: dailyObjectsOnly): no places to fetch.
            val area = if (mode == HuntMode.DAILY && Engine.dailyObjectsOnly) {
                step(R.string.gen_step_objects)
                AreaData(emptyList(), emptyList(), 0)
            } else {
                step(R.string.gen_step_places)
                prefetchJob?.join() // a prefetch already on its way: use it (cache), don't fetch twice
            prefetchJob?.join() // a prefetch already on its way: use it (cache), don't fetch twice
                spotRepository.fetchArea(origin, areaRadiusFor(difficulty), enoughSpotsFor(difficulty)).getOrElse {
                    return@launch fail(UiText.of(R.string.error_spots_fetch_hunt))
                }
            }

            // Regional challenge pack (admins publish it in Firestore); never blocks the hunt.
            val pack = content?.challengePack(loc.state).orEmpty()

            // History: avoid places / challenges this player already did.
            val (visited, done) = pastStops()

            val result = generateHunt(
                HuntRequest(
                    origin = origin,
                    difficulty = difficulty.engine,
                    mode = when (mode) {
                        HuntMode.DAILY -> EngineHuntMode.DAILY
                        HuntMode.TEAM -> EngineHuntMode.TEAM
                        else -> EngineHuntMode.SOLO
                    },
                    spots = area.spots,
                    hazards = area.hazards,
                    visitedSpotIds = visited,
                    doneChallengeIds = done,
                    extraChallenges = pack,
                    nowMillis = now,
                    tzOffsetMinutes = CurfewManager.tzOffsetMinutes(now),
                    enforceCurfew = CurfewManager.enabled,
                    seed = "$currentUserId:$now",
                )
            )
            if (!result.ok) {
                return@launch fail(
                    when (result.reason) {
                        FailReason.CURFEW -> UiText.of(R.string.curfew_subtitle)
                        FailReason.ENDS_AFTER_CURFEW -> UiText.of(R.string.error_ends_after_curfew, result.estimatedMinutes)
                        else -> UiText.of(R.string.error_no_location)
                    }
                )
            }
            // Same rule in IST too, in case the phone's time zone is wrong.
            if (CurfewManager.enabled && endsAfterCurfew(now, result.estimatedMinutes, Engine.defaultTzOffsetMinutes)) {
                return@launch fail(UiText.of(R.string.error_ends_after_curfew, result.estimatedMinutes))
            }

            step(R.string.gen_step_riddles)
            val tPlaces = System.currentTimeMillis()
            val planned = planStops(result, difficulty.engine)
            // Different riddle wording per player, even in Daily mode (same places for all).
            val clues = aiRepository.writeClues(planned, "${result.seedUsed}:$currentUserId")
            val packById = pack.associateBy { it.id }
            val spots = planned.map { p ->
                // Pack challenges aren't in the app's built-in list: use the pack's own text.
                val clue = packById[p.sourceId]?.let { challengeClue(it.hi, it.en) } ?: clues.getValue(p.order)
                HuntSpot(
                    orderIndex = p.order.toLong(),
                    name = p.name,
                    category = SpotCategory.of(p.type).name,
                    latitude = p.lat,
                    longitude = p.lng,
                    riddleEn = clue.riddleEn,
                    riddleHi = clue.riddleHi,
                    hintEn = clue.hintEn,
                    hintHi = clue.hintHi,
                    points = p.points,
                    kind = p.kind.name,
                    sourceId = p.sourceId,
                    verifyLabel = p.verifyLabel,
                ).withAasPass(aasPassStage(p, area.spots, "${result.seedUsed}:${p.order}", difficulty.engine))
            }

            val needsJoinCode = mode == HuntMode.TEAM
            // A Team hunt with a crew includes every crew member (they joined the crew themselves).
            val members = (listOf(currentUserId) + (crew?.memberUids.orEmpty().takeIf { mode == HuntMode.TEAM } ?: emptyList()))
                .distinct().take(20)
            val newHunt = Hunt(
                creatorUid = currentUserId,
                memberUids = members,
                title = "GullyHunt • ${loc.localityName.ifBlank { "Khoj" }}".take(100),
                mode = mode.name,
                // Never blank: the rules need 2+ characters (a fresh install may have no place name yet).
                localityName = loc.localityName.ifBlank { loc.district }.ifBlank { "Khoj" }.padEnd(2, '.'),
                joinCode = if (needsJoinCode) generateJoinCode() else "",
                openToJoin = needsJoinCode,
                status = "ACTIVE",
                totalDistanceKm = result.totalMeters / 1000.0,
                startLat = result.start.lat,
                startLng = result.start.lng,
                spotCount = spots.size.toLong(),
                completedSpots = 0L,
                totalPointsEarned = 0L,
                dailyDate = if (mode == HuntMode.DAILY) CurfewManager.todayDateKey() else "",
                schoolSubject = "",
                spots = if (mode == HuntMode.SOLO || mode == HuntMode.TEAM) freshenGeneric(spots, "${result.seedUsed}:fresh") else spots,
                routes = if (mode == HuntMode.SOLO || mode == HuntMode.TEAM) mapOf(currentUserId to HuntRoute.LOCATION.name) else emptyMap(),
                difficulty = if (mode == HuntMode.SOLO || mode == HuntMode.TEAM) difficulty.name else "",
            )

            step(R.string.gen_step_saving)
            val tRiddles = System.currentTimeMillis()
            repository.createHunt(newHunt, onLateFailure = { onHuntSaveRefused() })
                .also {
                    val end = System.currentTimeMillis()
                    // Where "Building your hunt" spends its time (no ids, no places).
                    Log.i(TAG, "build: places=${tPlaces - now}ms riddles=${tRiddles - tPlaces}ms save=${end - tRiddles}ms total=${end - now}ms")
                }
                .onSuccess { huntId ->
                    _huntGenerationState.value = HuntGenerationState.Idle
                    if (!area.hazardsChecked) _statusBannerMessage.value = UiText.of(R.string.warn_no_hazard_data)
                    _selectedHuntId.value = huntId
                    onHuntCreated(huntId)
                }
                .onFailure { fail(UiText.of(R.string.error_save_hunt)) }
        }
    }

    /**
     * Ghar Mode: a round of everyday things to find inside your own home. No GPS and no
     * location stored; allowed at any hour (owner, 20 Nov 2026). Rounds past the daily cap
     * can still be played, for 0 points.
     */
    fun startHomeHunt(onHuntCreated: (String) -> Unit) {
        if (_huntGenerationState.value is HuntGenerationState.Generating) return
        val now = System.currentTimeMillis()
        val hunts = (myHuntsState.value as? UiState.Success)?.data.orEmpty()
        val today = CurfewManager.todayDateKey()
        val roundsToday = hunts.count { it.isHome && it.dailyDate == today }
        val scored = homeRoundScores(roundsToday)
        val done = hunts.filter { it.isHome }.flatMap { it.spots }.filter { it.spotCompleted }.map { it.sourceId }.toSet()
        val picks = pickHomeChallenges(HomeRules.stopsPerRound, "$currentUserId:$now", done)
        val seenHome = paheliMemory?.seenHome().orEmpty()
        val riddles = picks.map { com.gullyhunt.play.homeRiddleFor(it.id, "$currentUserId:$now", seenHome) }
        paheliMemory?.markHome(riddles.mapNotNull { it?.first })
        val spots = picks.mapIndexed { i, c ->
            HuntSpot(
                orderIndex = (i + 1).toLong(),
                name = c.en,
                category = SpotCategory.CHALLENGE.name,
                // A fresh paheli for the thing when there is one; the plain "find …" becomes the hint.
                riddleEn = riddles[i]?.second ?: c.en,
                riddleHi = riddles[i]?.first ?: c.hi,
                hintEn = if (riddles[i] != null) "${c.en}. Look around your home; stay away from the stove, sockets and anything high up." else "Look around your home. Stay away from the stove, sockets and anything high up.",
                hintHi = if (riddles[i] != null) "${c.hi}। घर में ध्यान से देखो; चूल्हे, प्लग और ऊँची जगहों से दूर रहो।" else "घर में ध्यान से देखो। चूल्हे, बिजली के प्लग और ऊँची जगहों से दूर रहो।",
                points = HomeRules.stopPoints,
                kind = "CHALLENGE",
                sourceId = c.id,
                verifyLabel = c.verifyLabel,
            )
        }
        val hunt = Hunt(
            creatorUid = currentUserId,
            memberUids = listOf(currentUserId),
            title = "GullyHunt • Ghar",
            mode = HuntMode.HOME.name,
            localityName = "Ghar",
            status = "ACTIVE",
            totalDistanceKm = 0.0,
            spotCount = spots.size.toLong(),
            dailyDate = today,
            spots = spots,
            scored = scored,
        )
        _huntGenerationState.value = HuntGenerationState.Generating(HuntMode.HOME, "", R.string.gen_step_saving)
        viewModelScope.launch {
            repository.createHunt(hunt)
                .onSuccess { id ->
                    _huntGenerationState.value = HuntGenerationState.Idle
                    if (!scored) _statusBannerMessage.value = UiText.of(R.string.home_round_unscored, HomeRules.maxScoredRoundsPerDay)
                    _selectedHuntId.value = id
                    onHuntCreated(id)
                }
                .onFailure { _huntGenerationState.value = HuntGenerationState.Error(UiText.of(R.string.error_save_hunt)) }
        }
    }

    private val _practice = MutableStateFlow<com.gullyhunt.app.ui.screens.PracticeState>(com.gullyhunt.app.ui.screens.PracticeState.Idle)
    val practice: StateFlow<com.gullyhunt.app.ui.screens.PracticeState> = _practice.asStateFlow()

    /** Tutorial practice: "something red", checked by the AI; no points, nothing stored. */
    /** Debug builds only: show the tallest check-in screen (points, new stamp, civic question) to check layouts. */
    fun debugMoment() {
        if (!BuildConfig.DEBUG) return
        _checkinMoment.value = CheckinMoment(
            huntId = "debug", spotIndex = 0, category = SpotType.BUS_STOP.name, sourceId = "",
            // Ghar-style photo check-in (share card + consent) with a new stamp: the tallest case.
            civic = null, photo = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888), points = 150,
            home = true, newStamp = com.gullyhunt.play.Stamp.BUS_STOP,
        )
    }

    fun resetPractice() { _practice.value = com.gullyhunt.app.ui.screens.PracticeState.Idle }

    fun checkPractice(bitmap: Bitmap, english: Boolean) {
        _practice.value = com.gullyhunt.app.ui.screens.PracticeState.Checking
        viewModelScope.launch {
            // Practice is a colour find: the phone can judge it alone; the AI adds kind words.
            val local = localVerifier?.check(bitmap, "red_object")?.verdict ?: LocalVerdict.UNSURE
            val r = if (local == LocalVerdict.MATCH || local == LocalVerdict.UNSURE)
                aiRepository.verifyCheckInPhoto(bitmap, "something red (any red object)", isChallenge = true, indoor = true).getOrNull() else null
            val ok = when (decide(local, r?.verified)) {
                Decision.ACCEPT_AI, Decision.ACCEPT_LOCAL -> true
                else -> false
            }
            _practice.value = com.gullyhunt.app.ui.screens.PracticeState.Result(ok, r?.let { if (english) it.feedbackEn else it.feedbackHi }.orEmpty())
        }
    }

    fun joinHuntByCode(code: String, onJoined: (String) -> Unit) {
        _curfewStatus.value = CurfewManager.checkCurfewStatus()
        viewModelScope.launch {
            val result = repository.joinHuntByCode(code)
            result.onSuccess { huntId ->
                _selectedHuntId.value = huntId
                _statusBannerMessage.value = UiText.success(R.string.msg_joined)
                onJoined(huntId)
            }.onFailure { e ->
                _statusBannerMessage.value = UiText.failure(
                    if (e is com.gullyhunt.app.data.repository.HuntExpiredException) R.string.msg_hunt_expired else R.string.msg_join_failed,
                )
            }
        }
    }

    /**
     * Aas Pass: the same hunt played from home, at any hour (no outdoor travel). Uses the
     * player's location even if it's only approximate; without one (or if the area has no
     * places) every stop is a generic "what kind of place?" riddle (owner, 20 Nov 2026).
     */
    private fun startAasPassHunt(mode: HuntMode, difficulty: HuntDifficulty, crew: Crew?, onHuntCreated: (String) -> Unit) {
        if (_huntGenerationState.value is HuntGenerationState.Generating) return
        val now = System.currentTimeMillis()
        val loc = _explorerLocation.value
        val fail = { text: UiText -> _huntGenerationState.value = HuntGenerationState.Error(text) }
        viewModelScope.launch {
            val step = { res: Int -> _huntGenerationState.value = HuntGenerationState.Generating(mode, loc.localityName, res) }
            step(R.string.gen_step_places)
            prefetchJob?.join() // a prefetch already on its way: use it (cache), don't fetch twice
            val origin = loc.takeIf { it.isKnown }?.let { LatLng(it.latitude, it.longitude) }
            val area = origin?.let { spotRepository.fetchArea(it, areaRadiusFor(difficulty), enoughSpotsFor(difficulty)).getOrNull() }
            val seed = "$currentUserId:$now:aas"
            val (visited, done) = pastStops()
            val result = if (origin != null && area != null) generateHunt(
                HuntRequest(
                    origin = origin,
                    difficulty = difficulty.engine,
                    mode = if (mode == HuntMode.TEAM) EngineHuntMode.TEAM else EngineHuntMode.SOLO,
                    spots = area.spots,
                    hazards = area.hazards,
                    // Same history as the Location route, so the next Aas Pass hunt brings new
                    // places instead of the ones just solved (tester report, 30 Nov 2026).
                    visitedSpotIds = visited,
                    doneChallengeIds = done,
                    nowMillis = now,
                    tzOffsetMinutes = CurfewManager.tzOffsetMinutes(now),
                    enforceCurfew = false,
                    seed = seed,
                )
            ).takeIf { r -> r.ok && r.stops.any { it is com.gullyhunt.engine.HuntStop.SpotStop } } else null

            step(R.string.gen_step_riddles)
            val tPlaces = System.currentTimeMillis()
            val spots = if (result != null) {
                val planned = planStops(result, difficulty.engine)
                val clues = aiRepository.writeClues(planned, "${result.seedUsed}:$currentUserId")
                planned.map { p ->
                    val clue = clues.getValue(p.order)
                    HuntSpot(
                        orderIndex = p.order.toLong(), name = p.name, category = SpotCategory.of(p.type).name,
                        latitude = p.lat, longitude = p.lng,
                        riddleEn = clue.riddleEn, riddleHi = clue.riddleHi, hintEn = clue.hintEn, hintHi = clue.hintHi,
                        points = p.points, kind = p.kind.name, sourceId = p.sourceId, verifyLabel = p.verifyLabel,
                    ).withAasPass(aasPassStage(p, area!!.spots, "${result.seedUsed}:${p.order}", difficulty.engine))
                }
            } else {
                // No location: generic riddles only, nothing to visit.
                (1..com.gullyhunt.engine.preset(difficulty.engine).stops).map { i ->
                    val stage = genericStage("$seed:$i")
                    HuntSpot(
                        orderIndex = i.toLong(), name = stage.answer, category = SpotCategory.OTHER.name,
                        riddleEn = stage.riddleEn, riddleHi = stage.riddleHi, points = com.gullyhunt.play.spotPointsFor(difficulty.engine), kind = "QUIZ",
                        sourceId = "aas:$i",
                    ).withAasPass(stage)
                }
            }
            val team = mode == HuntMode.TEAM
            val members = (listOf(currentUserId) + (crew?.memberUids.orEmpty().takeIf { team } ?: emptyList())).distinct().take(20)
            val newHunt = Hunt(
                creatorUid = currentUserId,
                memberUids = members,
                title = "GullyHunt • Aas Pass • ${loc.localityName.ifBlank { loc.district.ifBlank { "Khoj" } }}".take(100),
                mode = mode.name,
                localityName = loc.localityName.ifBlank { loc.district }.ifBlank { "Khoj" }.padEnd(2, '.'),
                joinCode = if (team) generateJoinCode() else "",
                openToJoin = team,
                status = "ACTIVE",
                totalDistanceKm = (result?.totalMeters?.toDouble() ?: 500.0).coerceAtLeast(500.0) / 1000.0,
                startLat = result?.start?.lat ?: 0.0,
                startLng = result?.start?.lng ?: 0.0,
                spotCount = spots.size.toLong(),
                spots = freshenGeneric(spots, "$seed:fresh"),
                routes = mapOf(currentUserId to HuntRoute.AAS_PASS.name),
                difficulty = difficulty.name,
            )
            step(R.string.gen_step_saving)
            val tRiddles = System.currentTimeMillis()
            repository.createHunt(newHunt, onLateFailure = { onHuntSaveRefused() })
                .also {
                    val end = System.currentTimeMillis()
                    // Where "Building your hunt" spends its time (no ids, no places).
                    Log.i(TAG, "build: places=${tPlaces - now}ms riddles=${tRiddles - tPlaces}ms save=${end - tRiddles}ms total=${end - now}ms")
                }
                .onSuccess { huntId ->
                    _huntGenerationState.value = HuntGenerationState.Idle
                    _statusBannerMessage.value = UiText.success(R.string.msg_hunt_ready)
                    _selectedHuntId.value = huntId
                    onHuntCreated(huntId)
                }
                .onFailure { fail(UiText.of(R.string.error_save_hunt)) }
        }
    }

    /**
     * The player stood at this place and passed the photo check, so their flag goes up there too
     * (same land rules as the Empire screen: never on closed places, not through a 4 h shield,
     * not at night). Online only; a refusal is silent, the check-in already counted.
     */
    private fun raiseFlagFromHunt(hunt: Hunt, spot: HuntSpot, district: String) {
        val repo = empire ?: return
        if (hunt.mode != HuntMode.SOLO.name && hunt.mode != HuntMode.TEAM.name) return
        val type = SpotType.entries.firstOrNull { it.name == spot.category }
        if (!com.gullyhunt.play.huntCheckinRaisesFlag(type, spot.isChallenge, hunt.routeOf(currentUserId)) || type == null) return
        if (spot.sourceId.isBlank() || !isOnline.value) return
        viewModelScope.launch {
            val tag = repo.ensureTag().getOrNull() ?: return@launch
            val place = com.gullyhunt.engine.Spot(spot.sourceId, spot.name, type, com.gullyhunt.engine.SpotSource.OSM, com.gullyhunt.engine.SpotStatus.VERIFIED, spot.latitude, spot.longitude)
            val land = com.gullyhunt.play.EmpireLand(place, com.gullyhunt.play.landIdFor(place), closed = false, meters = 0)
            val existing = repo.getLand(land.landId).getOrElse { return@launch }
            val now = System.currentTimeMillis()
            if (com.gullyhunt.play.claimBlock(land, existing?.state, tag, now, CurfewManager.isCurfewNow(now)) != null) return@launch
            repo.claim(land, tag, com.gullyhunt.play.colorForTag(tag), existing, district, com.gullyhunt.play.empireDayKey(now),
                com.gullyhunt.play.empireDifficultyOf(hunt.engineDifficulty))
                .onSuccess { _statusBannerMessage.value = UiText.success(R.string.hunt_flag_raised) }
        }
    }

    /**
     * Places and challenges this player already completed, on either route (place ids; Aas
     * Pass generic stops have "aas:" ids that never match a place). The engine skips them while
     * enough new places are left, and only then lets old ones back in.
     */
    private fun pastStops(): Pair<Set<String>, Set<String>> {
        val past = (myHuntsState.value as? UiState.Success)?.data.orEmpty().flatMap { it.spots }
            .filter { it.spotCompleted && it.sourceId.isNotBlank() }
        // Plus the private history: hunts are deleted when their game time ends.
        val (histSpots, histChallenges) = placeHistory.value ?: (emptyList<String>() to emptyList())
        return (past.filter { !it.isChallenge }.map { it.sourceId } + histSpots).toSet() to
            (past.filter { it.isChallenge }.map { it.sourceId } + histChallenges).toSet()
    }

    /**
     * Aas Pass stops that aren't about a real stop (generic "what kind of place?") become fresh
     * paheliyan from the theme packs (owner, 21 Nov 2026): never one this player has seen while
     * unseen ones are left. Location players still get the place riddle.
     */
    private fun freshenGeneric(spots: List<HuntSpot>, seed: String): List<HuntSpot> {
        val generic = spots.indices.filter { spots[it].aasKind == com.gullyhunt.play.AasPassKind.TYPE.name && spots[it].aasRiddleHi.isNotBlank() }
        if (generic.isEmpty()) return spots
        val fresh = com.gullyhunt.play.pickFresh(generic.size, seed, paheliMemory?.seenIds().orEmpty())
        val byIndex = generic.zip(fresh).toMap()
        return spots.mapIndexed { i, s -> byIndex[i]?.let { p -> s.withAasPass(com.gullyhunt.play.paheliStage(p, "$seed:$i")) } ?: s }
    }

    /** About 2 × the stops: with that many places from fast sources, a slow Overpass isn't awaited long. */
    private fun enoughSpotsFor(d: HuntDifficulty): Int = com.gullyhunt.engine.preset(d.engine).stops * 2

    /** The server refused a new hunt after it had already opened from the phone's copy. */
    private fun onHuntSaveRefused() {
        _selectedHuntId.value = null
        _statusBannerMessage.value = UiText.failure(R.string.error_save_hunt)
    }

    /** Places are fetched once around the player; Expand looks farther (8 km). */
    private fun areaRadiusFor(d: HuntDifficulty): Int =
        maxOf(com.gullyhunt.spots.OsmConfig.defaultRadiusMeters, com.gullyhunt.engine.preset(d.engine).radiusMeters)

    /**
     * Time-bound games (owner, 30 Nov 2026): once a hunt's game time is over nothing more can be
     * played on it (the rules refuse it too). Tells the player why.
     */
    private fun timeIsUp(hunt: Hunt): Boolean {
        if (!hunt.isExpired()) return false
        _statusBannerMessage.value = UiText.failure(R.string.msg_hunt_expired)
        return true
    }

    /** A team member (or an old-hunt player) picks their own route, once. */
    fun chooseRoute(hunt: Hunt, route: HuntRoute) {
        if (timeIsUp(hunt)) return
        viewModelScope.launch {
            repository.setMyRoute(hunt, route)
                .onSuccess { _statusBannerMessage.value = UiText.success(R.string.msg_route_saved) }
                .onFailure { _statusBannerMessage.value = UiText.failure(R.string.error_save_progress) }
        }
    }

    /**
     * Aas Pass answer. Right: the stop is done for the team, like a check-in. Wrong: one wrong
     * choice goes and the stop is worth what one more hint costs (same rule as hints).
     */
    fun answerAasPass(hunt: Hunt, spotIndex: Int, picked: String) {
        if (timeIsUp(hunt)) return
        val spot = hunt.spots.getOrNull(spotIndex) ?: return
        val stage = spot.aasStage() ?: return
        if (spot.spotCompleted) return
        if (!aasPassCorrect(stage, picked)) {
            viewModelScope.launch {
                repository.unlockSpotHint(hunt, spotIndex)
                    .onSuccess { level ->
                        _hintMoment.value = com.gullyhunt.app.ui.components.HintMoment(
                            id = System.nanoTime(), level = level,
                            cost = com.gullyhunt.play.PlayRules.hintCosts.getOrElse(level - 1) { 0L }, wrong = true,
                        )
                    }
                    .onFailure { e -> _statusBannerMessage.value = UiText.Failure(UiText.of(saveFailedText(e, R.string.aas_wrong_not_saved))) }
            }
            return
        }
        viewModelScope.launch {
            repository.completeSpotCheckIn(hunt, spotIndex, AAS_PASS_DONE)
                .onSuccess { awarded ->
                    _checkinMoment.value = CheckinMoment(
                        huntId = hunt.id, spotIndex = spotIndex, category = spot.category, sourceId = spot.sourceId,
                        civic = null, photo = null, points = awarded,
                    )
                }
                .onFailure { e -> _statusBannerMessage.value = UiText.Failure(UiText.of(saveFailedText(e, R.string.aas_save_failed))) }
        }
    }

    /** The server refusing a save (rules) reads differently from a network problem. */
    private fun saveFailedText(e: Throwable, otherwise: Int): Int = when {
        generateSequence(e) { it.cause }.any {
            it is com.google.firebase.firestore.FirebaseFirestoreException &&
                it.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        } -> R.string.save_denied
        !isOnline.value -> R.string.save_offline
        else -> otherwise
    }

    fun unlockHint(hunt: Hunt, spotIndex: Int) {
        if (timeIsUp(hunt)) return
        viewModelScope.launch {
            val result = repository.unlockSpotHint(hunt, spotIndex)
            result.onSuccess { level ->
                _hintMoment.value = com.gullyhunt.app.ui.components.HintMoment(
                    id = System.nanoTime(),
                    level = level,
                    cost = com.gullyhunt.play.PlayRules.hintCosts.getOrElse(level - 1) { 0L },
                )
            }.onFailure { e ->
                _statusBannerMessage.value = UiText.of(saveFailedText(e, R.string.msg_hint_failed))
            }
        }
    }

    /**
     * Checks the rules again here (not only in the UI): curfew, and for real spots the 100 m
     * geofence with a good GPS fix. The photo itself is never stored.
     */
    fun verifyCheckInPhoto(hunt: Hunt, spotIndex: Int, bitmap: Bitmap, fix: ExplorerLocation?) {
        if (timeIsUp(hunt)) return
        _curfewStatus.value = CurfewManager.checkCurfewStatus()
        val spot = hunt.spots.getOrNull(spotIndex) ?: return

        val block = checkinBlock(
            player = fix?.takeIf { it.isKnown }?.let { LatLng(it.latitude, it.longitude) },
            accuracyMeters = fix?.accuracyMeters,
            target = if (spot.isChallenge) null else LatLng(spot.latitude, spot.longitude),
            // Ghar Mode is indoors: the 19:00–06:00 outdoor rule doesn't apply (owner, 20 Nov 2026).
            curfew = !hunt.isHome && CurfewManager.isCurfewNow(),
            mockLocation = fix?.isMock == true,
        )
        if (block != null) {
            _photoCheckInState.value = PhotoCheckInState.Error(checkinBlockText(block))
            return
        }

        viewModelScope.launch {
            // No internet: the geofence passed just now, so keep the photo (app-private) and
            // let the AI check it when the phone is back online.
            if (!(onlineNow?.invoke() ?: isOnline.value) && pendingStore != null) {
                pendingStore.add(hunt.id, spotIndex, bitmap, lat = fix?.latitude, lng = fix?.longitude, accuracy = fix?.accuracyMeters, mock = fix?.isMock == true)
                _photoCheckInState.value = PhotoCheckInState.Queued(offline = true)
                return@launch
            }
            _photoCheckInState.value = PhotoCheckInState.Verifying
            // Layer 1, on the phone: bad frames, re-used photos, colour finds, labels.
            val local = localVerifier?.check(bitmap, spot.verifyLabel)
            if (local?.duplicate == true) {
                _photoCheckInState.value = PhotoCheckInState.Error(UiText.of(R.string.verify_duplicate))
                return@launch
            }
            if (local?.verdict == LocalVerdict.BAD_PHOTO || local?.verdict == LocalVerdict.MISMATCH) {
                _photoCheckInState.value = PhotoCheckInState.Error(
                    UiText.of(if (local.verdict == LocalVerdict.BAD_PHOTO) R.string.verify_bad_photo else R.string.verify_mismatch)
                )
                return@launch
            }
            // v2 hunts: a real place on the Location route is decided by our server (owner, 2 Dec 2026).
            val viaServer = serverCheckin?.enabled == true && hunt.serverChecksPlaces() && !spot.isChallenge && !hunt.isHome
            if (viaServer && fix != null && fix.isKnown) {
                serverPlaceCheckin(hunt, spotIndex, spot, bitmap, fix, local)
                return@launch
            }
            // Layer 2, the AI decides when it answers. Never accepted blindly (no test-build shortcut).
            val ai = aiRepository.verifyCheckInPhoto(bitmap, expectedFor(spot), spot.isChallenge, indoor = hunt.isHome).getOrNull()
            val verification = when (decide(local?.verdict ?: LocalVerdict.UNSURE, ai?.verified)) {
                Decision.ACCEPT_AI -> ai!!
                Decision.ACCEPT_LOCAL -> PhotoVerificationResult(true, 0, LOCAL_NOTE.substringAfter(" / "), LOCAL_NOTE.substringBefore(" / "))
                Decision.REJECT -> {
                    _photoCheckInState.value = PhotoCheckInState.Rejected(ai ?: PhotoVerificationResult(false, 0, "", ""))
                    return@launch
                }
                Decision.QUEUE -> {
                    // AI unavailable and the phone isn't sure: keep the photo (app-private) and
                    // let the AI decide later. Never a free pass.
                    if (pendingStore != null) {
                        pendingStore.add(hunt.id, spotIndex, bitmap, lat = fix?.latitude, lng = fix?.longitude, accuracy = fix?.accuracyMeters, mock = fix?.isMock == true)
                        _photoCheckInState.value = PhotoCheckInState.Queued(offline = false)
                    } else {
                        _photoCheckInState.value = PhotoCheckInState.Error(UiText.of(R.string.error_verify_failed))
                    }
                    return@launch
                }
            }
            local?.let { localVerifier?.remember(it.hash) }
            val feedback = "${verification.feedbackHi} / ${verification.feedbackEn}" +
                if (verification.confidence > 0) " (${verification.confidence}%)" else ""
            val stampsBefore = com.gullyhunt.app.ui.components.collectedStamps((myHuntsState.value as? UiState.Success)?.data.orEmpty())
            val stopStamp = com.gullyhunt.play.Stamp.forStop(SpotType.entries.firstOrNull { it.name == spot.category }, spot.isChallenge, hunt.isHome)
            repository.completeSpotCheckIn(hunt, spotIndex, feedback)
                .onSuccess { awarded ->
                    _photoCheckInState.value = PhotoCheckInState.Verified(verification, awarded)
                    raiseFlagFromHunt(hunt, spot, fix?.district ?: _explorerLocation.value.district)
                    _checkinMoment.value = CheckinMoment(
                        huntId = hunt.id,
                        spotIndex = spotIndex,
                        category = spot.category,
                        sourceId = spot.sourceId,
                        civic = civicCheckFor(SpotType.entries.firstOrNull { it.name == spot.category }.takeIf { !spot.isChallenge }),
                        photo = bitmap,
                        points = awarded,
                        home = hunt.isHome,
                        newStamp = com.gullyhunt.play.newStamp(stampsBefore, stopStamp),
                    )
                }
                .onFailure { e -> _photoCheckInState.value = PhotoCheckInState.Error(UiText.of(saveFailedText(e, R.string.error_save_progress))) }
        }
    }

    /** Layer 2 for v2 place stops: the server checks rules + photo and writes the stop itself. */
    private suspend fun serverPlaceCheckin(
        hunt: Hunt, spotIndex: Int, spot: HuntSpot, bitmap: Bitmap, fix: ExplorerLocation,
        local: com.gullyhunt.app.core.LocalVerifier.Result?,
    ) {
        val stampsBefore = com.gullyhunt.app.ui.components.collectedStamps((myHuntsState.value as? UiState.Success)?.data.orEmpty())
        val r = runCatching {
            serverCheckin!!.check(hunt.id, spotIndex, fix.latitude, fix.longitude, fix.accuracyMeters ?: 999.0, fix.isMock, System.currentTimeMillis(), bitmap)
        }.getOrNull()
        if (r == null) {
            // Server unreachable: keep the photo and where it was taken; it's checked once it answers.
            pendingStore?.add(hunt.id, spotIndex, bitmap, lat = fix.latitude, lng = fix.longitude, accuracy = fix.accuracyMeters, mock = fix.isMock)
            _photoCheckInState.value = if (pendingStore != null) PhotoCheckInState.Queued(offline = false) else PhotoCheckInState.Error(UiText.of(R.string.error_verify_failed))
            return
        }
        if (!r.verified) {
            _photoCheckInState.value = when (r.why) {
                "", "photo" -> PhotoCheckInState.Rejected(PhotoVerificationResult(false, r.confidence, r.feedbackEn, r.feedbackHi))
                "too_far" -> PhotoCheckInState.Error(checkinBlockText(CheckinBlock.TOO_FAR))
                "gps_inaccurate" -> PhotoCheckInState.Error(checkinBlockText(CheckinBlock.GPS_INACCURATE))
                "mock" -> PhotoCheckInState.Error(checkinBlockText(CheckinBlock.MOCK_LOCATION))
                "curfew" -> PhotoCheckInState.Error(checkinBlockText(CheckinBlock.CURFEW))
                "ended" -> PhotoCheckInState.Error(UiText.of(R.string.msg_hunt_expired))
                else -> PhotoCheckInState.Error(UiText.of(R.string.error_verify_failed))
            }
            return
        }
        local?.let { localVerifier?.remember(it.hash) }
        val verification = PhotoVerificationResult(true, r.confidence, r.feedbackEn, r.feedbackHi)
        val stopStamp = com.gullyhunt.play.Stamp.forStop(SpotType.entries.firstOrNull { it.name == spot.category }, false, false)
        _photoCheckInState.value = PhotoCheckInState.Verified(verification, r.points)
        raiseFlagFromHunt(hunt, spot, fix.district.ifBlank { _explorerLocation.value.district })
        _checkinMoment.value = CheckinMoment(
            huntId = hunt.id, spotIndex = spotIndex, category = spot.category, sourceId = spot.sourceId,
            civic = civicCheckFor(SpotType.entries.firstOrNull { it.name == spot.category }),
            photo = bitmap, points = r.points, home = false,
            newStamp = com.gullyhunt.play.newStamp(stampsBefore, stopStamp),
        )
    }

    fun reportCheckinProblem(text: UiText) {
        _photoCheckInState.value = PhotoCheckInState.Error(text)
    }

    // ---- Older hunts: pages from the server (owner, 30 Nov 2026) ------------------------------
    private val _olderHunts = MutableStateFlow<List<Hunt>>(emptyList())
    val olderHunts: StateFlow<List<Hunt>> = _olderHunts.asStateFlow()
    private val _huntsLoading = MutableStateFlow(false)
    val huntsLoading: StateFlow<Boolean> = _huntsLoading.asStateFlow()
    private val _huntsEnd = MutableStateFlow(false)
    /** True once the server has no older hunts. */
    val huntsEnd: StateFlow<Boolean> = _huntsEnd.asStateFlow()

    /** The next page of the player's hunts, older than the last one shown. */
    fun loadMoreHunts() {
        if (_huntsLoading.value || _huntsEnd.value) return
        val recent = (myHuntsState.value as? UiState.Success)?.data ?: return
        // Fewer than the live window: that's every hunt, nothing older on the server.
        if (recent.size < GullyHuntRepository.RECENT_HUNTS && _olderHunts.value.isEmpty()) { _huntsEnd.value = true; return }
        val after = (recent + _olderHunts.value).lastOrNull()?.createdAt ?: return
        _huntsLoading.value = true
        viewModelScope.launch {
            repository.myHuntsPage(currentUserId, after)
                .onSuccess { page ->
                    _olderHunts.value = (_olderHunts.value + page).distinctBy { it.id }
                    if (page.size < GullyHuntRepository.HUNTS_PAGE) _huntsEnd.value = true
                }
                .onFailure { _statusBannerMessage.value = UiText.failure(R.string.msg_load_failed) }
            _huntsLoading.value = false
        }
    }

    fun deleteHunt(huntId: String) {
        viewModelScope.launch {
            val result = repository.deleteHunt(huntId)
            result.onSuccess {
                _olderHunts.value = _olderHunts.value.filterNot { it.id == huntId }
                if (_selectedHuntId.value == huntId) {
                    _selectedHuntId.value = null
                }
                _statusBannerMessage.value = UiText.success(R.string.msg_hunt_deleted)
            }.onFailure {
                _statusBannerMessage.value = UiText.failure(R.string.msg_hunt_delete_failed)
            }
        }
    }

    private fun checkinBlockText(block: CheckinBlock): UiText = when (block) {
        CheckinBlock.CURFEW -> UiText.of(R.string.curfew_subtitle)
        CheckinBlock.NO_FIX -> UiText.of(R.string.checkin_no_fix)
        CheckinBlock.GPS_INACCURATE -> UiText.of(R.string.checkin_gps_inaccurate)
        CheckinBlock.TOO_FAR -> UiText.of(R.string.checkin_too_far, Engine.checkinRadiusMeters.toInt())
        CheckinBlock.MOCK_LOCATION -> UiText.of(R.string.checkin_mock_location)
    }

    private fun generateJoinCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = java.security.SecureRandom()
        return (1..6).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }

    private fun unwrapFirestoreOrThrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private companion object {
        const val TAG = "GullyHuntVM"
        /** Warm the free map sources again once the player has moved this far. */
        const val WARM_AGAIN_METERS = 500.0
        /** Ended hunts are deleted this long after their end (unpaid points are claimed first). */
        const val DELETE_GRACE_MS = 24 * 60 * 60_000L
        /** Start fixes worse than this are "approximate location": ask for precise. */
        const val MAX_START_ACCURACY_METERS = 200.0
        const val STOP_TIMEOUT_MS = 5000L
    }
}
