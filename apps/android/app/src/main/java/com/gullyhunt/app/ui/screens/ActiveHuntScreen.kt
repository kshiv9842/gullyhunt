package com.gullyhunt.app.ui.screens

import com.gullyhunt.play.HuntRoute
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.animateContentSize
import com.gullyhunt.play.AasPassKind
import com.gullyhunt.play.Roman
import com.gullyhunt.play.aasPassVisible
import com.gullyhunt.play.typeNameEn
import com.gullyhunt.play.typeNameHi
import com.gullyhunt.engine.SpotType
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.app.ui.components.isEnglishUi
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Check
import com.gullyhunt.app.ui.components.OfflineCard
import com.gullyhunt.app.core.CurfewStatus
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.LocationHelper
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.HuntMode
import com.gullyhunt.app.data.model.HuntSpot
import com.gullyhunt.app.data.model.PreferredLanguage
import com.gullyhunt.app.data.model.SpotCategory
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.ui.components.HintMapCard
import com.gullyhunt.app.ui.components.WalkingLoopMapCard
import com.gullyhunt.app.ui.components.WarmthMeter
import com.google.android.gms.maps.model.LatLng as MapsLatLng
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.MarigoldTertiary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary
import com.gullyhunt.app.ui.viewmodel.PhotoCheckInState
import com.gullyhunt.engine.Engine
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.haversine
import com.gullyhunt.play.CheckinBlock
import com.gullyhunt.play.Direction
import com.gullyhunt.play.DistanceBand
import com.gullyhunt.play.PlayRules
import com.gullyhunt.play.Warmth
import com.gullyhunt.play.checkinBlock
import java.io.File

/**
 * Play screen. The player sees only the current clue: never the spot's name, exact distance
 * or a map until they earn it (hint 3) or check in. Camera = in-app only (no gallery),
 * unlocked within [Engine.checkinRadiusMeters] of a real spot with a good GPS fix.
 */
