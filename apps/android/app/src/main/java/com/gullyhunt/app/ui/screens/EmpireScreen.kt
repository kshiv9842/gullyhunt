package com.gullyhunt.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gullyhunt.app.R
import com.gullyhunt.app.core.ExplorerLocation
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.ui.components.FullScreenDialogWindow
import com.gullyhunt.app.ui.components.awardEntrance
import com.gullyhunt.app.ui.components.ImpactBurst
import com.gullyhunt.app.ui.components.KavachShield
import com.gullyhunt.app.ui.components.RoyalGold
import com.gullyhunt.app.ui.components.RoyalGoldDark
import com.gullyhunt.app.ui.components.RoyalGoldLight
import com.gullyhunt.app.ui.components.RoyalMaroon
import com.gullyhunt.app.ui.components.RoyalRays
import com.gullyhunt.app.ui.components.impactShake
import com.gullyhunt.app.ui.components.isEnglishUi
import com.gullyhunt.app.ui.components.popInAfter
import com.gullyhunt.app.ui.components.rememberAwardClock
import com.gullyhunt.app.ui.components.rememberInAppCamera
import com.gullyhunt.app.ui.viewmodel.ClaimState
import com.gullyhunt.app.ui.viewmodel.EmpireMoment
import com.gullyhunt.app.ui.viewmodel.EmpireUi
import com.gullyhunt.app.ui.viewmodel.EmpireViewModel
import com.gullyhunt.app.ui.viewmodel.LandRow
import com.gullyhunt.engine.haversine
import com.gullyhunt.engine.LatLng
import com.gullyhunt.play.EmpireDifficulty
import com.gullyhunt.play.EmpireRank
import com.gullyhunt.play.Fanfare
import com.gullyhunt.play.LandStatus
import com.gullyhunt.play.royalChallenge
import com.gullyhunt.play.landNameVisible
import com.gullyhunt.play.Direction
import com.gullyhunt.play.DistanceBand
import java.io.File
import kotlin.math.cos

private val Parchment = Brush.radialGradient(listOf(Color(0xFFF3DFB2), Color(0xFFDDBB7E), Color(0xFFB98E4E)))
private val GoldText = Brush.verticalGradient(listOf(RoyalGoldLight, RoyalGold, Color(0xFFB8780B)))
private val GoldButton = Brush.verticalGradient(listOf(Color(0xFFFFE08A), RoyalGold, Color(0xFFC8901A)))
private val Ink = Color(0xFF3B0A0A)
private val Cream = Color(0xFFFFF3D6)
private val SoftGold = Color(0xFFE9C77B)
private val Wine = Color(0xFF7A1212)

private fun hex(c: String?): Color = runCatching { Color(android.graphics.Color.parseColor(c)) }.getOrDefault(Color(0xFF8B1A1A))

private fun rankName(r: EmpireRank, en: Boolean) = if (en) r.en.uppercase() else r.hi

/**
 * "Mera Rajya": the village map with every nearby land as a kavach, my rank, today's flag,
 * and at night the court (lands held today + home lamps).
 */
@Composable
fun EmpireScreen(
    vm: EmpireViewModel,
    playerName: String,
    locality: String,
    location: ExplorerLocation,
    homeLamps: List<Boolean>,
    onBack: () -> Unit,
    onStartHome: () -> Unit,
    /** A fresh GPS fix found here (the screen can open before Home has located the player). */
    onLocationFound: (ExplorerLocation) -> Unit = {},
) {
    val u by vm.ui.collectAsStateWithLifecycle()
    val claim by vm.claim.collectAsStateWithLifecycle()
    val moment by vm.moment.collectAsStateWithLifecycle()
    val en = isEnglishUi()
    var open by remember { mutableStateOf<String?>(null) }
    var saga by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var locating by remember { mutableStateOf(false) }
    fun hasLocationPermission() = listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
    // Get a GPS fix here; the view model loads the lands as soon as the location is known.
    fun locate() {
        if (locating) return
        scope.launch {
            locating = true
            com.gullyhunt.app.core.LocationHelper.fetchCurrentLocation(context)?.let(onLocationFound)
            locating = false
            if (!vm.hasLocation()) vm.load()
        }
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) locate() }
    fun retry() {
        when {
            vm.hasLocation() -> vm.load()
            hasLocationPermission() -> locate()
            else -> permissionLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    LaunchedEffect(Unit) {
        vm.load()
        if (!location.isKnown && hasLocationPermission()) locate()
    }

    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF6B1414), RoyalMaroon, Color(0xFF160303)), center = Offset(540f, 0f), radius = 2200f))) {
        // Centred and capped on tablets / landscape, so the kingdom doesn't stretch edge to edge.
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = RoyalGold) }
                Text(stringResource(R.string.empire_title), style = MaterialTheme.typography.titleLarge.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold)
            }
            RankHeader(u, playerName, en, onSaga = { saga = true })

            DifficultySelector(u, en, onPick = vm::selectDifficulty)

            if (u.night) NightCourt(u, homeLamps, onStartHome)

            when {
                u.loading || (locating && u.error != null) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = RoyalGold, modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.empire_loading), color = Cream)
                }
                u.error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(u.error!!.asString(), color = Color(0xFFFCA5A5))
                    OutlinedButton(onClick = ::retry, border = BorderStroke(1.5.dp, RoyalGold)) { Text(stringResource(R.string.empire_retry), color = RoyalGold) }
                }
                u.rows.isEmpty() -> Text(stringResource(R.string.empire_no_lands), color = Cream)
                else -> {
                    KingdomMap(u, locality, onTap = { open = it.land.landId })
                    StatsRow(u)
                    Text(stringResource(R.string.empire_lands_list), style = MaterialTheme.typography.titleMedium.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold)
                    u.rows.sortedBy { if (it.status == LandStatus.CLOSED) 1 else 0 }.forEach { row -> LandListRow(row, en) { open = row.land.landId } }
                }
            }
            Spacer(Modifier.height(8.dp))
            GoldCta(
                text = stringResource(R.string.empire_cta),
                enabled = u.rows.any { it.status == LandStatus.FREE },
                onClick = { u.rows.firstOrNull { it.status == LandStatus.FREE }?.let { open = it.land.landId } },
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    val row = u.rows.firstOrNull { it.land.landId == open }
    if (row != null) {
        LandSheet(row, u, vm, claim, location, en, onClose = { open = null; vm.clearClaimError() })
    }
    moment?.let { m ->
        RajTilakDialog(m, playerName, en, onClose = { vm.dismissMoment(); open = null })
    }
    if (saga) SagaDialog(u, playerName, en, onClose = { saga = false })
}

