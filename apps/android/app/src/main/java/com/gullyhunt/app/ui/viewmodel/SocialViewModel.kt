package com.gullyhunt.app.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gullyhunt.app.R
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.FaceBlur
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.UiText
import com.gullyhunt.app.data.model.AppEvent
import com.gullyhunt.app.data.model.Crew
import com.gullyhunt.app.data.model.FeedPost
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.LeaderboardEntry
import com.gullyhunt.app.data.model.LeaderboardScope
import com.gullyhunt.app.data.model.LedgerEntry
import com.gullyhunt.app.data.model.ReportReason
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.app.data.repository.Award
import com.gullyhunt.app.data.repository.ContentRepository
import com.gullyhunt.app.data.repository.CrewRepository
import com.gullyhunt.app.data.repository.FeedRepository
import com.gullyhunt.app.data.repository.PointsRepository
import com.gullyhunt.app.data.repository.WriteOutcome
import com.gullyhunt.play.CivicCheck
import com.gullyhunt.play.LedgerIds
import com.gullyhunt.play.LedgerKind
import com.gullyhunt.play.Rewards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface PostDraftState {
    data object Idle : PostDraftState
    data object Preparing : PostDraftState
    data class Ready(val preview: ImageBitmap, val jpeg: ByteArray, val facesBlurred: Int, val category: String) : PostDraftState
    data object Posting : PostDraftState
    data class Posted(val points: Long) : PostDraftState
    data class Error(val message: UiText) : PostDraftState
}