@Composable
fun ActiveHuntScreen(
    activeHuntState: UiState<Hunt?>,
    explorerLocation: ExplorerLocation,
    defaultLanguageCode: String,
    curfewStatus: CurfewStatus,
    photoCheckInState: PhotoCheckInState,
    onUnlockHint: (Hunt, Int) -> Unit,
    onVerifyPhoto: (Hunt, Int, Bitmap, ExplorerLocation?) -> Unit,
    onResetPhotoCheckIn: () -> Unit,
    onBackToExploreTab: () -> Unit,
    /** The open hunt's game time ended: close it and say why. */
    onHuntTimeOver: (String) -> Unit = {},
    /** "huntId_index" of check-ins saved offline, waiting for internet. */
    pendingKeys: Set<String> = emptySet(),
    online: Boolean = true,
    currentUserId: String = "",
    onChooseRoute: (Hunt, HuntRoute) -> Unit = { _, _ -> },
    onAnswerAasPass: (Hunt, Int, String) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    // Saveable: the camera is another app, and Android may rebuild this screen while it's open.
    var selectedSpotIndex by rememberSaveable { mutableIntStateOf(0) }
    var displayLang by remember(defaultLanguageCode) {
        mutableStateOf(PreferredLanguage.safeFrom(defaultLanguageCode))
    }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    /** The stop and GPS fix when the camera opened (the player was at the place then). */
    var cameraSpotIndex by rememberSaveable { mutableIntStateOf(-1) }
    var cameraFix by rememberSaveable { mutableStateOf<List<Double>?>(null) }
    /** A photo that came back before the hunt reloaded (screen rebuilt): sent once it's there. */
    var waitingPhoto by remember { mutableStateOf<Triple<Int, Bitmap, ExplorerLocation?>?>(null) }
    var cameraNotice by remember { mutableStateOf<String?>(null) }

    // Live GPS while this screen is open (garam-thanda + geofence). Debug presets fall back
    // to the chosen location so the flow can be tried at a desk.
    var liveFix by remember { mutableStateOf<ExplorerLocation?>(null) }
    // Precise location is required here: "approximate" is km-wide and the camera would never unlock.
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val preciseLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result -> hasLocationPermission = result[Manifest.permission.ACCESS_FINE_LOCATION] == true }
    LaunchedEffect(hasLocationPermission) {
        if (!hasLocationPermission) return@LaunchedEffect
        try {
            LocationHelper.locationUpdates(context).collect { loc ->
                liveFix = ExplorerLocation(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    localityName = explorerLocation.localityName,
                    fromGps = true,
                    accuracyMeters = if (loc.hasAccuracy()) loc.accuracy.toDouble() else null,
                    isMock = LocationHelper.isMockFix(loc),
                )
            }
        } catch (_: SecurityException) {
            liveFix = null
        }
    }
    val fix: ExplorerLocation? = liveFix
        ?: explorerLocation.takeIf { it.isKnown && (it.fromGps || BuildConfig.DEBUG) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraPath?.let(::File)
        pendingCameraPath = null
        if (file == null) return@rememberLauncherForActivityResult
        // Decode into memory, then delete the file at once: photos are never kept on the phone.
        val bmp = if (success) decodeBitmap(file) else null
        file.delete()
        val idx = cameraSpotIndex.takeIf { it >= 0 } ?: selectedSpotIndex
        val shotFix = cameraFix?.let { f ->
            ExplorerLocation(
                latitude = f[0], longitude = f[1], localityName = explorerLocation.localityName,
                fromGps = f[4] > 0.5, accuracyMeters = f[2].takeIf { it >= 0 }, isMock = f[3] > 0.5,
                district = explorerLocation.district, state = explorerLocation.state,
            )
        } ?: fix
        cameraSpotIndex = -1
        cameraFix = null
        if (bmp != null) {
            val hunt = (activeHuntState as? UiState.Success)?.data
            if (hunt != null) onVerifyPhoto(hunt, idx, bmp, shotFix) else waitingPhoto = Triple(idx, bmp, shotFix)
        }
    }
    LaunchedEffect(activeHuntState, waitingPhoto) {
        val w = waitingPhoto ?: return@LaunchedEffect
        val hunt = (activeHuntState as? UiState.Success)?.data ?: return@LaunchedEffect
        waitingPhoto = null
        onVerifyPhoto(hunt, w.first, w.second, w.third)
    }

    val launchCamera = {
        val file = createTempCheckInFile(context)
        pendingCameraPath = file.absolutePath
        cameraSpotIndex = selectedSpotIndex
        cameraFix = fix?.let { listOf(it.latitude, it.longitude, it.accuracyMeters ?: -1.0, if (it.isMock) 1.0 else 0.0, if (it.fromGps) 1.0 else 0.0) }
        takePictureLauncher.launch(
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera() else cameraNotice = context.getString(R.string.camera_permission_rationale)
    }

    // Leftovers from a crash or a killed camera app.
    LaunchedEffect(Unit) { clearCheckinCache(context) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (activeHuntState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is UiState.Error -> Text(
                text = activeHuntState.message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.widthIn(max = 560.dp).padding(24.dp)
            )
            is UiState.Success -> {
                val hunt = activeHuntState.data
                if (hunt == null || hunt.spots.isEmpty()) {
                    NoActiveHunt(onBackToExploreTab)
                    return@Box
                }
                // Time-bound games: the moment the game time ends, the hunt leaves the screen.
                val clock = com.gullyhunt.app.ui.components.rememberMinuteClock()
                if (hunt.isExpired(clock)) {
                    LaunchedEffect(hunt.id) { onHuntTimeOver(hunt.id); onBackToExploreTab() }
                    NoActiveHunt(onBackToExploreTab)
                    return@Box
                }
                val firstOpen = hunt.spots.indexOfFirst { !it.spotCompleted }.let { if (it < 0) hunt.spots.lastIndex else it }
                val huntFinished = hunt.status == "COMPLETED" || hunt.spots.all { it.spotCompleted }

                // Open the current stop when a hunt is opened or a stop gets completed.
                LaunchedEffect(hunt.id, hunt.completedSpots) {
                    selectedSpotIndex = firstOpen
                    onResetPhotoCheckIn()
                }

                val safeIdx = selectedSpotIndex.coerceIn(0, hunt.spots.lastIndex)
                val spot = hunt.spots[safeIdx]
                val target = if (spot.isChallenge) null else LatLng(spot.latitude, spot.longitude)
                val player = fix?.let { LatLng(it.latitude, it.longitude) }
                val distance = if (target != null && player != null) haversine(player, target) else null
                val block = checkinBlock(player, fix?.accuracyMeters, target, curfewStatus.curfewActive && !hunt.isHome, mockLocation = fix?.isMock == true)
                val showEn = displayLang != PreferredLanguage.HI
                val showHi = displayLang != PreferredLanguage.EN
                // Aas Pass (from home): riddles with choices instead of the walk + camera.
                val dualRoute = (hunt.mode == "SOLO" || hunt.mode == "TEAM") && hunt.spots.any { it.aasOptions.isNotEmpty() }
                val needsRoute = dualRoute && !hunt.hasRouteFor(currentUserId) && hunt.status != "COMPLETED"
                val aas = spot.aasStage() != null && (spot.isQuizOnly || (dualRoute && hunt.routeOf(currentUserId) == HuntRoute.AAS_PASS))

                LazyColumn(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(HuntMode.safeFrom(hunt.mode).labelRes).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.hunt_progress, hunt.completedSpots, hunt.spotCount, hunt.totalPointsEarned),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NeemEmerald
                                )
                            }
                            Text(text = hunt.title, style = MaterialTheme.typography.headlineMedium)
                        }
                    }

                    // Time-bound games: time left, or that this hunt has ended (owner, 30 Nov 2026).
                    item { com.gullyhunt.app.ui.components.HuntTimeCard(hunt) }

                    if (hunt.joinCode.isNotBlank() && !hunt.isExpired()) {
                        item { InviteCard(hunt, context) }
                    }

                    // Stop picker: every stop can be opened, in any order, so a player never gets
                    // stuck on one riddle (owner, 29 Nov 2026; BuildConfig.UNLOCK_ALL_STOPS, true in
                    // all builds). Each stop still needs its own geofence + photo check.
                    item {
                        RoutePath(
                            count = hunt.spots.size,
                            selected = safeIdx,
                            isDone = { hunt.spots[it].spotCompleted },
                            isPending = { "${hunt.id}_$it" in pendingKeys },
                            isOpen = { BuildConfig.UNLOCK_ALL_STOPS || it <= firstOpen },
                            onSelect = {
                                selectedSpotIndex = it
                                onResetPhotoCheckIn()
                            },
                            finished = huntFinished,
                        )
                    }

                    if (huntFinished) {
                        item { HuntDoneCard(hunt, onNewHunt = onBackToExploreTab) }
                    }

                    item {
                        // Scrolls sideways instead of breaking words on narrow screens / large text.
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PreferredLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = displayLang == lang,
                                    onClick = { displayLang = lang },
                                    label = { Text(lang.displayLabel, maxLines = 1, softWrap = false) },
                                )
                            }
                        }
                    }

                    // Hint 3: the map, showing only this stop (and the player), never the route.
                    if (needsRoute) {
                        item { ChooseRouteCard(locationOpen = !curfewStatus.curfewActive, onChoose = { onChooseRoute(hunt, it) }) }
                    }

                    if (!aas && spot.hintLevel >= 3L && !spot.isChallenge && !spot.spotCompleted) {
                        item {
                            if (BuildConfig.GOOGLE_MAPS_API_KEY.isNotBlank()) {
                                HintMapCard(
                                    spot = MapsLatLng(spot.latitude, spot.longitude),
                                    player = player?.let { MapsLatLng(it.lat, it.lng) },
                                )
                            } else {
                                // No Maps key: schematic only (start + this stop). Never used with
                                // Google place data, since there is then no Google source either.
                                WalkingLoopMapCard(
                                    hunt = hunt.copy(spots = listOf(spot)),
                                    selectedSpotIndex = 0,
                                    onSelectSpot = {}
                                )
                            }
                        }
                    }

                    if (!aas && !hasLocationPermission && !spot.isChallenge && !spot.spotCompleted) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.error_precise_location), style = MaterialTheme.typography.bodyMedium)
                                    Button(onClick = {
                                        preciseLocationLauncher.launch(
                                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                        )
                                    }) { Text(stringResource(R.string.allow_precise_location)) }
                                }
                            }
                        }
                    }

                    if (!online) {
                        item { OfflineCard(online = false, pendingCount = pendingKeys.count { it.startsWith(hunt.id + "_") }) }
                    }

                    // The creator of a friend hunt sees it, but plays nothing (and earns nothing).
                    val creatorView = hunt.isFriend && hunt.creatorUid == currentUserId
                    if (creatorView) {
                        item {
                            Surface(shape = MaterialTheme.shapes.medium, color = IndigoSecondary.copy(alpha = 0.1f), modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.friend_creator_view, hunt.joinCode), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                            }
                        }
                    }

                    if (aas && !needsRoute && !creatorView) item {
                        AasPassCard(hunt, spot, safeIdx, showEn, showHi, onPick = { onAnswerAasPass(hunt, safeIdx, it) })
                    } else if (!needsRoute) item {
                        StopCard(
                            creatorView = creatorView,
                            hunt = hunt,
                            isPending = "${hunt.id}_$safeIdx" in pendingKeys,
                            spot = spot,
                            spotIndex = safeIdx,
                            distance = distance,
                            player = player,
                            block = block,
                            showEn = showEn,
                            showHi = showHi,
                            photoCheckInState = photoCheckInState,
                            cameraNotice = cameraNotice,
                            onUnlockHint = onUnlockHint,
                            onTakePhoto = {
                                cameraNotice = null
                                val hasCam = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasCam) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoActiveHunt(onBackToExploreTab: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Filled.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.no_active_hunt_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.no_active_hunt_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Button(onClick = onBackToExploreTab) { Text(stringResource(R.string.go_to_home)) }
    }
}

@Composable
private fun InviteCard(hunt: Hunt, context: Context) {
    Surface(shape = MaterialTheme.shapes.medium, color = IndigoSecondary.copy(alpha = 0.1f), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.team_code, hunt.joinCode),
                    style = MaterialTheme.typography.titleMedium,
                    color = IndigoSecondary
                )
                Text(
                    stringResource(R.string.team_members, hunt.memberUids.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // The code stops working when the game time ends.
                com.gullyhunt.app.core.HuntTtl.minutesLeft(hunt.expiresAtMillis, com.gullyhunt.app.ui.components.rememberMinuteClock())?.let { left ->
                    Text(
                        stringResource(R.string.team_code_valid, com.gullyhunt.app.ui.components.durationText(left)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val shareText = stringResource(R.string.team_share_text, hunt.joinCode)
            val shareTitle = stringResource(R.string.team_invite)
            Button(onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(Intent.createChooser(intent, shareTitle))
            }) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(shareTitle)
            }
        }
    }
}

@Composable
private fun StopCard(
    creatorView: Boolean,
    hunt: Hunt,
    isPending: Boolean,
    spot: HuntSpot,
    spotIndex: Int,
    distance: Double?,
    player: LatLng?,
    block: CheckinBlock?,
    showEn: Boolean,
    showHi: Boolean,
    photoCheckInState: PhotoCheckInState,
    cameraNotice: String?,
    onUnlockHint: (Hunt, Int) -> Unit,
    onTakePhoto: () -> Unit,
) {
    val category = SpotCategory.safeFrom(spot.category)
    // The kind of place is part of the answer: shown after hint 1 or check-in.
    val typeKnown = spot.isChallenge || spot.spotCompleted || spot.hintLevel >= 1L
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (typeKnown) categoryIcon(category) else Icons.Filled.Explore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (typeKnown) stringResource(R.string.stop_label_type, spot.orderIndex, stringResource(category.labelRes))
                            else stringResource(R.string.stop_label, spot.orderIndex),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (spot.isChallenge) stringResource(R.string.photo_challenge)
                            else if (spot.nameRevealed()) (if (showEn && !showHi) Roman.of(spot.name) else spot.name).ifBlank { stringResource(category.labelRes) }
                            else stringResource(R.string.mystery_place),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (spot.spotCompleted) NeemEmerald.copy(alpha = 0.14f) else MarigoldTertiary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (spot.spotCompleted) stringResource(R.string.verified_badge)
                        else stringResource(R.string.points_badge, spot.points),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (spot.spotCompleted) NeemEmerald else MarigoldTertiary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // The riddle, big: it's the game.
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(if (spot.isChallenge) R.string.find_label else R.string.riddle_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val both = showHi && showEn
                    val big = if (both) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall
                    if (showHi) Text(spot.riddleHi, style = big)
                    if (showEn && (!showHi || spot.riddleEn != spot.riddleHi)) Text(Roman.of(spot.riddleEn), style = if (both) MaterialTheme.typography.bodyLarge else big)
                }
            }

            // Garam-thanda gauge (bands only, never the exact distance).
            if (!spot.isChallenge && !spot.spotCompleted) {
                val w = distance?.let { Warmth.of(it) }
                WarmthMeter(
                    warmth = w,
                    label = when {
                        w == null -> stringResource(R.string.warmth_waiting_gps)
                        showHi && !showEn -> w.hi
                        showEn && !showHi -> w.en
                        else -> "${w.hi} / ${w.en}"
                    },
                )
            }


            SafetyNote(category, spot.isChallenge, hunt.isHome)

            if (!creatorView && !spot.spotCompleted && hunt.status != "COMPLETED") {
                Hints(hunt, spot, spotIndex, player, distance, showEn, showHi, onUnlockHint)
            }

            if (spot.spotCompleted) {
                Surface(shape = MaterialTheme.shapes.medium, color = NeemEmerald.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = NeemEmerald)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.checked_in), style = MaterialTheme.typography.titleMedium, color = NeemEmerald)
                            if (spot.aiFeedback.isNotBlank()) Text(spot.aiFeedback, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else if (creatorView) {
                Unit
            } else if (isPending) {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.checkin_queued), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                }
            } else {
                CheckinResult(photoCheckInState, showEn, showHi)
                if (cameraNotice != null) {
                    Text(cameraNotice, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                if (block != null) {
                    Text(
                        text = when (block) {
                            CheckinBlock.CURFEW -> stringResource(R.string.curfew_subtitle)
                            CheckinBlock.NO_FIX -> stringResource(R.string.checkin_no_fix)
                            CheckinBlock.GPS_INACCURATE -> stringResource(R.string.checkin_gps_inaccurate)
                            CheckinBlock.MOCK_LOCATION -> stringResource(R.string.checkin_mock_location)
                            CheckinBlock.TOO_FAR -> distance?.let {
                                val b = DistanceBand.of(it)
                                stringResource(R.string.checkin_too_far_band, if (isEnglishUi()) b.en else b.hi, Engine.checkinRadiusMeters.toInt())
                            } ?: stringResource(R.string.checkin_too_far, Engine.checkinRadiusMeters.toInt())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onTakePhoto,
                    enabled = block == null && photoCheckInState != PhotoCheckInState.Verifying,
                    colors = ButtonDefaults.buttonColors(containerColor = TerracottaPrimary),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("camera_checkin_button")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.take_photo))
                }
            }
        }
    }
}