@Composable
private fun DifficultySelector(u: EmpireUi, en: Boolean, onPick: (EmpireDifficulty) -> Unit) {
    val names = mapOf(
        EmpireDifficulty.EASY to R.string.empire_difficulty_easy, EmpireDifficulty.MEDIUM to R.string.empire_difficulty_medium,
        EmpireDifficulty.HARD to R.string.empire_difficulty_hard, EmpireDifficulty.EXPAND to R.string.empire_difficulty_expand,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.empire_select_difficulty), style = MaterialTheme.typography.labelMedium, color = SoftGold)
        // Narrow phones or large text: 2 × 2 instead of 4 in a row, so names never get cut.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = if (maxWidth < 340.dp || LocalDensity.current.fontScale > 1.15f) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EmpireDifficulty.entries.chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { d ->
                            val on = u.difficulty == d
                            Surface(
                                onClick = { onPick(d) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (on) RoyalGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.04f),
                                border = BorderStroke(if (on) 2.dp else 1.dp, if (on) RoyalGold else RoyalGold.copy(alpha = 0.3f)),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(Modifier.padding(vertical = 7.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(stringResource(names.getValue(d)), fontWeight = FontWeight.ExtraBold, color = if (on) RoyalGoldLight else Cream, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(radiusText(d, en), style = MaterialTheme.typography.labelSmall, color = SoftGold, maxLines = 1)
                                    Text(rankName(d.crown, en), style = MaterialTheme.typography.labelSmall, color = if (on) RoyalGold else SoftGold.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun radiusText(d: EmpireDifficulty, en: Boolean): String {
    val m = d.radiusMeters.toInt()
    return if (m < 1000) (if (en) "$m m" else "$m मी") else (if (en) "${m / 1000} km" else "${m / 1000} किमी")
}

@Composable
private fun RankHeader(u: EmpireUi, name: String, en: Boolean, onSaga: () -> Unit) {
    val p = u.progress
    Surface(shape = RoundedCornerShape(18.dp), color = RoyalGold.copy(alpha = 0.08f), border = BorderStroke(1.5.dp, RoyalGold.copy(alpha = 0.55f))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KavachShield(Modifier.size(58.dp, 64.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.empire_kingdom_of, name).uppercase(), style = MaterialTheme.typography.labelMedium, color = SoftGold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    p.rank?.let { rankName(it, en) } ?: stringResource(R.string.empire_no_rank),
                    style = MaterialTheme.typography.headlineMedium.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold,
                )
                val next = p.next
                val (frac, label) = when (next) {
                    null -> 1f to stringResource(R.string.empire_all_done)
                    u.difficulty.crown -> (p.extraLands / 2f).coerceIn(0f, 1f) to stringResource(R.string.empire_next_crown, rankName(next, en), p.extraLands.coerceAtMost(2))
                    else -> (p.done.size / 4f) to stringResource(R.string.empire_next, rankName(next, en))
                }
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(7.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(7.dp).background(Brush.horizontalGradient(listOf(RoyalGold, Color(0xFFFF9F1C))), RoundedCornerShape(4.dp)))
                }
                Text(label, style = MaterialTheme.typography.labelSmall, color = SoftGold, modifier = Modifier.padding(top = 3.dp))
            }
            Surface(onClick = onSaga, shape = CircleShape, color = Color.Transparent, border = BorderStroke(1.5.dp, RoyalGold), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = stringResource(R.string.empire_saga_btn), tint = RoyalGold) }
            }
        }
    }
}

