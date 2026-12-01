package com.gullyhunt.app

import android.app.Activity
import android.content.Context
import android.os.Bundle
import com.gullyhunt.app.core.AppLanguage
import com.gullyhunt.app.ui.components.AppLanguageCard
import com.gullyhunt.app.ui.screens.LanguagePickScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.gullyhunt.app.core.kind
import com.gullyhunt.app.ui.components.showNotice
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gullyhunt.app.core.Connectivity
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.ui.components.isEnglishUi
import com.gullyhunt.engine.createRng
import com.gullyhunt.engine.pickChallenges
import com.gullyhunt.app.data.model.LeaderboardScope
import com.gullyhunt.app.data.repository.ContentRepository
import com.gullyhunt.app.data.repository.CrewRepository
import com.gullyhunt.app.data.repository.FeedRepository
import com.gullyhunt.app.data.repository.PendingCheckinStore
import com.gullyhunt.app.data.repository.PointsRepository
import com.gullyhunt.app.ui.components.CheckinMomentDialog
import com.gullyhunt.app.ui.components.CrewSection
import com.gullyhunt.app.ui.components.EventBanners
import com.gullyhunt.app.ui.components.HowToEarnDialog
import com.gullyhunt.app.ui.components.OfflineCard
import com.gullyhunt.app.ui.components.PointsHistory
import com.gullyhunt.app.ui.components.ProgressCard
import com.gullyhunt.app.ui.components.QuizCard
import com.gullyhunt.app.ui.components.SafetyQuizDialog
import com.gullyhunt.app.ui.screens.FeedScreen
import com.gullyhunt.app.ui.screens.TutorialScreen
import com.gullyhunt.app.ui.screens.FriendHuntScreen
import com.gullyhunt.app.ui.viewmodel.FriendHuntViewModel
import com.gullyhunt.app.ui.components.StampProgressCard
import com.gullyhunt.app.ui.components.StampBookScreen
import com.gullyhunt.app.ui.components.collectedStamps
import com.gullyhunt.app.ui.components.FriendHuntCard
import com.gullyhunt.app.ui.components.FriendInviteBanner
import com.gullyhunt.app.ui.screens.FamilyHuntScreen
import com.gullyhunt.app.ui.viewmodel.FamilyHuntViewModel
import com.gullyhunt.app.data.repository.FamilyHuntStore
import com.gullyhunt.app.ui.viewmodel.SocialViewModel
import com.gullyhunt.app.core.DebugSelfCheck
import com.gullyhunt.app.core.configureAppCheck
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.data.repository.AiHuntRepository
import com.gullyhunt.app.data.repository.AiGatewayClient
import com.gullyhunt.app.data.repository.GooglePlacesClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import com.gullyhunt.app.data.repository.GullyHuntRepository
import com.gullyhunt.app.data.repository.SpotRepository
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.core.resolve
import com.gullyhunt.app.ui.auth.authStateFlow
import com.gullyhunt.app.ui.screens.ActiveHuntScreen
import com.gullyhunt.app.ui.screens.AuthScreen
import com.gullyhunt.app.ui.screens.ConnectingScreen
import com.gullyhunt.app.ui.screens.HomeScreen
import com.gullyhunt.app.ui.screens.LeaderboardScreen
import com.gullyhunt.app.ui.screens.Onboarding18PlusScreen
import com.gullyhunt.app.ui.screens.ProfileScreen
import com.gullyhunt.app.ui.theme.GullyHuntTheme
import com.gullyhunt.app.ui.viewmodel.GullyHuntViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_HUNT = "hunt"
private const val ROUTE_TRAIL = "trail"
private const val ROUTE_RANKS = "ranks"
private const val ROUTE_FEED = "feed"
private const val ROUTE_FAMILY = "family"
private const val ROUTE_STAMPS = "stamps"
private const val ROUTE_FRIEND = "friend"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_EMPIRE = "empire"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavDestinationItem(
        route = ROUTE_HUNT,
        labelRes = R.string.nav_hunt,
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_hunt"
    ),
    NavDestinationItem(
        route = ROUTE_TRAIL,
        labelRes = R.string.nav_trail,
        selectedIcon = Icons.Filled.Map,
        unselectedIcon = Icons.Outlined.Map,
        testTag = "nav_trail"
    ),
    NavDestinationItem(
        route = ROUTE_FEED,
        labelRes = R.string.nav_feed,
        selectedIcon = Icons.Filled.PhotoLibrary,
        unselectedIcon = Icons.Outlined.PhotoLibrary,
        testTag = "nav_feed"
    ),
    NavDestinationItem(
        route = ROUTE_RANKS,
        labelRes = R.string.nav_ranks,
        selectedIcon = Icons.Filled.EmojiEvents,
        unselectedIcon = Icons.Outlined.EmojiEvents,
        testTag = "nav_ranks"
    ),
    NavDestinationItem(
        route = ROUTE_PROFILE,
        labelRes = R.string.nav_profile,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile"
    )
)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before rendering UI or creating ViewModels
        configureAppCheck(this, intent)
        DebugSelfCheck.run()

        // Light app background: dark status/navigation bar icons so they stay visible.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            GullyHuntTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    val context = LocalContext.current
    // LocalActivity, not a cast: the context can be a wrapper (lint ContextCastToActivity).
    val activity = androidx.activity.compose.LocalActivity.current
    val language = remember { AppLanguage.saved(context) }
    if (user == null) {
        AuthScreen(onAuthSuccess = { })
    } else if (language == null) {
        // First thing after sign-in: pick the app language (the whole app follows it).
        LanguagePickScreen(onPick = { tag -> activity?.let { AppLanguage.choose(it, tag) } })
    } else {
        key(user.uid) {
            AuthenticatedGullyHuntRoot(
                currentUserId = user.uid,
                defaultDisplayName = user.displayName.orEmpty()
            )
        }
    }
}