@Composable
private fun SafetyNote(category: SpotCategory, isChallenge: Boolean, isHome: Boolean = false) {
    val res = when {
        isHome -> R.string.safety_home
        isChallenge -> R.string.safety_challenge
        category in setOf(SpotCategory.TEMPLE, SpotCategory.MOSQUE, SpotCategory.CHURCH, SpotCategory.GURUDWARA) -> R.string.safety_religious
        category in setOf(SpotCategory.WELL, SpotCategory.POND, SpotCategory.WATER_TANK) -> R.string.safety_water
        else -> R.string.safety_general
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(NeemEmerald.copy(alpha = 0.1f))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Shield, contentDescription = null, tint = NeemEmerald, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(res), style = MaterialTheme.typography.bodyMedium, color = NeemEmerald)
    }
}

/** Hint 1: text clue. Hint 2: compass direction from where the player stands. Hint 3: map. */
@Composable
private fun Hints(
    hunt: Hunt,
    spot: HuntSpot,
    spotIndex: Int,
    player: LatLng?,
    distance: Double?,
    showEn: Boolean,
    showHi: Boolean,
    onUnlockHint: (Hunt, Int) -> Unit,
) {
    val band = distance?.let { DistanceBand.of(it) }
    val bandText = band?.let { if (isEnglishUi()) it.en else it.hi }
    val level = spot.hintLevel.toInt().coerceAtLeast(if (spot.hintUnlocked) 1 else 0)
    val reveal = rememberHintReveal(spotIndex, level)
    if (level >= 1) {
      Box {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MarigoldTertiary.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth().animateContentSize().hintShine(reveal.shine.value),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Lightbulb, contentDescription = null, tint = MarigoldTertiary,
                        modifier = Modifier.size(16.dp).graphicsLayer {
                            val p = reveal.pop.value
                            scaleX = 1f + 0.6f * p; scaleY = 1f + 0.6f * p; rotationZ = -18f * p
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.hint_n, 1), style = MaterialTheme.typography.labelMedium, color = MarigoldTertiary)
                }
                if (showHi) Text(spot.hintHi, style = MaterialTheme.typography.bodyMedium)
                if (showEn) Text(spot.hintEn, style = MaterialTheme.typography.bodyMedium)
                if (!spot.isChallenge && bandText != null) {
                    Text(stringResource(R.string.hint_distance, bandText), style = MaterialTheme.typography.bodyMedium)
                }
                if (level >= 2 && !spot.isChallenge) {
                    Text(
                        stringResource(R.string.hint_n, 2), style = MaterialTheme.typography.labelMedium, color = MarigoldTertiary,
                        modifier = Modifier.graphicsLayer { if (reveal.newLevel == 2) alpha = reveal.fade.value },
                    )
                    val d = player?.let { Direction.between(it, LatLng(spot.latitude, spot.longitude)) }
                    Text(
                        text = if (d == null) stringResource(R.string.warmth_waiting_gps)
                        else stringResource(R.string.hint_direction_band, if (isEnglishUi()) d.en else d.hi, bandText ?: "?"),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.graphicsLayer { if (reveal.newLevel == 2) alpha = reveal.fade.value },
                    )
                }
            }
        }
        // What the hint cost floats up and fades (honest feedback, not a reward).
        reveal.cost?.let { cost ->
            if (reveal.float.value < 1f) {
                Text(
                    "−$cost",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 6.dp).graphicsLayer {
                        val t = reveal.float.value
                        translationY = -28.dp.toPx() * t
                        alpha = 1f - t
                    },
                )
            }
        }
      }
    }
    // Challenges have no place, so only hint 1 makes sense there.
    val maxLevel = if (spot.isChallenge) 1 else PlayRules.maxHintLevel
    if (level < maxLevel) {
        OutlinedButton(
            onClick = { onUnlockHint(hunt, spotIndex) },
            modifier = Modifier.fillMaxWidth().testTag("unlock_hint_button")
        ) {
            Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = MarigoldTertiary)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    if (level + 1 == 3) R.string.hint_unlock_map else R.string.hint_unlock,
                    level + 1,
                    PlayRules.hintCosts[level],
                )
            )
        }
    }
}