/** Parchment map in a gold frame; lands placed by their real direction and distance from me. */
@Composable
private fun KingdomMap(u: EmpireUi, locality: String, onTap: (LandRow) -> Unit) {
    val o = u.origin ?: return
    Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(RoyalGold, Color(0xFF9C6B10))), RoundedCornerShape(24.dp)).padding(5.dp)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Parchment, RoundedCornerShape(20.dp))) {
            val w = maxWidth; val h = maxHeight
            Canvas(Modifier.fillMaxSize()) {
                drawRoundRect(
                    Wine.copy(alpha = 0.35f), topLeft = Offset(10.dp.toPx(), 10.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width - 20.dp.toPx(), size.height - 20.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                )
                // "You are here" in the middle.
                drawCircle(Wine.copy(alpha = 0.18f), radius = 16.dp.toPx(), center = center)
                drawCircle(Wine, radius = 5.dp.toPx(), center = center)
            }
            Text(
                (if (locality.isNotBlank()) stringResource(R.string.empire_map_title, locality.substringBefore(",")) else stringResource(R.string.empire_map_title_plain)).uppercase(),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Wine,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val maxM = (u.rows.maxOfOrNull { it.land.meters } ?: 500).coerceAtLeast(200).toDouble()
            // Real direction and distance, then nudge markers apart so none sit on another.
            val pos = remember(u.rows.map { it.land.landId }, o) {
                val pts = u.rows.map { row ->
                    val dx = (row.land.spot.lng - o.lng) * 111_320.0 * cos(Math.toRadians(o.lat))
                    val dy = (row.land.spot.lat - o.lat) * 110_540.0
                    doubleArrayOf(0.5 + dx / maxM * 0.40, 0.5 - dy / maxM * 0.36)
                }
                repeat(80) {
                    for (i in pts.indices) for (j in i + 1 until pts.size) {
                        val ddx = pts[j][0] - pts[i][0]; val ddy = pts[j][1] - pts[i][1]
                        val ox = 0.20 - kotlin.math.abs(ddx); val oy = 0.14 - kotlin.math.abs(ddy)
                        if (ox > 0 && oy > 0) {
                            // Push along the axis that needs less movement.
                            if (ox / 0.20 < oy / 0.14) {
                                val m = ox / 2 * (if (ddx >= 0) 1 else -1)
                                pts[i][0] -= m; pts[j][0] += m
                            } else {
                                val m = oy / 2 * (if (ddy >= 0) 1 else -1)
                                pts[i][1] -= m; pts[j][1] += m
                            }
                        }
                    }
                    pts.forEach { it[0] = it[0].coerceIn(0.1, 0.9); it[1] = it[1].coerceIn(0.17, 0.78) }
                }
                pts.map { it[0].toFloat() to it[1].toFloat() }
            }
            u.rows.forEachIndexed { i, row ->
                val (fx, fy) = pos.getOrElse(i) { 0.5f to 0.5f }
                val big = row.isCapital
                val box = if (big) 54.dp else if (row.status == LandStatus.CLOSED) 30.dp else 42.dp
                Column(
                    Modifier.offset(x = w * fx - 44.dp, y = h * fy - box / 2).width(88.dp).clickable { onTap(row) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LandMarker(row, Modifier.size(box))
                    // Closed places stay quiet on the map (their names are in the list below).
                    if (row.status != LandStatus.CLOSED) Text(
                        if (landNameVisible(row.status)) row.land.spot.name else "?", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (row.status == LandStatus.FREE) Wine else Cream,
                        modifier = Modifier.background(
                            when (row.status) {
                                LandStatus.MINE, LandStatus.RIVAL -> hex(row.color)
                                else -> Color.White.copy(alpha = 0.85f)
                            }, RoundedCornerShape(6.dp),
                        ).padding(horizontal = 5.dp),
                    )
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth().background(Color(0xDD2A0707), RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Legend(hex(u.myColor), stringResource(R.string.empire_legend_mine))
                Legend(Color(0xFF1E3A8A), stringResource(R.string.empire_legend_rival))
                Legend(Color.Transparent, stringResource(R.string.empire_legend_free), dashed = true)
                Legend(Color(0xFFA8A29E), stringResource(R.string.empire_legend_closed))
            }
        }
    }
}

@Composable
private fun Legend(c: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(9.dp).background(c, RoundedCornerShape(2.dp)).then(if (dashed) Modifier.background(Color.Transparent).clickable(enabled = false) {} else Modifier)) {
            if (dashed) Canvas(Modifier.fillMaxSize()) { drawRect(Cream, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f)))) }
        }
        Text(label, fontSize = 10.sp, color = Cream, fontWeight = FontWeight.Bold)
    }
}

