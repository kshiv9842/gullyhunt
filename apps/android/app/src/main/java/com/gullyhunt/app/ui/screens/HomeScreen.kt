package com.gullyhunt.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.gullyhunt.app.R
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Place
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Home
import com.gullyhunt.app.data.model.Crew
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.CurfewStatus
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.LocationHelper
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.data.model.HuntDifficulty
import com.gullyhunt.play.HuntRoute
import com.gullyhunt.app.data.model.HuntMode
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.MarigoldTertiary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary
import com.gullyhunt.app.ui.viewmodel.HuntGenerationState
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    userProfile: UserProfile?,
    myHuntsState: UiState<List<Hunt>>,
    explorerLocation: ExplorerLocation,
    curfewStatus: CurfewStatus,
    huntGenerationState: HuntGenerationState,
    onUpdateLocation: (ExplorerLocation) -> Unit,
    onStartNewHunt: (HuntMode, HuntDifficulty, Crew?, HuntRoute) -> Unit,
    onJoinByCode: (String) -> Unit,
    onOpenHunt: (String) -> Unit,
    onDeleteHunt: (String) -> Unit,
    onDismissGenerationError: () -> Unit,
    crews: List<Crew> = emptyList(),
    /** Ghar Mode round (indoors, any hour). */
    onStartHome: () -> Unit = {},
    /** Family hunt: hide things at home, pass the phone. */
    onFamilyHunt: () -> Unit = {},
    /** "Mera Gaon" stamp progress (opens the stamp book). */
    stampCard: @Composable () -> Unit = {},
    /** "Make a hunt for a friend" card. */
    friendCard: @Composable () -> Unit = {},
    /** "Mera Rajya" (Empire) card. */
    empireCard: @Composable () -> Unit = {},
    /** Events, safety quiz, offline status: shown under the greeting. */
    topContent: @Composable () -> Unit = {},
    /** Older hunts loaded page by page from the server, and the "load more" state. */
    olderHunts: List<Hunt> = emptyList(),
    huntsLoading: Boolean = false,
    huntsEnd: Boolean = true,
    onLoadMoreHunts: () -> Unit = {},
    /** A hunt dialog opened: start fetching this area now (ready when the player taps Start). */
    onPrefetchArea: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLocating by remember { mutableStateOf(false) }
    var locationNotice by remember { mutableStateOf<String?>(null) }
    var showLocalityDialog by remember { mutableStateOf(false) }
    var showCustomHuntDialog by remember { mutableStateOf<HuntMode?>(null) }
    LaunchedEffect(showCustomHuntDialog) { if (showCustomHuntDialog != null) onPrefetchArea() }
    /** Ticks every minute so ended hunts drop out of the list on time. */
    val clock = com.gullyhunt.app.ui.components.rememberMinuteClock()
    // Opened from the Aas Pass card: skip "how will you play?", the route is already chosen.
    var aasPassDirect by remember { mutableStateOf(false) }
    var showJoinCodeDialog by remember { mutableStateOf(false) }
    var showAllHunts by remember { mutableStateOf(false) }
    var showSchoolDialog by remember { mutableStateOf(false) }

    val refreshGpsLocation = {
        scope.launch {
            isLocating = true
            locationNotice = null
            val detected = LocationHelper.fetchCurrentLocation(context)
            isLocating = false
            if (detected != null) {
                onUpdateLocation(detected)
            } else {
                locationNotice = context.getString(R.string.location_gps_unavailable)
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            refreshGpsLocation()
        } else {
            locationNotice = context.getString(R.string.location_permission_denied)
        }
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] != true &&
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            locationNotice = context.getString(R.string.error_precise_location)
        }
    }

    LaunchedEffect(Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            refreshGpsLocation()
        }
    }

    val levelInfo = CurfewManager.calculateLevelProgress(userProfile?.totalPoints ?: 0L)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Greeting + points pill (redesign).
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_hello),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = userProfile?.displayName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.role_explorer),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${userProfile?.totalPoints ?: 0L}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                " • " + stringResource(R.string.level_n, levelInfo.level),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { topContent() }
            }

            // The one big button: play a hunt from where you are.
            item {
                val outdoorOpen = !curfewStatus.curfewActive
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = if (outdoorOpen) TerracottaPrimary else MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = if (outdoorOpen) 6.dp else 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .clickable { if (outdoorOpen) { aasPassDirect = false; showCustomHuntDialog = HuntMode.SOLO } else onStartHome() }
                        .testTag("mode_solo_card")
                ) {
                    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(if (outdoorOpen) R.string.home_play else R.string.home_play_home_instead),
                                    style = MaterialTheme.typography.displayLarge,
                                    color = if (outdoorOpen) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    stringResource(if (outdoorOpen) R.string.home_play_detail else R.string.home_play_evening),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (outdoorOpen) Color(0xFFFFEDD5) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier.size(64.dp).clip(CircleShape).background(if (outdoorOpen) Color.White else IndigoSecondary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (outdoorOpen) Icons.Filled.PlayArrow else Icons.Filled.Home,
                                    contentDescription = null,
                                    tint = if (outdoorOpen) TerracottaPrimary else Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                        if (outdoorOpen) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(stringResource(R.string.home_chip_stops), stringResource(R.string.home_chip_time)).forEach {
                                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.18f)) {
                                        Text(it, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Aas Pass (riddles from home) gets its own card, day and night, so players find it
            // without opening the Solo hunt first (tester report, 30 Nov 2026).
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = IndigoSecondary,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { aasPassDirect = true; showCustomHuntDialog = HuntMode.SOLO }
                        .testTag("aas_pass_card")
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.aas_home_card_title), style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                stringResource(if (curfewStatus.curfewActive) R.string.aas_evening_cta else R.string.aas_home_card_detail),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }

            item { empireCard() }
            item { stampCard() }
            item { friendCard() }

            // Compact location + safety row.
            item {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = TerracottaPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                explorerLocation.localityName.ifBlank { stringResource(R.string.home_zone_unknown) },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    if (hasFine || hasCoarse) refreshGpsLocation()
                                    else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                                },
                                enabled = !isLocating,
                                modifier = Modifier.testTag("detect_gps_button")
                            ) {
                                if (isLocating) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(if (isLocating) R.string.home_locating else R.string.home_use_gps))
                            }
                            if (LocationHelper.debugPresetLocalities.isNotEmpty()) {
                                IconButton(onClick = { showLocalityDialog = true }, modifier = Modifier.testTag("pick_locality_button")) {
                                    Icon(Icons.Filled.AddLocationAlt, contentDescription = "Debug: Pick Town")
                                }
                            }
                        }
                        if (locationNotice != null) {
                            Text(locationNotice ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (curfewStatus.curfewActive) Icons.Filled.Bedtime else Icons.Filled.Shield,
                                contentDescription = null,
                                tint = if (curfewStatus.curfewActive) IndigoSecondary else NeemEmerald,
                                modifier = Modifier.size(16.dp).testTag(if (curfewStatus.curfewActive) "curfew_active_card" else "safe_window")
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (curfewStatus.curfewActive) stringResource(R.string.curfew_title)
                                else stringResource(R.string.local_time_suffix, stringResource(curfewStatus.titleRes), curfewStatus.currentTimeFormatted),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (curfewStatus.curfewActive) IndigoSecondary else NeemEmerald
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.home_more_ways),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ModeActionCard(
                            title = stringResource(R.string.mode_team),
                            subtitle = stringResource(R.string.mode_team_detail),
                            icon = Icons.Filled.Groups,
                            accentColor = IndigoSecondary,
                            enabled = true,
                            onClick = { aasPassDirect = false; showCustomHuntDialog = HuntMode.TEAM },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_team_card")
                        )

                        ModeActionCard(
                            title = stringResource(R.string.mode_daily),
                            subtitle = stringResource(R.string.mode_daily_detail),
                            icon = Icons.Filled.EmojiEvents,
                            accentColor = MarigoldTertiary,
                            enabled = !curfewStatus.curfewActive,
                            onClick = { onStartNewHunt(HuntMode.DAILY, HuntDifficulty.EASY, null, HuntRoute.LOCATION) }, // one difficulty, so the whole cell shares one hunt
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_daily_card")
                        )
                    }

                    // Ghar Mode is indoors, so it stays open in the evening too.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ModeActionCard(
                            title = stringResource(R.string.mode_home),
                            subtitle = stringResource(R.string.mode_home_detail),
                            icon = Icons.Filled.Home,
                            accentColor = IndigoSecondary,
                            enabled = true,
                            onClick = onStartHome,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_home_card")
                        )
                        ModeActionCard(
                            title = stringResource(R.string.mode_family),
                            subtitle = stringResource(R.string.mode_family_detail),
                            icon = Icons.Filled.CardGiftcard,
                            accentColor = TerracottaPrimary,
                            enabled = true,
                            onClick = onFamilyHunt,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_family_card")
                        )
                    }

                    OutlinedButton(
                        onClick = { showJoinCodeDialog = true },
                        enabled = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("join_by_code_button")
                    ) {
                        Icon(Icons.Filled.GroupAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.join_by_code))
                    }
                }
            }

            // My Hunts List
            item {
                Text(
                    text = stringResource(R.string.home_your_hunts),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            when (myHuntsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = myHuntsState.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    // Ended games leave the list the moment their time is up (the server deletes
                    // them within the hour).
                    val allHunts = (myHuntsState.data + olderHunts).distinctBy { it.id }.filterNot { it.isExpired(clock) }
                    if (allHunts.isEmpty()) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Explore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(R.string.home_no_hunts),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = stringResource(R.string.home_no_hunts_detail),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(if (showAllHunts) allHunts else allHunts.take(PREVIEW_COUNT), key = { it.id }) { hunt ->
                            HuntSummaryCard(
                                hunt = hunt,
                                isCreator = hunt.creatorUid == userProfile?.uid,
                                onOpen = { onOpenHunt(hunt.id) },
                                onDelete = { onDeleteHunt(hunt.id) }
                            )
                        }
                        if (allHunts.size > PREVIEW_COUNT) item {
                            ShowAllButton(showAllHunts, allHunts.size) { showAllHunts = !showAllHunts }
                        }
                        if (showAllHunts && !huntsEnd) item {
                            OutlinedButton(
                                onClick = onLoadMoreHunts,
                                enabled = !huntsLoading,
                                modifier = Modifier.fillMaxWidth().testTag("hunts_load_more")
                            ) {
                                if (huntsLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Text(stringResource(R.string.load_more))
                            }
                        }
                    }
                }
            }
        }

        // AI Generation Loading / Error Dialog
        when (huntGenerationState) {
            is HuntGenerationState.Generating -> {
                com.gullyhunt.app.ui.components.BuildingHuntDialog(huntGenerationState.stepRes, huntGenerationState.locality)
            }
            is HuntGenerationState.Error -> {
                AlertDialog(
                    onDismissRequest = onDismissGenerationError,
                    confirmButton = {
                        Button(onClick = onDismissGenerationError) {
                            Text(stringResource(R.string.ok))
                        }
                    },
                    title = { Text(stringResource(R.string.error_start_title)) },
                    text = { Text(huntGenerationState.message.asString()) }
                )
            }
            HuntGenerationState.Idle -> Unit
        }
    }

    // Locality Picker Dialog
    if (showLocalityDialog) {
        AlertDialog(
            onDismissRequest = { showLocalityDialog = false },
            title = { Text("Debug: test location") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocationHelper.debugPresetLocalities.forEach { preset ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (preset.localityName == explorerLocation.localityName)
                                MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    onUpdateLocation(preset)
                                    showLocalityDialog = false
                                }
                        ) {
                            Text(
                                text = preset.localityName,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showLocalityDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Solo / Team / Daily: pick a difficulty; the Hunt Engine decides stops and distance.
    showCustomHuntDialog?.let { mode ->
        var difficulty by remember { mutableStateOf(HuntDifficulty.EASY) }
        var crew by remember { mutableStateOf(crews.firstOrNull()) }
        val night = curfewStatus.curfewActive
        var route by remember { mutableStateOf(if (night || aasPassDirect) HuntRoute.AAS_PASS else HuntRoute.LOCATION) }
        // Solo / Team: step 1 = how to play (route), step 2 = how long (difficulty).
        val twoStep = mode == HuntMode.SOLO || mode == HuntMode.TEAM
        var pickingRoute by remember { mutableStateOf(twoStep && !aasPassDirect) }

        if (pickingRoute) {
            AlertDialog(
                onDismissRequest = { showCustomHuntDialog = null },
                title = { Text(stringResource(R.string.route_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoutePicker(route = null, locationOpen = !night, showTitle = false, onPick = { route = it; pickingRoute = false })
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showCustomHuntDialog = null }) { Text(stringResource(R.string.cancel)) }
                }
            )
            return@let
        }

        AlertDialog(
            onDismissRequest = { showCustomHuntDialog = null },
            title = { Text(stringResource(R.string.difficulty_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (twoStep) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(if (route == HuntRoute.AAS_PASS) R.string.route_aas_pass else R.string.route_location),
                                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { pickingRoute = true }, modifier = Modifier.testTag("route_change")) {
                                    Text(stringResource(R.string.route_change))
                                }
                            }
                        }
                    }
                    // Time-bound games: say up front how long this game lasts (owner, 30 Nov 2026).
                    Text(
                        stringResource(
                            R.string.hunt_lasts,
                            com.gullyhunt.app.ui.components.durationText(
                                com.gullyhunt.app.core.HuntTtl.hoursFor(mode.name, route == HuntRoute.AAS_PASS) * 60,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("hunt_lasts_note"),
                    )
                    HuntDifficulty.entries.forEach { d ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (d == difficulty) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { difficulty = d }
                                .testTag("difficulty_${d.name.lowercase()}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(d.labelRes), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (route == HuntRoute.AAS_PASS && twoStep) stringResource(
                                        R.string.aas_difficulty_detail,
                                        com.gullyhunt.engine.preset(d.engine).stops,
                                        com.gullyhunt.play.spotPointsFor(d.engine),
                                    ) else stringResource(d.detailRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (mode == HuntMode.TEAM) {
                        if (crews.isNotEmpty()) {
                            Text(stringResource(R.string.crew_pick), style = MaterialTheme.typography.titleSmall)
                            (crews + listOf<Crew?>(null)).forEach { c ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (c?.id == crew?.id) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { crew = c }
                                ) {
                                    Text(
                                        text = c?.let { stringResource(R.string.crew_pick_row, it.name, it.memberUids.size) }
                                            ?: stringResource(R.string.crew_pick_none),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.team_invite_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCustomHuntDialog = null
                        onStartNewHunt(mode, difficulty, crew.takeIf { mode == HuntMode.TEAM }, route)
                    },
                    enabled = !curfewStatus.curfewActive || route == HuntRoute.AAS_PASS,
                    modifier = Modifier.testTag("confirm_start_hunt_button")
                ) {
                    Text(stringResource(R.string.start_hunt))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomHuntDialog = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // School Mode: kid teams without accounts are not built yet (PRODUCT.md), so no class codes.
    if (showSchoolDialog) {
        AlertDialog(
            onDismissRequest = { showSchoolDialog = false },
            title = { Text(stringResource(R.string.school_mode_title)) },
            text = { Text(stringResource(R.string.error_school_mode_soon)) },
            confirmButton = {
                Button(onClick = { showSchoolDialog = false }) { Text(stringResource(R.string.ok)) }
            }
        )
    }

    // Join by Code Dialog
    if (showJoinCodeDialog) {
        var joinCode by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJoinCodeDialog = false },
            title = { Text(stringResource(R.string.join_by_code)) },
            text = {
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { if (it.length <= 12) joinCode = it.uppercase() },
                    label = { Text("6-Character Invite Code") },
                    placeholder = { Text(stringResource(R.string.join_code_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showJoinCodeDialog = false
                        onJoinByCode(joinCode)
                    },
                    enabled = joinCode.trim().length >= 4
                ) {
                    Text(stringResource(R.string.join_hunt))
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinCodeDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ModeActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        tonalElevation = if (enabled) 2.dp else 0.dp,
        shadowElevation = if (enabled) 2.dp else 0.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (enabled) 0.14f else 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun HuntSummaryCard(
    hunt: Hunt,
    isCreator: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val progress = if (hunt.spotCount > 0) {
        (hunt.completedSpots.toFloat() / hunt.spotCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(HuntMode.safeFrom(hunt.mode).labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (hunt.joinCode.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.team_code, hunt.joinCode),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (isCreator) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_hunt),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = hunt.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Time-bound games: time left / ended.
            com.gullyhunt.app.ui.components.huntTimeLabel(hunt, com.gullyhunt.app.ui.components.rememberMinuteClock())?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hunt.isExpired()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (hunt.isHome) stringResource(R.string.hunt_card_meta_home, hunt.completedSpots, hunt.spotCount)
                else stringResource(R.string.hunt_card_meta, hunt.localityName, hunt.totalDistanceKm, hunt.completedSpots, hunt.spotCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50)),
                color = if (hunt.status == "COMPLETED") NeemEmerald else MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hunt.status == "COMPLETED") stringResource(R.string.hunt_card_done, hunt.totalPointsEarned)
                    else stringResource(R.string.hunt_card_progress, hunt.memberUids.size, hunt.totalPointsEarned),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hunt.status == "COMPLETED") NeemEmerald else MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(if (hunt.status == "COMPLETED") R.string.hunt_card_view else R.string.hunt_card_resume),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/** Location (go to the places) or Aas Pass (solve the same riddles from home). */
@Composable
fun RoutePicker(route: HuntRoute?, locationOpen: Boolean, onPick: (HuntRoute) -> Unit, showTitle: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showTitle) Text(stringResource(R.string.route_title), style = MaterialTheme.typography.titleSmall)
        listOf(
            Triple(HuntRoute.LOCATION, R.string.route_location, R.string.route_location_detail),
            Triple(HuntRoute.AAS_PASS, R.string.route_aas_pass, R.string.route_aas_pass_detail),
        ).forEach { (r, title, detail) ->
            val enabled = r == HuntRoute.AAS_PASS || locationOpen
            val on = r == route
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = if (on) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = enabled) { onPick(r) }.testTag("route_${r.name.lowercase()}"),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (r == HuntRoute.AAS_PASS) Icons.Filled.Home else Icons.Filled.Place,
                        contentDescription = null,
                        tint = if (enabled) TerracottaPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        Text(stringResource(if (enabled) detail else R.string.route_location_night), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Long lists show their first few rows; the rest open on tap. */
const val PREVIEW_COUNT = 3

@Composable
fun ShowAllButton(expanded: Boolean, total: Int, onToggle: () -> Unit) {
    TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth().testTag("show_all")) {
        Text(if (expanded) stringResource(R.string.show_less) else stringResource(R.string.show_all, total))
    }
}