@Composable
private fun CheckinResult(state: PhotoCheckInState, showEn: Boolean, showHi: Boolean) {
    when (state) {
        PhotoCheckInState.Verifying -> Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.verifying))
        }
        is PhotoCheckInState.Verified -> Feedback(
            title = stringResource(R.string.verified_points, state.pointsAwarded),
            hi = state.result.feedbackHi, en = state.result.feedbackEn, showEn = showEn, showHi = showHi, good = true
        )
        is PhotoCheckInState.Rejected -> Feedback(
            title = stringResource(R.string.not_verified),
            hi = state.result.feedbackHi, en = state.result.feedbackEn, showEn = showEn, showHi = showHi, good = false
        )
        is PhotoCheckInState.Error -> Text(state.message.asString(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        is PhotoCheckInState.Queued -> Text(
            stringResource(if (state.offline) R.string.checkin_queued else R.string.checkin_queued_ai_busy),
            style = MaterialTheme.typography.bodyMedium,
        )
        PhotoCheckInState.Idle -> Unit
    }
}

@Composable
private fun Feedback(title: String, hi: String, en: String, showEn: Boolean, showHi: Boolean, good: Boolean) {
    val color = if (good) NeemEmerald else MaterialTheme.colorScheme.error
    Surface(shape = MaterialTheme.shapes.medium, color = color.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = color)
            if (showHi && hi.isNotBlank()) Text(hi, style = MaterialTheme.typography.bodyMedium)
            if (showEn && en.isNotBlank()) Text(en, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun categoryIcon(category: SpotCategory): ImageVector = when (category) {
    SpotCategory.TEMPLE, SpotCategory.MOSQUE, SpotCategory.CHURCH, SpotCategory.GURUDWARA,
    SpotCategory.PANCHAYAT_BHAWAN, SpotCategory.STATUE -> Icons.Filled.AccountBalance
    SpotCategory.WELL, SpotCategory.HAND_PUMP, SpotCategory.POND, SpotCategory.WATER_TANK -> Icons.Filled.WaterDrop
    SpotCategory.SCHOOL -> Icons.Filled.School
    SpotCategory.SHOP -> Icons.Filled.Storefront
    SpotCategory.TREE, SpotCategory.PLAYGROUND -> Icons.Filled.Forest
    SpotCategory.BUS_STOP -> Icons.Filled.DirectionsBus
    SpotCategory.CHALLENGE -> Icons.Filled.PhotoCamera
    SpotCategory.OTHER, SpotCategory.HERITAGE -> Icons.Filled.Explore
}

private fun checkinDir(context: Context) = File(context.cacheDir, "checkins")

private fun createTempCheckInFile(context: Context): File {
    val dir = checkinDir(context).apply { mkdirs() }
    return File(dir, "checkin_${System.currentTimeMillis()}.jpg")
}

/** Deletes check-in photos left behind by a crash; skips a capture that may be in progress. */
private fun clearCheckinCache(context: Context) {
    val cutoff = System.currentTimeMillis() - 10 * 60_000L
    checkinDir(context).listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
}

private fun decodeBitmap(file: File): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.isMutableRequired = true
        }
    } else {
        BitmapFactory.decodeFile(file.absolutePath)
    }
} catch (_: Exception) {
    null
}