/** A kavach on the map, coloured by who holds it. */
@Composable
private fun LandMarker(row: LandRow, modifier: Modifier) {
    Canvas(modifier) {
        val shield = shieldPath()
        when (row.status) {
            LandStatus.MINE -> { drawPath(shield, hex(row.color)); drawPath(shield, RoyalGold, style = Stroke(3.dp.toPx())) }
            LandStatus.RIVAL -> { drawPath(shield, hex(row.color)); drawPath(shield, Color(0xFFDBEAFE), style = Stroke(2.dp.toPx())) }
            LandStatus.FREE -> {
                drawPath(shield, Color.White.copy(alpha = 0.55f))
                drawPath(shield, Wine, style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
            LandStatus.CLOSED -> { drawPath(shield, Color(0xFFA8A29E)); drawPath(shield, Color(0xFF78716C), style = Stroke(2.dp.toPx())) }
        }
        val icon = when {
            row.isCapital -> CROWN
            row.status == LandStatus.CLOSED -> LOCK
            row.status == LandStatus.FREE -> PLUS
            else -> FLAG
        }
        drawPath(scaledSvg(icon, 64f), if (row.status == LandStatus.FREE) Wine else if (row.status == LandStatus.CLOSED) Color(0xFFE7E5E4) else RoyalGoldLight)
    }
}

private const val CROWN = "M18 36 h28 l-3 -14 -7 6 -4 -11 -4 11 -7 -6 z"
private const val FLAG = "M24 46 V18 h2 v2 h14 l-4 6 4 6 h-14 v14 z"
private const val LOCK = "M24 30 h16 v14 h-16 z M27 30 v-5 a5 5 0 0 1 10 0 v5 h-2.5 v-5 a2.5 2.5 0 0 0 -5 0 v5 z"
private const val PLUS = "M30 22 h4 v8 h8 v4 h-8 v8 h-4 v-8 h-8 v-4 h8 z"
private const val SHIELD = "M32 3 L58 13 V34 C58 52 46 62 32 67 C18 62 6 52 6 34 V13 Z"

private fun DrawScope.scaledSvg(d: String, grid: Float): Path {
    val p = PathParser().parsePathString(d).toPath()
    p.transform(Matrix().apply { scale(size.width / grid, size.height / grid) })
    return p
}

private fun DrawScope.shieldPath(): Path {
    val p = PathParser().parsePathString(SHIELD).toPath()
    p.transform(Matrix().apply { scale(size.width / 64f, size.height / 70f) })
    return p
}

@Composable
private fun StatsRow(u: EmpireUi) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            u.held.toString() to stringResource(R.string.empire_stat_lands),
            (if (u.shieldMinutes > 0) "%d:%02d".format(u.shieldMinutes / 60, u.shieldMinutes % 60) else "–") to stringResource(R.string.empire_stat_shield),
            radiusText(u.difficulty, isEnglishUi()) to stringResource(R.string.empire_stat_radius),
        ).forEach { (v, k) ->
            Surface(shape = RoundedCornerShape(14.dp), color = RoyalGold.copy(alpha = 0.08f), border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.4f)), modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(v, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = RoyalGold)
                    Text(k, style = MaterialTheme.typography.labelSmall, color = SoftGold)
                }
            }
        }
    }
}

@Composable
private fun LandListRow(row: LandRow, en: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = Color.White.copy(alpha = 0.05f), border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.25f))) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LandMarker(row, Modifier.size(32.dp, 35.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (landNameVisible(row.status)) row.land.spot.name else stringResource(R.string.empire_mystery_land),
                    color = Cream, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (row.status) {
                        LandStatus.FREE -> stringResource(R.string.empire_status_free)
                        LandStatus.MINE -> stringResource(if (row.isCapital) R.string.empire_status_capital else R.string.empire_status_mine)
                        LandStatus.RIVAL -> stringResource(R.string.empire_status_rival)
                        LandStatus.CLOSED -> stringResource(R.string.empire_status_closed)
                    },
                    style = MaterialTheme.typography.bodySmall, color = SoftGold,
                )
            }
            if (row.shieldMinutes > 0 && (row.status == LandStatus.MINE || row.status == LandStatus.RIVAL)) {
                Text(stringResource(R.string.empire_shield_left, row.shieldMinutes / 60, row.shieldMinutes % 60), style = MaterialTheme.typography.labelSmall, color = Color(0xFF86EFAC))
            }
            Text(stringResource(R.string.empire_meters, row.land.meters), style = MaterialTheme.typography.labelSmall, color = SoftGold)
        }
    }
}

@Composable
private fun GoldCta(text: String, enabled: Boolean, onClick: () -> Unit, icon: @Composable (() -> Unit)? = null) {
    Box(
        Modifier.fillMaxWidth().height(58.dp)
            .background(if (enabled) GoldButton else Brush.verticalGradient(listOf(Color(0xFF6B5A3A), Color(0xFF4A3D26))), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon?.invoke()
            Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = if (enabled) Ink else Cream.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        }
    }
}