@Composable
private fun AuthenticatedGullyHuntRoot(
    currentUserId: String,
    defaultDisplayName: String
) {
    val viewModel: GullyHuntViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                GullyHuntViewModel(
                    empire = com.gullyhunt.app.data.repository.EmpireRepository(db, currentUserId),
                    onlineNow = { Connectivity.isOnline(app) },
                    paheliMemory = com.gullyhunt.app.core.PaheliMemory(app),
                    localVerifier = com.gullyhunt.app.core.LocalVerifier(app),
                    serverCheckin = com.gullyhunt.app.data.repository.ServerCheckin(),
                    pendingStore = PendingCheckinStore(app),
                    content = ContentRepository(db, PointsRepository(db)),
                    onlineFlow = Connectivity.onlineFlow(app),
                    repository = GullyHuntRepository(db),
                    aiRepository = AiHuntRepository(
                        rest = AiGatewayClient(
                            http = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
                                .connectTimeout(10, TimeUnit.SECONDS)
                                .readTimeout(45, TimeUnit.SECONDS)
                                .build(),
                        )
                    ),
                    spotRepository = SpotRepository(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val social: SocialViewModel = viewModel(
        key = "social_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val points = PointsRepository(db)
                SocialViewModel(
                    uid = currentUserId,
                    appContext = app,
                    points = points,
                    feed = FeedRepository(db, points),
                    crews = CrewRepository(db),
                    content = ContentRepository(db, points),
                    profileState = viewModel.userProfileState,
                    huntsState = viewModel.myHuntsState,
                    location = viewModel.explorerLocation,
                )
            }
        }
    )

    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val myHuntsState by viewModel.myHuntsState.collectAsStateWithLifecycle()
    val activeHuntState by viewModel.activeHuntState.collectAsStateWithLifecycle()
    val leaderboardState by viewModel.leaderboardState.collectAsStateWithLifecycle()
    val explorerLocation by viewModel.explorerLocation.collectAsStateWithLifecycle()
    val curfewStatus by viewModel.curfewStatus.collectAsStateWithLifecycle()
    val huntGenerationState by viewModel.huntGenerationState.collectAsStateWithLifecycle()
    val photoCheckInState by viewModel.photoCheckInState.collectAsStateWithLifecycle()
    val statusBannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()

    val uiPrefs = LocalContext.current.getSharedPreferences("gullyhunt_ui", Context.MODE_PRIVATE)
    var tutorialDone by remember { mutableStateOf(uiPrefs.getBoolean("tutorial_done", false)) }

    when (val profileRes = userProfileState) {
        is UiState.Loading -> {
            val databaseId = stringResource(R.string.firestore_database_id)
            ConnectingScreen(databaseId = databaseId, onSignOut = { Firebase.auth.signOut() })
        }
        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profileRes.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        is UiState.Success -> {
            val profile = profileRes.data
            if (profile == null || !profile.ageVerified) {
                Onboarding18PlusScreen(
                    defaultDisplayName = defaultDisplayName,
                    isSaving = isSavingProfile,
                    bannerMessage = statusBannerMessage?.asString(),
                    onCompleteOnboarding = { name, phone, lang, ageOk, role ->
                        viewModel.saveUserProfile(
                            displayName = name,
                            phoneNumber = phone,
                            preferredLanguage = lang,
                            ageVerified = ageOk,
                            role = role
                        )
                    }
                )
            } else if (!tutorialDone) {
                val practice by viewModel.practice.collectAsStateWithLifecycle()
                val ctx = LocalContext.current
                TutorialScreen(
                    practice = practice,
                    onPracticePhoto = { viewModel.checkPractice(it, AppLanguage.saved(ctx) == AppLanguage.EN) },
                    onDone = {
                        ctx.getSharedPreferences("gullyhunt_ui", Context.MODE_PRIVATE).edit().putBoolean("tutorial_done", true).apply()
                        tutorialDone = true
                    }
                )
            } else {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HUNT
                val snackbarHostState = remember { SnackbarHostState() }

                val context = LocalContext.current
                // The toast runs in its own scope: clearing the message must not cancel it (that
                // made some toasts vanish at once).
                val toastScope = rememberCoroutineScope()
                LaunchedEffect(statusBannerMessage) {
                    val m = statusBannerMessage ?: return@LaunchedEffect
                    val msg = m.resolve(context)
                    viewModel.clearBannerMessage()
                    if (msg.isNotBlank()) toastScope.launch { snackbarHostState.showNotice(msg, m.kind) }
                }
                val socialMessage by social.message.collectAsStateWithLifecycle()
                LaunchedEffect(socialMessage) {
                    val m = socialMessage ?: return@LaunchedEffect
                    val msg = m.resolve(context)
                    social.clearMessage()
                    if (msg.isNotBlank()) toastScope.launch { snackbarHostState.showNotice(msg, m.kind) }
                }
                val online by viewModel.isOnline.collectAsStateWithLifecycle()
                val pendingKeys by viewModel.pendingCheckins.collectAsStateWithLifecycle()
                val checkinMoment by viewModel.checkinMoment.collectAsStateWithLifecycle()

                // ---- Play Store updates (owner, 1 Dec 2026): checked on every app start / resume ----
                val appUpdates = remember { com.gullyhunt.app.core.AppUpdates(context) }
                androidx.compose.runtime.DisposableEffect(appUpdates) { onDispose { appUpdates.release() } }
                val updateLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
                ) { /* Play shows its own screens; the result needs no handling here. */ }
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
                        if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) toastScope.launch { appUpdates.check(updateLauncher) }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                val updateState by appUpdates.state.collectAsStateWithLifecycle()
                val updReady = stringResource(R.string.update_ready)
                val updRestart = stringResource(R.string.update_restart)
                val updLatest = stringResource(R.string.update_latest)
                val updUnavailable = stringResource(R.string.update_unavailable)
                LaunchedEffect(updateState) {
                    when (updateState) {
                        com.gullyhunt.app.core.UpdateState.Ready -> toastScope.launch {
                            val r = snackbarHostState.showNotice(updReady, com.gullyhunt.app.core.NoticeKind.SUCCESS, updRestart)
                            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) appUpdates.completeUpdate()
                        }
                        com.gullyhunt.app.core.UpdateState.UpToDate -> {
                            appUpdates.clearMessage()
                            toastScope.launch { snackbarHostState.showNotice(updLatest, com.gullyhunt.app.core.NoticeKind.SUCCESS) }
                        }
                        com.gullyhunt.app.core.UpdateState.Unavailable -> {
                            appUpdates.clearMessage()
                            toastScope.launch { snackbarHostState.showNotice(updUnavailable, com.gullyhunt.app.core.NoticeKind.INFO) }
                        }
                        else -> Unit
                    }
                }

                // ---- Feedback sheet (owner, 1 Dec 2026): from Profile, or by itself after 2 / 5 / 10 hunts ----
                // null = closed; true = the app asked by itself; false = the player opened it.
                var feedbackOpen by remember { mutableStateOf<Boolean?>(null) }
                val uiPrefs = remember { context.getSharedPreferences("gullyhunt_ui", Context.MODE_PRIVATE) }
                LaunchedEffect(profile.huntsCompleted, checkinMoment) {
                    if (checkinMoment != null) return@LaunchedEffect // never over a win screen
                    val count = profile.huntsCompleted
                    val seen = uiPrefs.getLong("fb_seen_hunts", -1L)
                    uiPrefs.edit().putLong("fb_seen_hunts", count).apply()
                    val now = System.currentTimeMillis()
                    if (seen in 0 until count && com.gullyhunt.play.FeedbackRules.shouldAsk(count, uiPrefs.getLong("fb_asked_at", 0L), now)) {
                        uiPrefs.edit().putLong("fb_asked_at", now).apply()
                        kotlinx.coroutines.delay(1_500) // let the hunt-finished card show first
                        feedbackOpen = true
                    }
                }
                feedbackOpen?.let { asked ->
                    com.gullyhunt.app.ui.components.FeedbackSheet(
                        asked = asked,
                        onDismiss = { feedbackOpen = null },
                        onSend = { rating, category, message, done ->
                            social.sendFeedback(rating, category, message, AppLanguage.saved(context) ?: AppLanguage.HI) { ok ->
                                done(ok)
                                if (ok) uiPrefs.edit().putLong("fb_asked_at", System.currentTimeMillis()).apply()
                                // Happy players: Google Play's review card (Play decides if it shows).
                                if (ok && rating >= com.gullyhunt.play.FeedbackRules.storeReviewFrom) {
                                    toastScope.launch { (context as? Activity)?.let { com.gullyhunt.app.core.StoreReview.ask(it) } }
                                }
                            }
                        },
                    )
                }
                // Location right after install, and a fresh GPS fix every time the app is opened.
                com.gullyhunt.app.ui.components.LocationOnLaunch(onLocation = viewModel::updateExplorerLocation)
                // Debug only: `adb shell run-as <pkg> touch files/debug_moment` shows the check-in screen.
                val debugCtx = LocalContext.current
                LaunchedEffect(Unit) {
                    val buildFlag = java.io.File(debugCtx.filesDir, "debug_build")
                    if (BuildConfig.DEBUG && buildFlag.exists()) {
                        buildFlag.delete()
                        viewModel.debugBuilding()
                    }
                    val hintFlag = java.io.File(debugCtx.filesDir, "debug_hint")
                    if (BuildConfig.DEBUG && hintFlag.exists()) {
                        hintFlag.delete()
                        viewModel.debugHintMoments()
                    }
                    val flag = java.io.File(debugCtx.filesDir, "debug_moment")
                    if (BuildConfig.DEBUG && flag.exists()) {
                        flag.delete()
                        viewModel.debugMoment()
                    }
                }
                val postDraft by social.postDraft.collectAsStateWithLifecycle()
                val crews by social.myCrews.collectAsStateWithLifecycle()
                val events by social.events.collectAsStateWithLifecycle()
                val quizDone by social.quizDone.collectAsStateWithLifecycle()
                val ledger by social.ledger.collectAsStateWithLifecycle()
                val history by social.history.collectAsStateWithLifecycle()
                val historyLoading by social.historyLoading.collectAsStateWithLifecycle()
                val historyEnd by social.historyEnd.collectAsStateWithLifecycle()
                val playStreak by social.playStreak.collectAsStateWithLifecycle()
                val area by social.area.collectAsStateWithLifecycle()
                val rank by social.indiaRank.collectAsStateWithLifecycle()
                // Today's feed challenge: same for everyone on a day (seeded by the date).
                val isEn = isEnglishUi()
                val todayChallenge = remember(CurfewManager.todayDateKey(), isEn) {
                    pickChallenges(1, createRng("feed:" + CurfewManager.todayDateKey())).firstOrNull()
                        ?.let { if (isEn) it.en else it.hi }.orEmpty()
                }
                var showQuiz by remember { mutableStateOf(false) }
                var showHowToEarn by remember { mutableStateOf(false) }
                LaunchedEffect(profile.totalPoints) { social.refreshRank() }
                val allHunts = (myHuntsState as? UiState.Success)?.data.orEmpty()
                val stamps = remember(allHunts) { collectedStamps(allHunts) }
                val friendInvites = allHunts.filter {
                    it.isFriend && it.creatorUid != currentUserId && it.completedSpots == 0L && it.status == "ACTIVE"
                }

                checkinMoment?.let { moment ->
                    CheckinMomentDialog(
                        moment = moment,
                        draft = postDraft,
                        onCivic = { check, ok, told ->
                            social.submitCivic(moment.huntId, moment.spotIndex, moment.sourceId, check, ok, told)
                        },
                        onPrepare = { moment.photo?.let { social.preparePost(it, moment.category) } },
                        onPublish = { social.publish(it, home = moment.home) },
                        onClose = {
                            viewModel.dismissCheckinMoment()
                            social.resetDraft()
                        },
                        onOpenStampBook = { navController.navigate(ROUTE_STAMPS) }
                    )
                }
                // Every other award (quiz, post, bonus, hunt finished, synced stops): kavach + dhol.
                val awardQueue by social.awardQueue.collectAsStateWithLifecycle()
                LaunchedEffect(checkinMoment) {
                    checkinMoment?.let { social.markCelebrated(com.gullyhunt.play.LedgerIds.stop(it.huntId, it.spotIndex)) }
                }
                val hintMoment by viewModel.hintMoment.collectAsStateWithLifecycle()
                hintMoment?.let { m ->
                    androidx.compose.runtime.key(m.id) {
                        com.gullyhunt.app.ui.components.HintRevealToast(m, onDone = viewModel::clearHintMoment)
                    }
                }
                if (checkinMoment == null) {
                    awardQueue.firstOrNull()?.let { e ->
                        com.gullyhunt.app.ui.components.AwardBurst(
                            key = e.id,
                            points = e.points,
                            label = stringResource(com.gullyhunt.app.ui.components.ledgerLabel(e.kind)),
                            onDone = { social.consumeAward(e.id) },
                        )
                    }
                }
                if (showQuiz) {
                    SafetyQuizDialog(
                        onFinished = { showQuiz = false; social.completeSafetyQuiz() },
                        onDismiss = { showQuiz = false }
                    )
                }
                if (showHowToEarn) HowToEarnDialog(onDismiss = { showHowToEarn = false })

                fun navigateToTab(route: String) {
                    // A screen opened from this tab (My Kingdom, stamps…) sits on top of it:
                    // go back to the tab instead of restoring that screen again.
                    if (navController.currentDestination?.route != route &&
                        navController.popBackStack(route, inclusive = false)
                    ) return
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp
                    /** Taps per tab: each one makes that nav icon pop. */
                    val navTaps = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }

                    Scaffold(
                        snackbarHost = { com.gullyhunt.app.ui.components.NoticeSnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets.safeDrawing,
                        bottomBar = {
                            if (!useNavRail) {
                                Box {
                                com.gullyhunt.app.ui.components.NavWallpaper(
                                    selectedIndex = navItems.indexOfFirst { it.route == currentRoute },
                                    count = navItems.size,
                                    modifier = Modifier.matchParentSize(),
                                )
                                NavigationBar(containerColor = androidx.compose.ui.graphics.Color.Transparent) {
                                    navItems.forEach { item ->
                                        val selected = currentRoute == item.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                navTaps[item.route] = (navTaps[item.route] ?: 0) + 1
                                                navigateToTab(item.route)
                                            },
                                            icon = {
                                                com.gullyhunt.app.ui.components.NavPopIcon(
                                                    icon = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = stringResource(item.labelRes),
                                                    taps = navTaps[item.route] ?: 0,
                                                )
                                            },
                                            label = { Text(stringResource(item.labelRes), maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                            modifier = Modifier.testTag(item.testTag)
                                        )
                                    }
                                }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useNavRail) {
                                NavigationRail {
                                    navItems.forEach { item ->
                                        val selected = currentRoute == item.route
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = {
                                                navTaps[item.route] = (navTaps[item.route] ?: 0) + 1
                                                navigateToTab(item.route)
                                            },
                                            icon = {
                                                com.gullyhunt.app.ui.components.NavPopIcon(
                                                    icon = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = stringResource(item.labelRes),
                                                    taps = navTaps[item.route] ?: 0,
                                                )
                                            },
                                            label = { Text(stringResource(item.labelRes), maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                            modifier = Modifier.testTag(item.testTag)
                                        )
                                    }
                                }
                            }

                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_HUNT,
                                modifier = Modifier.weight(1f)
                            ) {
                                composable(ROUTE_HUNT) {
                                    val olderHunts by viewModel.olderHunts.collectAsStateWithLifecycle()
                                    val huntsLoading by viewModel.huntsLoading.collectAsStateWithLifecycle()
                                    val huntsEnd by viewModel.huntsEnd.collectAsStateWithLifecycle()
                                    HomeScreen(
                                        olderHunts = olderHunts,
                                        huntsLoading = huntsLoading,
                                        huntsEnd = huntsEnd,
                                        onLoadMoreHunts = viewModel::loadMoreHunts,
                                        onPrefetchArea = viewModel::prefetchArea,
                                        userProfile = profile,
                                        myHuntsState = myHuntsState,
                                        explorerLocation = explorerLocation,
                                        curfewStatus = curfewStatus,
                                        huntGenerationState = huntGenerationState,
                                        onUpdateLocation = viewModel::updateExplorerLocation,
                                        crews = crews,
                                        onStartHome = { viewModel.startHomeHunt { navigateToTab(ROUTE_TRAIL) } },
                                        onFamilyHunt = { navController.navigate(ROUTE_FAMILY) },
                                        stampCard = {
                                            StampProgressCard(collected = stamps, onOpen = { navController.navigate(ROUTE_STAMPS) })
                                        },
                                        friendCard = { FriendHuntCard(onOpen = { navController.navigate(ROUTE_FRIEND) }) },
                                        empireCard = { com.gullyhunt.app.ui.screens.EmpireHomeCard(onOpen = { navController.navigate(ROUTE_EMPIRE) }) },
                                        topContent = {
                                            OfflineCard(online, pendingKeys.size)
                                            friendInvites.forEach { h ->
                                                FriendInviteBanner(h.fromName, onOpen = {
                                                    viewModel.selectHunt(h.id)
                                                    navigateToTab(ROUTE_TRAIL)
                                                })
                                            }
                                            EventBanners(events)
                                            if (!quizDone) QuizCard(onOpen = { showQuiz = true })
                                        },
                                        onStartNewHunt = { mode, difficulty, crew, route ->
                                            viewModel.startNewHunt(
                                                mode = mode,
                                                difficulty = difficulty,
                                                crew = crew,
                                                route = route,
                                                onHuntCreated = { navigateToTab(ROUTE_TRAIL) }
                                            )
                                        },
                                        onJoinByCode = { code ->
                                            viewModel.joinHuntByCode(code) {
                                                navigateToTab(ROUTE_TRAIL)
                                            }
                                        },
                                        onOpenHunt = { huntId ->
                                            viewModel.selectHunt(huntId)
                                            navigateToTab(ROUTE_TRAIL)
                                        },
                                        onDeleteHunt = viewModel::deleteHunt,
                                        onDismissGenerationError = viewModel::resetHuntGenerationState
                                    )
                                }

                                composable(ROUTE_TRAIL) {
                                    ActiveHuntScreen(
                                        activeHuntState = activeHuntState,
                                        explorerLocation = explorerLocation,
                                        defaultLanguageCode = profile.preferredLanguage,
                                        curfewStatus = curfewStatus,
                                        photoCheckInState = photoCheckInState,
                                        onUnlockHint = viewModel::unlockHint,
                                        onVerifyPhoto = viewModel::verifyCheckInPhoto,
                                        onResetPhotoCheckIn = viewModel::resetPhotoCheckInState,
                                        onBackToExploreTab = { navigateToTab(ROUTE_HUNT) },
                                        onHuntTimeOver = viewModel::onHuntTimeOver,
                                        pendingKeys = pendingKeys,
                                        online = online,
                                        currentUserId = currentUserId,
                                        onChooseRoute = viewModel::chooseRoute,
                                        onAnswerAasPass = viewModel::answerAasPass,
                                    )
                                }

                                composable(ROUTE_STAMPS) {
                                    StampBookScreen(collected = stamps, onBack = { navController.popBackStack() })
                                }

                                composable(ROUTE_FRIEND) {
                                    val friendVm: FriendHuntViewModel = viewModel(
                                        key = "friend_$currentUserId",
                                        factory = viewModelFactory {
                                            initializer {
                                                val app = checkNotNull(this[APPLICATION_KEY])
                                                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                                FriendHuntViewModel(
                                                    repository = GullyHuntRepository(db),
                                                    spots = SpotRepository(app),
                                                    ai = AiHuntRepository(
                                                        rest = AiGatewayClient(
                                                            http = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
                                                                .connectTimeout(10, TimeUnit.SECONDS)
                                                                .readTimeout(45, TimeUnit.SECONDS)
                                                                .build(),
                                                        )
                                                    ),
                                                    location = viewModel.explorerLocation,
                                                    myName = { profile.displayName },
                                                    english = { AppLanguage.saved(app) == AppLanguage.EN },
                                                    paheliMemory = com.gullyhunt.app.core.PaheliMemory(app),
                                                    // Only the typed area name goes to the geocoder, nothing about the player.
                                                    geocode = { query ->
                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            runCatching {
                                                                @Suppress("DEPRECATION")
                                                                android.location.Geocoder(app, java.util.Locale("en", "IN"))
                                                                    .getFromLocationName("$query, India", 1)?.firstOrNull()
                                                                    ?.let { com.gullyhunt.engine.LatLng(it.latitude, it.longitude) to query.trim() }
                                                            }.getOrNull()
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    )
                                    val friendDraft by friendVm.draft.collectAsStateWithLifecycle()
                                    FriendHuntScreen(
                                        draft = friendDraft,
                                        onStart = friendVm::start,
                                        onToggle = friendVm::toggle,
                                        onNext = friendVm::toWrite,
                                        onBackToPick = friendVm::backToPick,
                                        onRiddle = friendVm::setRiddle,
                                        onTitle = friendVm::setTitle,
                                        onAi = friendVm::aiFill,
                                        onCreate = friendVm::create,
                                        onDone = { friendVm.reset(); navController.popBackStack() },
                                        onBack = { friendVm.reset(); navController.popBackStack() },
                                        onQuiz = friendVm::setQuiz,
                                        onArea = friendVm::startArea,
                                        onPaheliyan = friendVm::startPaheliyan,
                                        onAddPaheli = friendVm::addPaheli,
                                        onAddAboutMe = friendVm::addAboutMe,
                                        onRemoveQuizItem = friendVm::removeQuizItem,
                                        onQuizTitle = friendVm::setQuizTitle,
                                        onCreateQuiz = friendVm::createQuizHunt,
                                        onReset = friendVm::reset,
                                    )
                                }

                                composable(ROUTE_EMPIRE) {
                                    val empireVm: com.gullyhunt.app.ui.viewmodel.EmpireViewModel = viewModel(
                                        key = "empire_$currentUserId",
                                        factory = viewModelFactory {
                                            initializer {
                                                val app = checkNotNull(this[APPLICATION_KEY])
                                                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                                com.gullyhunt.app.ui.viewmodel.EmpireViewModel(
                                                    repo = com.gullyhunt.app.data.repository.EmpireRepository(db, currentUserId),
                                                    spots = SpotRepository(app),
                                                    ai = AiHuntRepository(
                                                        rest = AiGatewayClient(
                                                            http = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
                                                                .connectTimeout(10, TimeUnit.SECONDS)
                                                                .readTimeout(45, TimeUnit.SECONDS)
                                                                .build(),
                                                        )
                                                    ),
                                                    verifier = com.gullyhunt.app.core.LocalVerifier(app),
                                                    location = viewModel.explorerLocation,
                                                    isOnline = viewModel.isOnline,
                                                )
                                            }
                                        }
                                    )
                                    // Home lamps: one per day (last 7) with a finished Ghar Mode round.
                                    val lamps = remember(allHunts) {
                                        val now = System.currentTimeMillis()
                                        val doneDays = allHunts.filter { it.isHome && it.status == "COMPLETED" }
                                            .mapNotNull { it.updatedAt?.toDate()?.time?.let { t -> com.gullyhunt.play.empireDayKey(t) } }.toSet()
                                        (6 downTo 0).map { d -> com.gullyhunt.play.empireDayKey(now - d * 86_400_000L) in doneDays }
                                    }
                                    com.gullyhunt.app.ui.screens.EmpireScreen(
                                        vm = empireVm,
                                        playerName = profile.displayName,
                                        locality = explorerLocation.localityName,
                                        location = explorerLocation,
                                        homeLamps = lamps,
                                        onBack = { navController.popBackStack() },
                                        onStartHome = { viewModel.startHomeHunt { navigateToTab(ROUTE_TRAIL) } },
                                        onLocationFound = viewModel::updateExplorerLocation,
                                    )
                                }

                                composable(ROUTE_FAMILY) {
                                    val familyVm: FamilyHuntViewModel = viewModel(
                                        key = "family_$currentUserId",
                                        factory = viewModelFactory {
                                            initializer {
                                                val app = checkNotNull(this[APPLICATION_KEY])
                                                FamilyHuntViewModel(
                                                    store = FamilyHuntStore(app),
                                                    ai = AiHuntRepository(
                                                        rest = AiGatewayClient(
                                                            http = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
                                                                .connectTimeout(10, TimeUnit.SECONDS)
                                                                .readTimeout(45, TimeUnit.SECONDS)
                                                                .build(),
                                                        )
                                                    ),
                                                    useEnglish = { AppLanguage.saved(app) == AppLanguage.EN },
                                                    unavailableText = { AppLanguage.wrap(app).getString(R.string.family_ai_unavailable) },
                                                )
                                            }
                                        }
                                    )
                                    val familyState by familyVm.state.collectAsStateWithLifecycle()
                                    FamilyHuntScreen(
                                        state = familyState,
                                        onTitle = familyVm::setTitle,
                                        onAddStop = familyVm::addStop,
                                        onRemoveStop = familyVm::removeStop,
                                        onSave = familyVm::saveAndHandOver,
                                        onStartPlaying = familyVm::startPlaying,
                                        onAttempt = familyVm::checkAttempt,
                                        onReveal = familyVm::reveal,
                                        onReset = familyVm::reset,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(ROUTE_FEED) {
                                    val posts by social.feedPosts.collectAsStateWithLifecycle()
                                    val local by social.feedLocal.collectAsStateWithLifecycle()
                                    val isAdmin by social.isAdmin.collectAsStateWithLifecycle()
                                    val olderPosts by social.olderPosts.collectAsStateWithLifecycle()
                                    val feedLoading by social.feedLoading.collectAsStateWithLifecycle()
                                    val feedEnd by social.feedEnd.collectAsStateWithLifecycle()
                                    FeedScreen(
                                        myUid = currentUserId,
                                        postsState = posts,
                                        localOnly = local,
                                        district = area.district,
                                        isAdmin = isAdmin,
                                        onLocalOnly = social::setFeedLocal,
                                        loadImage = social::image,
                                        likedByMe = social::likedByMe,
                                        onLike = social::setLiked,
                                        onReport = social::report,
                                        onDelete = social::deleteMyPost,
                                        onAdminStatus = social::adminSetStatus,
                                        challengeText = todayChallenge,
                                        onPlay = { navigateToTab(ROUTE_HUNT) },
                                        teamDraft = postDraft,
                                        onTeamPhoto = { social.preparePost(it, "OTHER") },
                                        onTeamPublish = { social.publish(it, official = true) },
                                        onTeamClose = social::resetDraft,
                                        olderPosts = olderPosts,
                                        loadingMore = feedLoading,
                                        end = feedEnd,
                                        onLoadMore = social::loadMoreFeed,
                                    )
                                }

                                composable(ROUTE_RANKS) {
                                    val scoped by social.leaderboard.collectAsStateWithLifecycle()
                                    val scope by social.scope.collectAsStateWithLifecycle()
                                    val scopeRank by social.scopeRank.collectAsStateWithLifecycle()
                                    LeaderboardScreen(
                                        currentUserId = currentUserId,
                                        // Every scope: top 10 sorted on the server, then "you".
                                        leaderboardState = scoped,
                                        me = profile?.let {
                                            com.gullyhunt.app.data.model.LeaderboardEntry(
                                                uid = currentUserId, displayName = it.displayName, totalPoints = it.totalPoints,
                                                level = com.gullyhunt.app.core.CurfewManager.calculateLevelProgress(it.totalPoints).level,
                                                huntsCompleted = it.huntsCompleted, spotsVerified = it.spotsVerified,
                                            )
                                        },
                                        myScopeRank = scopeRank,
                                        scope = scope,
                                        district = area.district,
                                        state = area.state,
                                        myRank = rank,
                                        onScope = social::setScope,
                                        onHowToEarn = { showHowToEarn = true }
                                    )
                                }

                                composable(ROUTE_PROFILE) {
                                    ProfileScreen(
                                        userProfile = profile,
                                        isSaving = isSavingProfile,
                                        playStreak = playStreak,
                                        onSaveProfile = viewModel::saveUserProfile,
                                        bottom = {
                                            com.gullyhunt.app.ui.components.AccountDeleteCard(onMessage = { res, ok ->
                                                val text = context.getString(res)
                                                toastScope.launch {
                                                    snackbarHostState.showNotice(text, if (ok) com.gullyhunt.app.core.NoticeKind.SUCCESS else com.gullyhunt.app.core.NoticeKind.FAILURE)
                                                }
                                            })
                                        },
                                        extras = {
                                            val myPosts by social.myPosts.collectAsStateWithLifecycle()
                                            com.gullyhunt.app.ui.components.AppInfoCard(
                                                version = BuildConfig.VERSION_NAME,
                                                checking = updateState is com.gullyhunt.app.core.UpdateState.Downloading,
                                                onFeedback = { feedbackOpen = false },
                                                onCheckUpdate = { toastScope.launch { appUpdates.check(updateLauncher, manual = true) } },
                                            )
                                            AppLanguageCard(
                                                current = AppLanguage.saved(context) ?: AppLanguage.HI,
                                                onPick = { tag -> (context as? Activity)?.let { AppLanguage.choose(it, tag) } }
                                            )
                                            ProgressCard(profile, ledger, myPosts.size, quizDone, rank, onHowToEarn = { showHowToEarn = true })
                                            if (!quizDone) QuizCard(onOpen = { showQuiz = true })
                                            CrewSection(
                                                myUid = currentUserId,
                                                crews = crews,
                                                context = context,
                                                onCreate = social::createCrew,
                                                onJoin = social::joinCrew,
                                                onLeave = social::leaveCrew
                                            )
                                            PointsHistory(
                                                history, historyLoading, historyEnd,
                                                onLoadMore = social::loadMoreHistory,
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.resetPractice()
                                                    uiPrefs.edit().putBoolean("tutorial_done", false).apply()
                                                    tutorialDone = false
                                                },
                                                modifier = Modifier.fillMaxWidth().testTag("profile_how_to_play"),
                                            ) { Text(stringResource(R.string.profile_how_to_play)) }
                                            com.gullyhunt.app.ui.components.TesterIdCard()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