/**
 * Stops as a path: done (green tick) — current (big, ringed) — locked (outlined) — finish flag.
 * Each open stop can be tapped.
 */
@Composable
private fun RoutePath(
    count: Int,
    selected: Int,
    isDone: (Int) -> Boolean,
    isPending: (Int) -> Boolean,
    isOpen: (Int) -> Boolean,
    onSelect: (Int) -> Unit,
    finished: Boolean = false,
) {
    // Every stop and the flag fit on one line, whatever the count (Expand has 10): the circles
    // shrink to share the width instead of pushing the last stop off screen.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val slot = maxWidth / (count + 1)
    val base = minOf(40.dp, slot - 3.dp).coerceAtLeast(24.dp)
    val big = minOf(48.dp, base * 1.2f)
    val small = base < 34.dp
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) {
            val done = isDone(i)
            val current = i == selected
            val open = isOpen(i)
            val size = if (current) big else base
            val bg = when {
                done -> NeemEmerald
                current -> TerracottaPrimary
                else -> MaterialTheme.colorScheme.surface
            }
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = bg,
                border = if (!done && !current) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.outline) else null,
                shadowElevation = if (current) 4.dp else 0.dp,
                modifier = Modifier
                    .size(size)
                    .then(if (open) Modifier.clickable { onSelect(i) } else Modifier)
                    .testTag("stop_node_$i")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when {
                        done -> Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.stop_label, i + 1), tint = Color.White, modifier = Modifier.size(if (small) 16.dp else 22.dp))
                        isPending(i) -> Icon(Icons.Filled.HourglassTop, contentDescription = stringResource(R.string.stop_label, i + 1), tint = if (current) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(if (small) 15.dp else 20.dp))
                        else -> Text(
                            "${i + 1}",
                            style = when {
                                small -> if (current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium
                                current -> MaterialTheme.typography.titleLarge
                                else -> MaterialTheme.typography.titleMedium
                            },
                            maxLines = 1, softWrap = false,
                            color = if (current) Color.White else if (open) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Box(
                Modifier.weight(1f).height(4.dp)
                    .background(if (done) NeemEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            )
        }
        FinishFlag(finished, size = base)
    }
    }
}