/** The land's page: royal challenge, shield, laws, and the camera. */
@Composable
private fun LandSheet(row: LandRow, u: EmpireUi, vm: EmpireViewModel, claim: ClaimState, location: ExplorerLocation, en: Boolean, onClose: () -> Unit) {
    val block = vm.blockText(row, u)
    val clue = remember(row.land.landId, u.dayKey) { royalChallenge(row.land, u.dayKey) }
    val camera = rememberInAppCamera { bmp -> vm.claim(row, bmp, location) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF6B1414), RoyalMaroon, Color(0xFF160303)), center = Offset(540f, 0f), radius = 2200f))) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = RoyalGold) }
                    Column {
                        Text(stringResource(R.string.empire_new_land), style = MaterialTheme.typography.labelMedium, color = SoftGold)
                        Text(
                            if (landNameVisible(row.status)) row.land.spot.name else stringResource(R.string.empire_mystery_land),
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = RoyalGold, maxLines = 2,
                        )
                    }
                }
                if (row.status != LandStatus.CLOSED) {
                    // The scroll: a riddle for this land, new every day.
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Column(
                            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFFF6E6BE), Color(0xFFE4C88C))), RoundedCornerShape(18.dp)).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(stringResource(R.string.empire_royal_challenge), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Wine)
                            Text("“${if (en) clue.riddleEn else clue.riddleHi}”", style = MaterialTheme.typography.titleLarge, color = Ink, textAlign = TextAlign.Center)
                            Text(stringResource(R.string.empire_challenge_note), style = MaterialTheme.typography.bodySmall, color = Color(0xFF6B3A10))
                            if (!landNameVisible(row.status)) Text(stringResource(R.string.empire_mystery_note), style = MaterialTheme.typography.bodySmall, color = Wine, textAlign = TextAlign.Center)
                        }
                        Box(Modifier.align(Alignment.TopCenter).offset(y = (-8).dp).fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(Color(0xFFB8860B), Color(0xFF7A5208))), RoundedCornerShape(8.dp)))
                        Box(Modifier.align(Alignment.BottomCenter).offset(y = 8.dp).fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(Color(0xFFB8860B), Color(0xFF7A5208))), RoundedCornerShape(8.dp)))
                    }
                    Surface(shape = RoundedCornerShape(18.dp), color = Color(0x33107A5A), border = BorderStroke(1.5.dp, Color(0xFF34D399))) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(52.dp).background(Brush.verticalGradient(listOf(Color(0xFF6EE7B7), Color(0xFF047857))), CircleShape), contentAlignment = Alignment.Center) {
                                Text("4h", color = Color.White, fontWeight = FontWeight.ExtraBold)
                            }
                            Column {
                                Text(stringResource(R.string.empire_shield_title), fontWeight = FontWeight.ExtraBold, color = Color(0xFFA7F3D0))
                                Text(stringResource(R.string.empire_shield_body), style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1FAE5))
                            }
                        }
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = RoyalGold.copy(alpha = 0.07f), border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.35f))) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.empire_laws), fontWeight = FontWeight.ExtraBold, color = RoyalGold)
                        listOf(R.string.empire_law1, R.string.empire_law2, R.string.empire_law3, R.string.empire_law4).forEach {
                            Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = Color(0xFFF3E3BD))
                        }
                    }
                }
                if (row.status != LandStatus.CLOSED && location.isKnown) {
                    val me = LatLng(location.latitude, location.longitude)
                    val there = LatLng(row.land.spot.lat, row.land.spot.lng)
                    val band = DistanceBand.of(haversine(me, there))
                    val dir = Direction.between(me, there)
                    Text(
                        stringResource(R.string.empire_where, if (en) band.en else band.hi, if (en) dir.en else dir.hi),
                        color = SoftGold, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!landNameVisible(row.status) && row.status != LandStatus.CLOSED) {
                    var hint by remember(row.land.landId) { mutableStateOf(false) }
                    if (hint) Text(if (en) clue.hintEn else clue.hintHi, color = Cream, style = MaterialTheme.typography.bodyMedium)
                    else OutlinedButton(onClick = { hint = true }, border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.6f))) {
                        Text(stringResource(R.string.empire_hint), color = RoyalGold)
                    }
                }
                when (claim) {
                    is ClaimState.Error -> Text(claim.message.asString(), color = Color(0xFFFCA5A5))
                    ClaimState.Verifying -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = RoyalGold, modifier = Modifier.size(20.dp)); Text(stringResource(R.string.empire_verifying), color = Cream)
                    }
                    ClaimState.Idle -> Unit
                }
                if (block != null) {
                    Surface(shape = RoundedCornerShape(14.dp), color = Color.White.copy(alpha = 0.06f)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = SoftGold)
                            Text(block.asString(), color = Cream)
                        }
                    }
                }
                Spacer(Modifier.weight(1f, fill = false))
                GoldCta(
                    text = stringResource(R.string.empire_raise),
                    enabled = block == null && claim != ClaimState.Verifying,
                    onClick = { vm.clearClaimError(); camera() },
                    icon = { Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = Ink) },
                )
            }
        }
    }
}