/**
 * Points ledger, feed, crews, events, safety quiz and area leaderboards. Shares the profile,
 * hunts and location flows of [GullyHuntViewModel] instead of opening second listeners.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class SocialViewModel(
    private val uid: String,
    appContext: Context,
    private val points: PointsRepository,
    private val feed: FeedRepository,
    private val crews: CrewRepository,
    private val content: ContentRepository,
    private val profileState: StateFlow<UiState<UserProfile?>>,
    private val huntsState: StateFlow<UiState<List<Hunt>>>,
    location: StateFlow<ExplorerLocation>,
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences("gullyhunt_area", Context.MODE_PRIVATE)

    private val profile: UserProfile? get() = (profileState.value as? UiState.Success)?.data

    // ---- Area (district/state) for area leaderboards and the local feed ----------------------
    data class Area(val district: String, val state: String)

    val area: StateFlow<Area> = location
        .map { loc ->
            if (loc.district.isNotBlank() || loc.state.isNotBlank()) {
                prefs.edit().putString("district", loc.district).putString("state", loc.state).apply()
            }
            Area(prefs.getString("district", "").orEmpty(), prefs.getString("state", "").orEmpty())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Area(prefs.getString("district", "").orEmpty(), prefs.getString("state", "").orEmpty()))

    // ---- Ledger ------------------------------------------------------------------------------
    private val ledgerFlow = points.observeLedger(uid)
        .catch { emit(emptyList<LedgerEntry>() to true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<LedgerEntry>() to true)

    val ledger: StateFlow<List<LedgerEntry>> = ledgerFlow.map { it.first }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Older ledger ids found by a direct check ([PointsRepository.isPaid]), this session. */
    private val knownPaid = MutableStateFlow<Set<String>>(emptySet())

    private val ledgerIds: Set<String> get() = ledgerFlow.value.first.map { it.id }.toSet() + knownPaid.value

    /**
     * Whether award `id` is already paid. The live ledger only holds the newest lines, so an id
     * not seen there is checked on the server once before anything is sent (never paid twice;
     * the rules refuse a repeat anyway). Null = can't tell right now (offline): skip for now.
     */
    private suspend fun alreadyPaid(id: String): Boolean? {
        if (id in ledgerIds) return true
        // Fewer lines than the window = this is the whole ledger, nothing older to check.
        if (ledgerFlow.value.first.size < PointsRepository.RECENT_LEDGER) return false
        val paid = points.isPaid(uid, id) ?: return null
        if (paid) knownPaid.value = knownPaid.value + id
        return paid
    }

    val quizDone: StateFlow<Boolean> = combine(ledger, knownPaid) { list, known ->
        val id = LedgerIds.quiz(SAFETY_QUIZ)
        list.any { it.id == id } || id in known
    }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Days in a row with any points earned (any mode), from the ledger (tester report, 30 Nov 2026). */
    val playStreak: StateFlow<Int> = ledger.map { list ->
        val now = System.currentTimeMillis()
        com.gullyhunt.app.core.PlayStreak.fromTimes(
            list.filter { it.points > 0 }.map { it.createdAt?.toDate()?.time ?: now }, now,
        ) { CurfewManager.tzOffsetMinutes(it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    // ---- Points history: pages from the server -----------------------------------------------
    private val _olderLedger = MutableStateFlow<List<LedgerEntry>>(emptyList())
    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading.asStateFlow()
    private val _historyEnd = MutableStateFlow(false)
    /** True once the server has no older lines. */
    val historyEnd: StateFlow<Boolean> = _historyEnd.asStateFlow()

    /** What the history shows: the live newest lines, then any older pages loaded. */
    val history: StateFlow<List<LedgerEntry>> = combine(ledger, _olderLedger) { live, older ->
        (live + older).distinctBy { it.id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The next page of points history, older than the last line shown. */
    fun loadMoreHistory() {
        if (_historyLoading.value || _historyEnd.value) return
        val shown = history.value
        // Everything still fits in the live window: there is nothing older.
        if (shown.size < PointsRepository.RECENT_LEDGER && _olderLedger.value.isEmpty()) { _historyEnd.value = true; return }
        val after = shown.lastOrNull()?.createdAt ?: return
        _historyLoading.value = true
        viewModelScope.launch {
            points.ledgerPage(uid, after)
                .onSuccess { page ->
                    _olderLedger.value = _olderLedger.value + page
                    if (page.size < PointsRepository.LEDGER_PAGE) _historyEnd.value = true
                }
                .onFailure { _message.value = UiText.failure(R.string.msg_load_failed) }
            _historyLoading.value = false
        }
    }

    // ---- Messages ----------------------------------------------------------------------------
    private val _message = MutableStateFlow<UiText?>(null)
    val message: StateFlow<UiText?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    // ---- Claiming awards (team stops, completion, welcome, post reversals) --------------------
    private val claimMutex = Mutex()
    /** Award ids sent this session (offline they stay queued; never send twice). */
    private val sent = mutableSetOf<String>()
    private val serverLedgerSeen = MutableStateFlow(false)

    // ---- Award moments (kavach + dhol) for awards that have no check-in screen ---------------
    private val awardBaseline = mutableSetOf<String>()
    private var awardBaselineSet = false
    private val celebrated = mutableSetOf<String>()
    private val _awardQueue = MutableStateFlow<List<LedgerEntry>>(emptyList())
    /** New positive ledger lines since the app opened, oldest first. */
    val awardQueue: StateFlow<List<LedgerEntry>> = _awardQueue.asStateFlow()

    /** The check-in screen already celebrated this ledger id; don't show it twice. */
    fun markCelebrated(ledgerId: String) {
        celebrated += ledgerId
        _awardQueue.value = _awardQueue.value.filterNot { it.id == ledgerId }
    }

    fun consumeAward(id: String) {
        celebrated += id
        _awardQueue.value = _awardQueue.value.filterNot { it.id == id }
    }

    private fun trackNewAwards(list: List<LedgerEntry>, fromCache: Boolean) {
        if (!awardBaselineSet) {
            // Lines that already existed when the app opened are old news, including the ones the
            // server sends after the phone's cache (e.g. a win just before the app was closed):
            // the baseline is complete only with the first answer from the server.
            awardBaseline += list.map { it.id }
            if (!fromCache) awardBaselineSet = true
            return
        }
        val now = System.currentTimeMillis()
        val queued = _awardQueue.value.map { it.id }.toSet()
        val fresh = list.filter { e ->
            val at = e.createdAt?.toDate()?.time ?: now
            e.points > 0 && e.id !in awardBaseline && e.id !in celebrated && e.id !in queued &&
                now - at < 120_000 // a line synced late from another phone is not a "moment"
        }
        awardBaseline += list.map { it.id }
        if (fresh.isEmpty()) return
        // Wait a moment first: a stop's points often arrive just before its full check-in screen,
        // which marks them celebrated. Without this pause the small card played its tune too,
        // so the player heard two tunes for one win.
        viewModelScope.launch {
            kotlinx.coroutines.delay(SMALL_AWARD_DELAY_MS)
            val queuedNow = _awardQueue.value.map { it.id }.toSet()
            val show = fresh.filter { it.id !in celebrated && it.id !in queuedNow }
            if (show.isNotEmpty()) _awardQueue.value = _awardQueue.value + show.reversed()
        }
    }

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    init {
        viewModelScope.launch {
            ledgerFlow.collect { (list, fromCache) ->
                if (!fromCache) serverLedgerSeen.value = true
                trackNewAwards(list, fromCache)
            }
        }
        viewModelScope.launch {
            combine(serverLedgerSeen, huntsState, profileState, ledgerFlow, myPostsFlow()) { seen, hunts, prof, _, myPosts ->
                if (!seen) null else Triple(hunts, prof, myPosts)
            }.debounce(400).collect { state ->
                val (hunts, prof, myPosts) = state ?: return@collect
                val p = (prof as? UiState.Success)?.data ?: return@collect
                if (!p.ageVerified) return@collect
                claimOwed((hunts as? UiState.Success)?.data.orEmpty(), p, myPosts)
            }
        }
        // Keep my public leaderboard row equal to my profile (points, level, area).
        viewModelScope.launch {
            combine(profileState, area) { prof, a -> (prof as? UiState.Success)?.data?.let { it to a } }
                .distinctUntilChanged { old, new ->
                    old?.first?.totalPoints == new?.first?.totalPoints && old?.first?.displayName == new?.first?.displayName &&
                        old?.first?.huntsCompleted == new?.first?.huntsCompleted && old?.second == new?.second
                }
                .debounce(1_500)
                .collect { pair ->
                    val (p, a) = pair ?: return@collect
                    if (p.ageVerified) points.syncLeaderboard(uid, p, a.district, a.state)
                }
        }
        viewModelScope.launch { _isAdmin.value = feed.isAdmin(uid) }
        // Long-time players: the quiz line may be older than the live window. Look it up once,
        // so the quiz card doesn't come back.
        viewModelScope.launch {
            serverLedgerSeen.first { it }
            if (LedgerIds.quiz(SAFETY_QUIZ) !in ledgerIds) alreadyPaid(LedgerIds.quiz(SAFETY_QUIZ))
        }
    }

    private fun myPostsFlow() = feed.observeMyPosts(uid).catch { emit(emptyList()) }

    private suspend fun claimOwed(hunts: List<Hunt>, p: UserProfile, myPosts: List<FeedPost>) = claimMutex.withLock {
        val ids = ledgerIds + sent
        val owed = buildList {
            if (LedgerIds.WELCOME !in ids) add(Award(LedgerIds.WELCOME, LedgerKind.WELCOME, Rewards.welcomeBonus))
            addAll(points.owedFromHunts(uid, hunts, ids, p))
        }
        var total = p.totalPoints
        for (a in owed) {
            // Not in the live window: make sure it wasn't paid long ago before sending.
            if (alreadyPaid(a.id) != false) continue
            sent += a.id
            val outcome = points.award(uid, a, total)
            // Refused by the server: the local copy is rolled back, so don't celebrate it.
            if (outcome == WriteOutcome.FAILED) { consumeAward(a.id); continue }
            total += a.points
            if (a.kind == LedgerKind.WELCOME) _message.value = UiText.success(R.string.msg_welcome_bonus, a.points)
        }
        // Admin removed one of my scored posts: give its points back (once).
        for (post in myPosts.filter { it.status == "REMOVED" && it.scoredLedgerId.isNotBlank() }) {
            val rev = LedgerIds.postReversal(post.id)
            if (rev in ids || alreadyPaid(rev) != false) continue
            sent += rev
            feed.reverseRemovedPost(post, uid, p.copy(totalPoints = total), ledgerIds)
        }
    }

    // ---- Safety quiz ---------------------------------------------------------------------------
    fun completeSafetyQuiz() {
        val p = profile ?: return
        val id = LedgerIds.quiz(SAFETY_QUIZ)
        if (id in ledgerIds || id in sent) return
        viewModelScope.launch {
            if (alreadyPaid(id) != false) return@launch
            if (id in sent) return@launch
            sent += id
            val outcome = points.award(uid, Award(id, LedgerKind.QUIZ, Rewards.safetyQuizPoints, ref = SAFETY_QUIZ), p.totalPoints)
            _message.value = if (outcome == WriteOutcome.FAILED) UiText.failure(R.string.msg_points_failed)
            else UiText.success(R.string.msg_quiz_points, Rewards.safetyQuizPoints)
        }
    }

    // ---- Leaderboard ---------------------------------------------------------------------------
    private val _scope = MutableStateFlow(LeaderboardScope.INDIA)
    val scope: StateFlow<LeaderboardScope> = _scope.asStateFlow()
    fun setScope(s: LeaderboardScope) { _scope.value = s }

    val leaderboard: StateFlow<UiState<List<LeaderboardEntry>>> = combine(_scope, area) { s, a -> s to a }
        .flatMapLatest { (s, a) ->
            val value = when (s) {
                LeaderboardScope.DISTRICT -> a.district
                LeaderboardScope.STATE -> a.state
                LeaderboardScope.INDIA -> "-"
            }
            if (value.isBlank()) flowOf(UiState.Success(emptyList()))
            else points.observeLeaderboard(s, value)
                .map<List<LeaderboardEntry>, UiState<List<LeaderboardEntry>>> { UiState.Success(it) }
                .catch { emit(UiState.Error(it.message ?: "leaderboard")) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    /**
     * My rank in the scope on screen (for the "you" row under the top 10), counted on the
     * server; refreshed when the scope, area or my points change.
     */
    val scopeRank: StateFlow<Long?> = combine(_scope, area, profileState) { s, a, prof ->
        Triple(s, a, (prof as? UiState.Success)?.data?.totalPoints)
    }.distinctUntilChanged().mapLatest { (s, a, pts) ->
        if (pts == null) return@mapLatest null
        val value = when (s) {
            LeaderboardScope.DISTRICT -> a.district
            LeaderboardScope.STATE -> a.state
            LeaderboardScope.INDIA -> "-"
        }
        if (value.isBlank()) null else points.rankIn(s, value, pts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _indiaRank = MutableStateFlow<Long?>(null)
    val indiaRank: StateFlow<Long?> = _indiaRank.asStateFlow()
    fun refreshRank() {
        val p = profile ?: return
        viewModelScope.launch { _indiaRank.value = points.indiaRank(p.totalPoints) }
    }

    // ---- Feed ----------------------------------------------------------------------------------
    private val _feedLocal = MutableStateFlow(false)
    val feedLocal: StateFlow<Boolean> = _feedLocal.asStateFlow()
    fun setFeedLocal(local: Boolean) {
        if (_feedLocal.value != local) resetOlderFeed(if (local) area.value.district else "")
        _feedLocal.value = local
    }

    private fun resetOlderFeed(district: String) {
        olderFor = district; _olderPosts.value = emptyList(); _feedEnd.value = false
    }

    val feedPosts: StateFlow<UiState<List<FeedPost>>> = combine(_feedLocal, area) { local, a -> if (local) a.district else "" }
        .distinctUntilChanged()
        .flatMapLatest { district ->
            feed.observeFeed(district)
                .map<List<FeedPost>, UiState<List<FeedPost>>> { UiState.Success(it) }
                .catch { emit(UiState.Error(it.message ?: "feed")) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    // ---- Older feed pages (owner, 30 Nov 2026) --------------------------------------------------
    private val _olderPosts = MutableStateFlow<List<FeedPost>>(emptyList())
    val olderPosts: StateFlow<List<FeedPost>> = _olderPosts.asStateFlow()
    private val _feedLoading = MutableStateFlow(false)
    val feedLoading: StateFlow<Boolean> = _feedLoading.asStateFlow()
    private val _feedEnd = MutableStateFlow(false)
    val feedEnd: StateFlow<Boolean> = _feedEnd.asStateFlow()
    private var olderFor: String? = null

    /** The next page of posts, older than the last one shown (same All India / district filter). */
    fun loadMoreFeed() {
        if (_feedLoading.value || _feedEnd.value) return
        val district = if (_feedLocal.value) area.value.district else ""
        if (olderFor != district) resetOlderFeed(district)
        val live = (feedPosts.value as? UiState.Success)?.data ?: return
        if (live.size < FeedRepository.FEED_SIZE && _olderPosts.value.isEmpty()) { _feedEnd.value = true; return }
        val after = (live + _olderPosts.value).lastOrNull()?.createdAt ?: return
        _feedLoading.value = true
        viewModelScope.launch {
            feed.feedPage(district, after)
                .onSuccess { page ->
                    if (olderFor == district) {
                        _olderPosts.value = (_olderPosts.value + page).distinctBy { it.id }
                        if (page.size < FeedRepository.FEED_SIZE) _feedEnd.value = true
                    }
                }
                .onFailure { _message.value = UiText.failure(R.string.msg_load_failed) }
            _feedLoading.value = false
        }
    }

    val myPosts: StateFlow<List<FeedPost>> = myPostsFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val images = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 40
    }

    suspend fun image(postId: String): ImageBitmap? {
        synchronized(images) { images[postId] }?.let { return it }
        val bytes = feed.loadImage(postId) ?: return null
        val bmp = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() } ?: return null
        synchronized(images) { images[postId] = bmp }
        return bmp
    }

    suspend fun likedByMe(postId: String): Boolean = feed.isLikedByMe(postId, uid)

    fun setLiked(post: FeedPost, liked: Boolean) {
        if (post.authorUid == uid) return
        viewModelScope.launch { feed.setLiked(post.id, uid, liked) }
    }

    fun report(post: FeedPost, reason: ReportReason) {
        viewModelScope.launch {
            _message.value = feed.report(post.id, uid, reason).fold(
                { UiText.success(R.string.msg_reported) }, { UiText.failure(R.string.msg_report_failed) },
            )
        }
    }

    fun deleteMyPost(post: FeedPost) {
        val p = profile ?: return
        viewModelScope.launch {
            // An old post's reversal line may be older than the live window: look it up first,
            // or the delete would try to take the points back twice (and be refused).
            if (post.scoredLedgerId.isNotBlank()) alreadyPaid(LedgerIds.postReversal(post.id))
            val outcome = feed.deleteMyPost(post, uid, p, ledgerIds)
            _message.value = if (outcome == WriteOutcome.FAILED) UiText.failure(R.string.msg_delete_post_failed) else UiText.success(R.string.msg_post_deleted)
        }
    }

    fun adminSetStatus(post: FeedPost, status: String) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            _message.value = if (feed.setStatusAsAdmin(post.id, status) == WriteOutcome.FAILED) UiText.failure(R.string.msg_update_failed)
            else UiText.success(R.string.msg_updated)
        }
    }

    // ---- Posting a check-in photo ---------------------------------------------------------------
    private val _postDraft = MutableStateFlow<PostDraftState>(PostDraftState.Idle)
    val postDraft: StateFlow<PostDraftState> = _postDraft.asStateFlow()

    fun preparePost(photo: Bitmap, category: String) {
        _postDraft.value = PostDraftState.Preparing
        viewModelScope.launch {
            _postDraft.value = FaceBlur.prepareForFeed(photo).fold(
                { PostDraftState.Ready(it.bitmap.asImageBitmap(), it.jpeg, it.facesBlurred, category) },
                { PostDraftState.Error(UiText.of(R.string.post_prepare_failed)) },
            )
        }
    }

    fun publish(caption: String, official: Boolean = false, home: Boolean = false) {
        val draft = _postDraft.value as? PostDraftState.Ready ?: return
        val p = profile ?: return
        val a = area.value
        if (official && !_isAdmin.value) return
        _postDraft.value = PostDraftState.Posting
        viewModelScope.launch {
            _postDraft.value = feed.createPost(uid, p, draft.jpeg, caption, draft.category, a.district, a.state, ledgerIds + sent, official, home)
                .fold({ PostDraftState.Posted(it) }, { PostDraftState.Error(UiText.of(R.string.post_failed)) })
        }
    }

    fun resetDraft() { _postDraft.value = PostDraftState.Idle }

    // ---- Feedback (owner, 1 Dec 2026) -------------------------------------------------------------
    private var lastFeedbackAt = 0L

    /**
     * Sends the feedback sheet. `onSent(true)` when it went (or waits offline in the queue).
     * One per minute from this phone, so a double tap or a stuck button can't spam the team.
     */
    fun sendFeedback(rating: Int, category: String, message: String, lang: String, onSent: (Boolean) -> Unit) {
        val now = System.currentTimeMillis()
        if (!com.gullyhunt.play.FeedbackRules.validRating(rating)) return
        if (now - lastFeedbackAt < 60_000L) { _message.value = UiText.failure(R.string.feedback_too_soon); return }
        lastFeedbackAt = now
        viewModelScope.launch {
            val outcome = content.sendFeedback(uid, rating, category, message, com.gullyhunt.app.BuildConfig.VERSION_NAME, lang)
            val ok = outcome != WriteOutcome.FAILED
            if (!ok) lastFeedbackAt = 0L
            _message.value = when (outcome) {
                WriteOutcome.SYNCED -> UiText.success(R.string.feedback_thanks)
                WriteOutcome.PENDING -> UiText.success(R.string.feedback_queued)
                WriteOutcome.FAILED -> UiText.failure(R.string.feedback_failed)
            }
            onSent(ok)
        }
    }

    // ---- Civic check -----------------------------------------------------------------------------
    fun submitCivic(huntId: String, stopIndex: Int, placeId: String, check: CivicCheck, ok: Boolean, toldSomeone: Boolean?) {
        val id = LedgerIds.civic(huntId, stopIndex)
        if (id in ledgerIds || id in sent) return
        sent += id
        viewModelScope.launch {
            val outcome = content.submitCivic(uid, profile, huntId, stopIndex, placeId, check, ok, toldSomeone)
            _message.value = if (outcome == WriteOutcome.FAILED) UiText.failure(R.string.msg_points_failed)
            else UiText.success(R.string.msg_civic_thanks, Rewards.civicCheckPoints)
        }
    }

    // ---- Crews ------------------------------------------------------------------------------------
    val myCrews: StateFlow<List<Crew>> = crews.observeMyCrews(uid).catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun createCrew(name: String) {
        val myName = profile?.displayName.orEmpty()
        viewModelScope.launch {
            _message.value = crews.create(uid, myName, name).fold(
                { UiText.success(R.string.msg_crew_created) }, { UiText.failure(R.string.msg_crew_failed) },
            )
        }
    }

    fun joinCrew(code: String) {
        val myName = profile?.displayName.orEmpty()
        viewModelScope.launch {
            _message.value = crews.join(uid, myName, code).fold(
                { UiText.success(R.string.msg_crew_joined) }, { UiText.failure(R.string.msg_crew_join_failed) },
            )
        }
    }

    fun leaveCrew(crew: Crew) {
        viewModelScope.launch {
            _message.value = crews.leave(uid, crew).fold(
                { UiText.success(R.string.msg_crew_left) }, { UiText.failure(R.string.msg_crew_failed) },
            )
        }
    }

    // ---- Events ----------------------------------------------------------------------------------
    val events: StateFlow<List<AppEvent>> = content.observeEvents()
        .map { list -> list.filter { it.isActive(System.currentTimeMillis()) } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    companion object {
        /** A small award card waits this long, so a full check-in screen can claim the moment. */
        const val SMALL_AWARD_DELAY_MS = 900L
        const val SAFETY_QUIZ = "safety"
    }
}