@Composable
private fun ChooseRouteCard(locationOpen: Boolean, onChoose: (HuntRoute) -> Unit) {
    var route by remember { mutableStateOf(if (locationOpen) HuntRoute.LOCATION else HuntRoute.AAS_PASS) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.route_choose_team), style = MaterialTheme.typography.bodyMedium)
            RoutePicker(route, locationOpen, onPick = { route = it }, showTitle = false)
            Button(onClick = { onChoose(route) }, modifier = Modifier.fillMaxWidth().testTag("route_confirm")) {
                Text(stringResource(R.string.route_confirm))
            }
        }
    }
}

/** One stop on the Aas Pass route: the riddle and the choices still left. */
@Composable
private fun AasPassCard(hunt: Hunt, spot: HuntSpot, spotIndex: Int, showEn: Boolean, showHi: Boolean, onPick: (String) -> Unit) {
    val stage = spot.aasStage() ?: return
    val en = showEn && !showHi
    // Seen once on screen = not offered again while fresh ones are left (any game).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(stage.riddleHi) {
        if (stage.kind == AasPassKind.PAHELI && stage.riddleHi.isNotBlank()) {
            com.gullyhunt.app.core.PaheliMemory(ctx).markSeen(listOf(com.gullyhunt.play.paheliIdOf(stage.riddleHi)))
        }
    }
    fun label(o: String) = when (stage.kind) {
        AasPassKind.TYPE -> SpotType.entries.firstOrNull { it.name == o }?.let { if (en) typeNameEn(it) else typeNameHi(it) } ?: o
        AasPassKind.DIRECTION -> com.gullyhunt.play.Direction.entries.firstOrNull { it.name == o }?.let { if (en) it.en.replaceFirstChar(Char::uppercase) else it.hi } ?: o
        // Paheliyan: "हिंदी|English"; a friend's own "about me" answers show as typed.
        AasPassKind.PAHELI -> o.split('|').let { if (it.size == 2) (if (en) it[1] else it[0]) else o }
        // Many mapped places only have a Hindi name: English players read it in Roman letters.
        else -> if (en) Roman.of(o) else o
    }
    // Generic stages bring their own riddle; otherwise it's the stop's riddle (fits the answer).
    val riddleHi = stage.riddleHi.ifBlank { spot.riddleHi }
    val riddleEn = Roman.of(stage.riddleEn.ifBlank { spot.riddleEn })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var shaking by remember { mutableStateOf(false) }
    fun kindOf(o: String): String? = stage.optionKinds.getOrNull(stage.options.indexOf(o))
        ?.let { k -> SpotType.entries.firstOrNull { it.name == k } }?.let { if (en) typeNameEn(it) else typeNameHi(it) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(when { stage.kind == AasPassKind.PAHELI -> R.string.paheli_badge; stage.kind.isGaonQuiz || hunt.isFriend -> R.string.gaon_quiz_badge; else -> R.string.aas_badge }),
                    style = MaterialTheme.typography.labelMedium, color = IndigoSecondary, modifier = Modifier.weight(1f),
                )
                Text(stringResource(R.string.aas_stop_points, spotIndex + 1, spot.points), style = MaterialTheme.typography.labelMedium, color = NeemEmerald)
            }
            if (showHi && riddleHi.isNotBlank()) Text(riddleHi, style = MaterialTheme.typography.titleMedium)
            if (showEn && riddleEn.isNotBlank()) Text(riddleEn, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (spot.spotCompleted) {
                Text(stringResource(R.string.aas_solved, label(stage.answer)), style = MaterialTheme.typography.titleSmall, color = NeemEmerald)
                return@Column
            }
            // Gaon Quiz stages carry the whole question in their riddle text.
            if (!stage.kind.isGaonQuiz && stage.kind != AasPassKind.PAHELI && !(hunt.isFriend && stage.riddleHi.isNotBlank())) {
                Text(stringResource(if (stage.kind == AasPassKind.TYPE) R.string.aas_ask_type else R.string.aas_ask_name), style = MaterialTheme.typography.titleSmall)
            }
            if (stage.kind == AasPassKind.NAME && stage.showShape) {
                Text(stringResource(R.string.aas_shape, com.gullyhunt.play.nameShape(stage.answer)), style = MaterialTheme.typography.bodyMedium, color = MarigoldTertiary)
            }
            aasPassVisible(stage, spot.hintLevel.toInt()).forEach { o ->
                val shake = remember(o) { androidx.compose.animation.core.Animatable(0f) }
                val wrongFlash = shake.value != 0f
                OutlinedButton(
                    onClick = {
                        if (shaking) return@OutlinedButton
                        if (com.gullyhunt.play.aasPassCorrect(stage, o)) onPick(o) else {
                            shaking = true
                            scope.launch {
                                // "No-no" shake, then the answer goes (and a wrong choice is removed).
                                for (dx in listOf(14f, -12f, 10f, -8f, 5f, 0f)) shake.animateTo(dx, androidx.compose.animation.core.tween(55))
                                shake.snapTo(0f)
                                shaking = false
                                onPick(o)
                            }
                        }
                    },
                    colors = if (wrongFlash) androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.error,
                    ) else androidx.compose.material3.ButtonDefaults.outlinedButtonColors(),
                    border = if (wrongFlash) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.error) else androidx.compose.material3.ButtonDefaults.outlinedButtonBorder(true),
                    modifier = Modifier.fillMaxWidth().testTag("aas_option").graphicsLayer { translationX = shake.value.dp.toPx() },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label(o), maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (stage.kind == AasPassKind.NAME || stage.kind == AasPassKind.NEAREST) kindOf(o)?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Text(stringResource(R.string.aas_rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The finish flag: grey until every stop is done, then it pops in green and keeps glowing. */
@Composable
private fun FinishFlag(finished: Boolean, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val pop by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (finished) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 180f),
        label = "flagPop",
    )
    val glow = androidx.compose.animation.core.rememberInfiniteTransition(label = "flagGlow")
    val pulse by glow.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween<Float>(1400), androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "flagPulse",
    )
    Box(Modifier.size(size * 1.3f), contentAlignment = Alignment.Center) {
        if (finished) {
            // Expanding ring behind the flag.
            Box(
                Modifier.size(size * 1.3f).graphicsLayer { scaleX = 0.8f + 0.5f * pulse; scaleY = 0.8f + 0.5f * pulse; alpha = (1f - pulse) * 0.6f }
                    .background(MarigoldTertiary, androidx.compose.foundation.shape.CircleShape)
            )
        }
        Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = if (finished) NeemEmerald else MaterialTheme.colorScheme.surface,
            border = if (finished) androidx.compose.foundation.BorderStroke(2.dp, MarigoldTertiary)
            else androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = if (finished) 4.dp else 0.dp,
            modifier = Modifier.size(if (finished) size * 1.15f else size)
                .graphicsLayer { if (finished) { scaleX = 0.6f + 0.4f * pop; scaleY = 0.6f + 0.4f * pop; rotationZ = (1f - pop) * -30f } }
                .testTag("finish_flag"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Flag,
                    contentDescription = if (finished) stringResource(R.string.hunt_done_title) else null,
                    tint = if (finished) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (finished) size * 0.6f else size / 2),
                )
            }
        }
    }
}