/** Raj Tilak: rays, the hero, the kavach falling on the drum hit, the rank, share. */
@Composable
private fun RajTilakDialog(m: EmpireMoment, name: String, en: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val impact = Fanfare.BIG.impactMs
    // A different tune and animation each time (unheard ones first).
    val pick = com.gullyhunt.app.ui.components.rememberAwardPick(m)
    val ms by rememberAwardClock(m, Fanfare.BIG, pick.tune)
    val title = m.rank?.let { rankName(it, en) } ?: stringResource(if (m.wholeDay) R.string.empire_whole_day else R.string.empire_flag_raised)
    val story = when {
        m.wholeDay -> stringResource(R.string.empire_story_whole, m.landName)
        else -> stringResource(R.string.empire_story_flag, m.landName)
    }
    val rankLine = m.rank?.let { stringResource(R.string.empire_story_rank, rankName(it, en)) }
    val place = listOf(m.district.ifBlank { null }, m.dayKey, "GullyHunt").filterNotNull().joinToString(" • ")
    val shareText = stringResource(R.string.empire_share_text, title)
    val kingdomLine = stringResource(R.string.empire_kingdom_of, name)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        Box(Modifier.fillMaxSize().background(Color(0xFF1A0303))) {
            RoyalRays(Modifier.fillMaxSize(), centerY = 0.3f)
            com.gullyhunt.app.ui.components.AwardParticles(pick.tune, ms, impact, Modifier.fillMaxSize())
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).impactShake(ms, impact).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.empire_moment_kicker), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = RoyalGold)
                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.TopCenter) {
                    Hero(Modifier.size(240.dp, 250.dp).graphicsLayer {
                        val k = (ms / 700f).coerceIn(0f, 1f)
                        alpha = k; translationY = (1f - k) * 60.dp.toPx()
                    })
                    ImpactBurst(ms, impact, Modifier.size(320.dp).offset(y = 70.dp))
                    KavachShield(Modifier.offset(y = 150.dp).size(124.dp, 136.dp).awardEntrance(pick.tune, ms, impact, fall = 470.dp))
                }
                Text(
                    title, style = MaterialTheme.typography.displayMedium.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, modifier = Modifier.popInAfter(ms, impact + 190f),
                )
                com.gullyhunt.app.ui.components.TuneDiscoveryLine(
                    pick, color = Cream, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).popInAfter(ms, impact + 400f),
                )
                Box(
                    Modifier.padding(top = 8.dp).popInAfter(ms, impact + 480f)
                        .background(Brush.verticalGradient(listOf(Color(0xFFB91C1C), Wine)), RoundedCornerShape(4.dp))
                        .padding(horizontal = 30.dp, vertical = 6.dp),
                ) { Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Cream) }
                val fade = ((ms - impact - 700f) / 500f).coerceIn(0f, 1f)
                Column(Modifier.graphicsLayer { alpha = fade }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(story, style = MaterialTheme.typography.bodyLarge, color = Color(0xFFFFE7B0), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                    rankLine?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = RoyalGold, fontWeight = FontWeight.Bold) }
                    Text(place, style = MaterialTheme.typography.bodySmall, color = SoftGold, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.empire_card_note), style = MaterialTheme.typography.labelSmall, color = Color(0xFFC9A86A), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    GoldCta(
                        text = stringResource(R.string.empire_share),
                        enabled = true,
                        // Never the place's name on the card: rank line or "X's kingdom" only.
                        onClick = { shareCard(context, title, name, rankLine ?: kingdomLine, place, shareText) },
                        icon = { Icon(Icons.Filled.Share, contentDescription = null, tint = Ink) },
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onClose, border = BorderStroke(1.5.dp, RoyalGold.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text(stringResource(R.string.empire_see), color = RoyalGold, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private const val HERO_CAPE = "M98 92 Q58 150 40 246 Q120 228 200 246 Q182 150 142 92 Z"
private const val HERO_FLAG = "M176 16 C196 10 212 24 232 16 L228 50 C208 58 194 44 172 50 Z"
private const val HERO_TURBAN = "M101 50 Q104 30 120 28 Q138 28 140 48 Q130 42 120 43 Q110 42 101 50 Z"
private const val HERO_PLUME = "M126 30 Q132 14 142 12 Q136 22 132 31 Z"
private const val HERO_BODY = "M94 96 Q120 84 146 96 L152 168 L88 168 Z M144 98 L170 58 L178 64 L156 108 Z M96 98 L78 136 L92 150 L100 132 Z M92 166 L82 244 L100 244 L118 190 L122 190 L140 244 L158 244 L148 166 Z"

/** The hero's silhouette (pagdi, cape, flag held high), same shapes as the mockup. */
@Composable
private fun Hero(modifier: Modifier) {
    Canvas(modifier) {
        fun p(d: String): Path = PathParser().parsePathString(d).toPath().apply { transform(Matrix().apply { scale(size.width / 240f, size.height / 250f) }) }
        val sx = size.width / 240f
        drawPath(p(HERO_CAPE), Brush.verticalGradient(listOf(Wine, Color(0xFF2A0505))))
        drawPath(p(HERO_CAPE), RoyalGold.copy(alpha = 0.7f), style = Stroke(2f * sx))
        drawLine(Brush.verticalGradient(listOf(RoyalGoldLight, Color(0xFFC8901A))), Offset(176f * sx, 14f * sx), Offset(164f * sx, 200f * sx), strokeWidth = 4f * sx)
        drawPath(p(HERO_FLAG), Color(0xFFB91C1C))
        drawPath(p(HERO_FLAG), RoyalGold, style = Stroke(2f * sx))
        drawCircle(Color(0xFF0E0202), radius = 17f * sx, center = Offset(120f * sx, 57f * size.height / 250f))
        drawPath(p(HERO_BODY), Color(0xFF0E0202))
        drawPath(p(HERO_TURBAN), Color(0xFFB91C1C))
        drawPath(p(HERO_TURBAN), RoyalGold, style = Stroke(1.5f * sx))
        drawPath(p(HERO_PLUME), RoyalGold)
        drawLine(RoyalGold, Offset(94f * sx, 130f * size.height / 250f), Offset(146f * sx, 130f * size.height / 250f), strokeWidth = 3f * sx)
    }
}

/** A share image: rank, name, district and date only (never the exact place). */
private fun shareCard(context: Context, title: String, name: String, line: String, place: String, text: String) {
    runCatching {
        val w = 1080; val h = 1350
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val bg = android.graphics.Paint().apply {
            shader = android.graphics.RadialGradient(w / 2f, h * 0.35f, h * 0.8f, intArrayOf(0xFF8B1A1A.toInt(), 0xFF2A0707.toInt(), 0xFF160303.toInt()), floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val ray = android.graphics.Paint().apply { color = 0x2EF5C542; isAntiAlias = true }
        val cx = w / 2f; val cy = h * 0.35f
        for (i in 0 until 30) {
            val a0 = Math.toRadians(i * 12.0); val a1 = Math.toRadians(i * 12.0 + 5)
            val path = android.graphics.Path().apply {
                moveTo(cx, cy); lineTo(cx + (Math.cos(a0) * 2000).toFloat(), cy + (Math.sin(a0) * 2000).toFloat())
                lineTo(cx + (Math.cos(a1) * 2000).toFloat(), cy + (Math.sin(a1) * 2000).toFloat()); close()
            }
            c.drawPath(path, ray)
        }
        val face = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.baloo2)
        val gold = android.graphics.Paint().apply {
            isAntiAlias = true; typeface = face; textAlign = android.graphics.Paint.Align.CENTER
            shader = android.graphics.LinearGradient(0f, 560f, 0f, 760f, intArrayOf(0xFFFFF1C2.toInt(), 0xFFF5C542.toInt(), 0xFFB8780B.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
            textSize = if (title.length > 10) 120f else 170f
        }
        val small = android.graphics.Paint().apply { isAntiAlias = true; typeface = face; textAlign = android.graphics.Paint.Align.CENTER; color = 0xFFF5C542.toInt(); textSize = 52f; letterSpacing = 0.2f }
        val cream = android.graphics.Paint(small).apply { color = 0xFFFFE7B0.toInt(); textSize = 54f; letterSpacing = 0f }
        c.drawText("✦ GULLYHUNT ✦", cx, 200f, small)
        // Shield
        val sh = android.graphics.Path().apply {
            moveTo(cx, 260f); lineTo(cx + 150f, 315f); lineTo(cx + 150f, 430f)
            cubicTo(cx + 150f, 530f, cx + 80f, 590f, cx, 620f); cubicTo(cx - 80f, 590f, cx - 150f, 530f, cx - 150f, 430f)
            lineTo(cx - 150f, 315f); close()
        }
        c.drawPath(sh, android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF8B1A1A.toInt() })
        c.drawPath(sh, android.graphics.Paint().apply { isAntiAlias = true; color = 0xFFF5C542.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = 14f })
        val crown = android.graphics.Path().apply {
            moveTo(cx - 80f, 480f); lineTo(cx + 80f, 480f); lineTo(cx + 64f, 390f); lineTo(cx + 24f, 425f)
            lineTo(cx, 360f); lineTo(cx - 24f, 425f); lineTo(cx - 64f, 390f); close()
        }
        c.drawPath(crown, android.graphics.Paint().apply { isAntiAlias = true; color = 0xFFF5C542.toInt() })
        c.drawText(title, cx, 790f, gold)
        val ribbon = android.graphics.Paint().apply { isAntiAlias = true; color = 0xFFB91C1C.toInt() }
        c.drawRect(cx - 300f, 840f, cx + 300f, 940f, ribbon)
        val nameP = android.graphics.Paint(cream).apply { color = 0xFFFFF3D6.toInt(); textSize = 64f }
        c.drawText(name.take(24), cx, 912f, nameP)
        c.drawText(line.take(40), cx, 1040f, cream)
        c.drawText(place.take(48), cx, 1130f, android.graphics.Paint(small).apply { textSize = 40f; letterSpacing = 0.05f })
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "raj_tilak.png")
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    }
}

/** The saga: each rank a chapter (done / now / next / soon). */
@Composable
private fun SagaDialog(u: EmpireUi, name: String, en: Boolean, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF6B1414), RoyalMaroon, Color(0xFF160303)), center = Offset(540f, 0f), radius = 2200f))) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = RoyalGold) }
                    Text(stringResource(R.string.empire_saga_title, name), style = MaterialTheme.typography.headlineSmall.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold)
                }
                Text(stringResource(R.string.empire_saga_sub), color = SoftGold, style = MaterialTheme.typography.bodySmall)
                val tasks = mapOf(
                    EmpireRank.BAAGHI to R.string.saga_baaghi, EmpireRank.STRUGGLER to R.string.saga_struggler,
                    EmpireRank.MALIK to R.string.saga_malik, EmpireRank.NAYAK to R.string.saga_nayak,
                    EmpireRank.RAJA to R.string.saga_raja, EmpireRank.MAHARAJA to R.string.saga_maharaja,
                    EmpireRank.SAMRAT to R.string.saga_samrat,
                )
                EmpireRank.entries.forEachIndexed { i, r ->
                    val done = r in u.progress.done
                    val now = !done && r == u.progress.next
                    val tag = when { done -> R.string.saga_done; now -> R.string.saga_now; else -> R.string.saga_next }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp, 52.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                val s = shieldPath()
                                drawPath(s, when { done -> Wine; now -> RoyalGold; else -> Color.White.copy(alpha = 0.06f) })
                                drawPath(s, if (done || now) RoyalGoldLight else RoyalGold.copy(alpha = 0.35f), style = Stroke(2.5.dp.toPx()))
                            }
                            Text("${i + 1}", fontWeight = FontWeight.ExtraBold, color = when { done -> RoyalGold; now -> Color(0xFF5B0B0B); else -> RoyalGold.copy(alpha = 0.5f) })
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (now) RoyalGold.copy(alpha = 0.22f) else if (done) RoyalGold.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.03f),
                            border = BorderStroke(if (now) 2.dp else 1.dp, if (now) RoyalGold else RoyalGold.copy(alpha = if (done) 0.35f else 0.2f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                                Row {
                                    Text(rankName(r, en), fontWeight = FontWeight.ExtraBold, color = if (done || now) RoyalGoldLight else Color(0xFFC9A86A), modifier = Modifier.weight(1f))
                                    Text(stringResource(tag), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = if (done) Color(0xFF86EFAC) else if (now) Color(0xFFFFE08A) else Color(0xFFA8A29E))
                                }
                                Text(stringResource(tasks.getValue(r)), style = MaterialTheme.typography.bodySmall, color = if (done || now) Color(0xFFF3E3BD) else Color(0xFFB9A27A))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** After 19:00: the night court with today's kingdom and the home lamps (Ghar Mode days). */
@Composable
private fun NightCourt(u: EmpireUi, lamps: List<Boolean>, onStartHome: () -> Unit) {
    val mine = u.rows.filter { it.status == LandStatus.MINE }
    Surface(shape = RoundedCornerShape(18.dp), color = Color(0xD1120B30), border = BorderStroke(1.5.dp, RoyalGold.copy(alpha = 0.5f))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.empire_night_title), style = MaterialTheme.typography.titleLarge.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.empire_today_kingdom), fontWeight = FontWeight.ExtraBold, color = RoyalGold)
            if (mine.isEmpty()) Text(stringResource(R.string.empire_no_lands_tonight), color = Color(0xFFC7D2FE))
            mine.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LandMarker(r, Modifier.size(20.dp, 22.dp))
                    Text(r.land.spot.name, color = Cream, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.isCapital) Text(stringResource(R.string.empire_whole_day_tag), style = MaterialTheme.typography.labelSmall, color = Color(0xFFFDE68A))
                }
            }
            Text(stringResource(R.string.empire_until_6), style = MaterialTheme.typography.bodySmall, color = Color(0xFFC7D2FE))
            Spacer(Modifier.height(4.dp))
            Row {
                Text(stringResource(R.string.empire_lamps), fontWeight = FontWeight.ExtraBold, color = RoyalGold, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.empire_lamps_count, lamps.count { it }), style = MaterialTheme.typography.labelSmall, color = SoftGold)
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                lamps.forEachIndexed { i, lit ->
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(34.dp)) {
                        if (lit) drawCircle(Brush.radialGradient(listOf(Color(0x73FBBF24), Color.Transparent)), radius = size.minDimension / 2)
                        val s = size.width / 24f
                        val flame = Path().apply {
                            moveTo(12f * s, 2.5f * s); cubicTo(14.2f * s, 5.7f * s, 15.2f * s, 7.9f * s, 12f * s, 11.1f * s)
                            cubicTo(8.8f * s, 7.9f * s, 9.8f * s, 5.7f * s, 12f * s, 2.5f * s); close()
                        }
                        val base = Path().apply {
                            moveTo(3.5f * s, 13.5f * s); lineTo(20.5f * s, 13.5f * s)
                            cubicTo(20.5f * s, 17.7f * s, 16.7f * s, 20f * s, 12f * s, 20f * s)
                            cubicTo(7.3f * s, 20f * s, 3.5f * s, 17.7f * s, 3.5f * s, 13.5f * s); close()
                        }
                        drawPath(flame, if (lit) Color(0xFFFDE047) else Color(0xFF3B3486))
                        drawPath(base, if (lit) Color(0xFFF97316) else Color(0xFF2E2870))
                    }
                    // Which day each lamp is (oldest on the left, today on the right).
                    val daysAgo = lamps.size - 1 - i
                    Text(
                        lampDayLabel(daysAgo),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (lit) Color(0xFFFDE68A) else Color(0xFF8B87C9),
                        fontWeight = if (daysAgo == 0) FontWeight.ExtraBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                  }
                }
            }
            Button(
                onClick = onStartHome,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = Ink),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.empire_light_lamp), fontWeight = FontWeight.ExtraBold) }
        }
    }
}

/** "Today", "Yest." or the short weekday (in the app's language) for a lamp [daysAgo] days back. */
@Composable
private fun lampDayLabel(daysAgo: Int): String = when (daysAgo) {
    0 -> stringResource(R.string.empire_lamp_today)
    1 -> stringResource(R.string.empire_lamp_yesterday)
    else -> {
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val key = com.gullyhunt.play.empireDayKey(System.currentTimeMillis() - daysAgo * 86_400_000L)
        val (y, m, d) = key.split("-").map { it.toInt() }
        val cal = java.util.Calendar.getInstance().apply { clear(); set(y, m - 1, d) }
        java.text.SimpleDateFormat("EEE", locale).format(cal.time)
    }
}

/** Home card: the way into "Mera Rajya", in the royal style. */
@Composable
fun EmpireHomeCard(onOpen: () -> Unit) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(24.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.background(Brush.linearGradient(listOf(Color(0xFF6B1414), RoyalMaroon)), RoundedCornerShape(24.dp))) {
            RoyalRays(Modifier.matchParentSize(), centerY = 0.5f)
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                KavachShield(Modifier.size(56.dp, 62.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.empire_home_title), style = MaterialTheme.typography.headlineSmall.copy(brush = GoldText), fontWeight = FontWeight.ExtraBold)
                    Text(stringResource(R.string.empire_home_sub), style = MaterialTheme.typography.bodyMedium, color = Cream)
                }
            }
        }
    }
}