@Composable
private fun HuntDoneCard(hunt: Hunt, onNewHunt: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = NeemEmerald.copy(alpha = 0.12f), border = androidx.compose.foundation.BorderStroke(1.5.dp, NeemEmerald), modifier = Modifier.fillMaxWidth().testTag("hunt_done_card")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.hunt_done_title), style = MaterialTheme.typography.titleLarge, color = NeemEmerald)
            Text(stringResource(R.string.hunt_done_detail, hunt.spots.size, hunt.totalPointsEarned), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onNewHunt, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.hunt_done_new)) }
        }
    }
}


/** Animation state for a newly unlocked hint (only when the level goes up while watching). */
private class HintReveal(
    val shine: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val pop: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val fade: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    val float: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
) {
    var newLevel by mutableStateOf(0)
    var cost by mutableStateOf<Long?>(null)
}

@Composable
private fun rememberHintReveal(spotIndex: Int, level: Int): HintReveal {
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val animationsOn = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val reveal = remember(spotIndex) {
        HintReveal(
            androidx.compose.animation.core.Animatable(1f), androidx.compose.animation.core.Animatable(0f),
            androidx.compose.animation.core.Animatable(1f), androidx.compose.animation.core.Animatable(1f),
        )
    }
    // The level when this stop was first shown: reopening a stop doesn't replay old reveals.
    var seen by remember(spotIndex) { mutableIntStateOf(level) }
    LaunchedEffect(spotIndex, level) {
        if (level <= seen) { seen = level; return@LaunchedEffect }
        seen = level
        reveal.newLevel = level
        // The cost is shown on the race card (HintRevealToast), not here as well.
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        if (!animationsOn) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { reveal.shine.snapTo(0f); reveal.shine.animateTo(1f, androidx.compose.animation.core.tween(900)) }
            launch {
                reveal.pop.snapTo(0f)
                reveal.pop.animateTo(1f, androidx.compose.animation.core.tween(160))
                reveal.pop.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.3f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
            }
            launch { reveal.fade.snapTo(0f); reveal.fade.animateTo(1f, androidx.compose.animation.core.tween(500, delayMillis = 150)) }
            launch { reveal.float.snapTo(0f); reveal.float.animateTo(1f, androidx.compose.animation.core.tween(1100)) }
        }
    }
    return reveal
}

/** A golden band sweeping across the hint card once ([t] 0 → 1); nothing when t ≥ 1. */
private fun Modifier.hintShine(t: Float): Modifier = if (t >= 1f) this else drawWithContent {
    drawContent()
    val w = size.width
    val x = -w * 0.4f + (w * 1.8f) * t
    drawRect(
        brush = Brush.linearGradient(
            listOf(Color.Transparent, Color(0x88FDE68A), Color(0xCCFBBF24), Color(0x88FDE68A), Color.Transparent),
            start = androidx.compose.ui.geometry.Offset(x - w * 0.25f, 0f),
            end = androidx.compose.ui.geometry.Offset(x + w * 0.25f, size.height),
        ),
    )
}
