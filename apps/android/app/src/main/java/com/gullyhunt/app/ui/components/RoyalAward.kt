package com.gullyhunt.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.gullyhunt.app.core.FanfarePlayer
import com.gullyhunt.play.Fanfare
import com.gullyhunt.play.FanfareTune
import com.gullyhunt.app.core.AwardPick
import com.gullyhunt.app.core.AwardTunes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

val RoyalMaroon = Color(0xFF2A0707)
val RoyalMaroonLight = Color(0xFF6B1414)
val RoyalGold = Color(0xFFF5C542)
val RoyalGoldLight = Color(0xFFFFF1C2)
val RoyalGoldDark = Color(0xFFA86F0C)

/**
 * One clock for an award: plays [kind]'s dhol sound, gives a strong buzz when the kavach
 * lands, and runs from 0 to about 1.9 s (the value is in milliseconds).
 */
@Composable
fun rememberAwardClock(key: Any, kind: Fanfare, tune: FanfareTune = FanfareTune.DHOL): State<Float> {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clock = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        launch { FanfarePlayer.play(context, kind, tune) }
        launch {
            delay(kind.impactMs.toLong())
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            // Reached its hit: only now does this tune count as heard (see AwardTunes.next).
            AwardTunes.played(context, tune)
            android.util.Log.d("AwardTunes", "played $tune kind=$kind")
        }
        clock.animateTo(kind.impactMs + 1000f, tween(durationMillis = kind.impactMs + 1000, easing = LinearEasing))
    }
    return clock.asState()
}

/**
 * The kavach falls from above, squashes as it hits (at [impactMs]) and bounces once.
 * Mirrors the "gh-drop" keyframes in the mockup.
 */
fun Modifier.kavachDrop(ms: Float, impactMs: Int, fall: Dp): Modifier = graphicsLayer {
    val p = ms / impactMs
    val fallPx = fall.toPx()
    var y = 0f; var rot = 0f; var sx = 1f; var sy = 1f; var a = 1f
    when {
        p < 1f -> {
            val q = p * p // speeds up as it falls
            y = -fallPx * (1f - q); rot = -28f * (1f - q); sx = 1.5f - 0.5f * q; sy = sx
            a = (p / 0.2f).coerceIn(0f, 1f)
        }
        else -> {
            val after = ms - impactMs
            when {
                after < 60f -> { val k = after / 60f; sx = 1f + 0.12f * k; sy = 1f - 0.16f * k }
                after < 120f -> { val k = (after - 60f) / 60f; sx = 1.12f - 0.15f * k; sy = 0.84f + 0.21f * k; y = -10.dp.toPx() * k }
                after < 180f -> { val k = (after - 120f) / 60f; sx = 0.97f + 0.03f * k; sy = 1.05f - 0.05f * k; y = -10.dp.toPx() * (1f - k) }
            }
        }
    }
    translationY = y; rotationZ = rot; scaleX = sx; scaleY = sy; alpha = a
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** Damped shake of the whole screen for 350 ms after the hit. */
fun Modifier.impactShake(ms: Float, impactMs: Int): Modifier = graphicsLayer {
    val after = ms - impactMs
    if (after in 0f..350f) {
        val damp = exp(-after / 120f)
        translationX = (sin(after / 18f) * 7.dp.toPx() * damp)
        translationY = (cos(after / 23f) * 5.dp.toPx() * damp)
    }
}

/** Gold ring and sparks that fly out from [center] when the kavach lands. */
@Composable
fun ImpactBurst(ms: Float, impactMs: Int, modifier: Modifier = Modifier, sparks: Int = 14, reach: Dp = 150.dp) {
    Canvas(modifier) {
        val after = ms - impactMs
        if (after < 0f || after > 900f) return@Canvas
        val c = Offset(size.width / 2, size.height / 2)
        val ring = (after / 700f).coerceIn(0f, 1f)
        if (ring < 1f) {
            drawCircle(
                color = Color(0xFFFFE08A).copy(alpha = 0.95f * (1f - ring)),
                radius = 30.dp.toPx() + ring * reach.toPx(),
                center = c,
                style = Stroke(width = 4.dp.toPx() * (1f - ring) + 1f),
            )
        }
        val k = after / 900f
        repeat(sparks) { i ->
            val ang = i * 2 * PI / sparks
            val dist = reach.toPx() * (0.7f + (i % 3) * 0.2f) * k
            val pos = Offset(c.x + (cos(ang) * dist).toFloat(), c.y + (sin(ang) * dist * 0.8f).toFloat())
            val r = (3f + (i % 3) * 1.5f).dp.toPx()
            drawCircle(Color(0xFFFFD27A).copy(alpha = 0.35f * (1f - k)), radius = r * 2.4f, center = pos)
            drawCircle(Color(0xFFFFF3C4).copy(alpha = 1f - k), radius = r, center = pos)
        }
    }
}

/** Slowly turning gold rays and a warm glow: the royal backdrop of every award. */
@Composable
fun RoyalRays(modifier: Modifier = Modifier, centerY: Float = 0.33f) {
    val spin by rememberInfiniteTransition(label = "rays").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin",
    )
    Canvas(modifier) {
        drawRect(Brush.radialGradient(listOf(RoyalMaroonLight, RoyalMaroon, Color(0xFF160303)), center = Offset(size.width / 2, 0f), radius = size.height))
        val c = Offset(size.width / 2, size.height * centerY)
        val len = size.height
        rotate(spin, pivot = c) {
            for (i in 0 until 30) {
                val a0 = i * 12.0 * PI / 180
                val a1 = a0 + 5.0 * PI / 180
                val path = Path().apply {
                    moveTo(c.x, c.y)
                    lineTo(c.x + (cos(a0) * len).toFloat(), c.y + (sin(a0) * len).toFloat())
                    lineTo(c.x + (cos(a1) * len).toFloat(), c.y + (sin(a1) * len).toFloat())
                    close()
                }
                drawPath(path, RoyalGold.copy(alpha = 0.16f))
            }
        }
        drawCircle(
            Brush.radialGradient(listOf(Color(0x99FFAA28), Color(0x40A01E0A), Color.Transparent), center = c, radius = size.width * 0.7f),
            radius = size.width * 0.7f, center = c,
        )
    }
}

private val GoldBrush = Brush.verticalGradient(listOf(RoyalGoldLight, RoyalGold, RoyalGoldDark))

/** The kavach (shield) with a crown, drawn on a 200×220 grid like the mockup. */
@Composable
fun KavachShield(modifier: Modifier = Modifier, crown: Boolean = true) {
    Canvas(modifier) { drawKavach(crown) }
}

private fun DrawScope.drawKavach(crown: Boolean) {
    val sx = size.width / 200f
    val sy = size.height / 220f
    fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
    val outer = Path().apply {
        moveTo(p(100f, 10f).x, p(100f, 10f).y)
        lineTo(p(176f, 38f).x, p(176f, 38f).y); lineTo(p(176f, 100f).x, p(176f, 100f).y)
        cubicTo(p(176f, 152f).x, p(176f, 152f).y, p(142f, 186f).x, p(142f, 186f).y, p(100f, 206f).x, p(100f, 206f).y)
        cubicTo(p(58f, 186f).x, p(58f, 186f).y, p(24f, 152f).x, p(24f, 152f).y, p(24f, 100f).x, p(24f, 100f).y)
        lineTo(p(24f, 38f).x, p(24f, 38f).y); close()
    }
    drawPath(outer, Brush.verticalGradient(listOf(Color(0xFFB91C1C), Color(0xFF5B0B0B))))
    drawPath(outer, GoldBrush, style = Stroke(width = 10f * sx))
    val inner = Path().apply {
        moveTo(p(100f, 26f).x, p(100f, 26f).y)
        lineTo(p(162f, 49f).x, p(162f, 49f).y); lineTo(p(162f, 100f).x, p(162f, 100f).y)
        cubicTo(p(162f, 143f).x, p(162f, 143f).y, p(135f, 171f).x, p(135f, 171f).y, p(100f, 188f).x, p(100f, 188f).y)
        cubicTo(p(65f, 171f).x, p(65f, 171f).y, p(38f, 143f).x, p(38f, 143f).y, p(38f, 100f).x, p(38f, 100f).y)
        lineTo(p(38f, 49f).x, p(38f, 49f).y); close()
    }
    drawPath(inner, Color(0x8CFFE7A0), style = Stroke(width = 2.5f * sx))
    if (crown) {
        val c = Path().apply {
            val pts = listOf(58f to 118f, 142f to 118f, 133f to 72f, 112f to 90f, 100f to 56f, 88f to 90f, 67f to 72f)
            pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(p(x, y).x, p(x, y).y) else lineTo(p(x, y).x, p(x, y).y) }
            close()
        }
        drawPath(c, GoldBrush)
        drawRoundRect(GoldBrush, topLeft = p(58f, 122f), size = Size(84f * sx, 12f * sy), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * sx))
        drawCircle(RoyalGoldLight, radius = 6f * sx, center = p(100f, 56f))
        drawCircle(RoyalGoldLight, radius = 4.5f * sx, center = p(64f, 72f))
        drawCircle(RoyalGoldLight, radius = 4.5f * sx, center = p(136f, 72f))
        val smile = Path().apply { moveTo(p(70f, 150f).x, p(70f, 150f).y); quadraticTo(p(100f, 168f).x, p(100f, 168f).y, p(130f, 150f).x, p(130f, 150f).y) }
        drawPath(smile, GoldBrush, style = Stroke(width = 5f * sx, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/** After the hit, text grows in from big and blurry to its place (like "gh-pop"). */
fun Modifier.popInAfter(ms: Float, startMs: Float): Modifier = graphicsLayer {
    val k = ((ms - startMs) / 450f).coerceIn(0f, 1f)
    val s = if (k < 0.7f) 2.2f - 1.26f * (k / 0.7f) else 0.94f + 0.06f * ((k - 0.7f) / 0.3f)
    scaleX = s; scaleY = s; alpha = (k / 0.5f).coerceIn(0f, 1f)
}

/**
 * Small award (quiz, post, welcome, civic, hunt finished): a card drops in at the top with a
 * little kavach, dhol and "+points", then leaves by itself.
 */
@Composable
fun AwardBurst(key: String, points: Long, label: String, onDone: () -> Unit) {
    val kind = Fanfare.SMALL
    val pick = rememberAwardPick(key)
    val ms by rememberAwardClock(key, kind, pick.tune)
    LaunchedEffect(key) { delay(2800); onDone() }
    Popup(alignment = Alignment.TopCenter, onDismissRequest = onDone, properties = PopupProperties(focusable = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = RoyalMaroon,
            border = BorderStroke(2.dp, RoyalGold),
            shadowElevation = 16.dp,
            modifier = Modifier.padding(top = 56.dp, start = 16.dp, end = 16.dp).fillMaxWidth().impactShake(ms, kind.impactMs),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    ImpactBurst(ms, kind.impactMs, Modifier.size(64.dp), sparks = 10, reach = 60.dp)
                    KavachShield(Modifier.size(52.dp, 57.dp).awardEntrance(pick.tune, ms, kind.impactMs, fall = 90.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (points > 0) "+$points" else "✓",
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = RoyalGold,
                        modifier = Modifier.popInAfter(ms, kind.impactMs.toFloat()),
                    )
                    Text(label, style = MaterialTheme.typography.titleMedium, color = Color(0xFFFFF3D6))
                }
            }
        }
    }
}

/** Fills the screen with the royal backdrop (rays) behind [content]. */
@Composable
fun RoyalBackdrop(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        RoyalRays(Modifier.fillMaxSize())
        content()
    }
}

/**
 * Call first inside a full-screen Dialog: makes its window cover the whole screen, edge to edge.
 * Without it (Android 15+, targetSdk 35+) the window starts below the status bar but keeps the
 * screen's height, so its bottom (Continue, My Village…) is cut off. Pad the content with
 * WindowInsets.safeDrawing.
 */
@Composable
fun FullScreenDialogWindow() {
    val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return
    androidx.compose.runtime.SideEffect {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        window.attributes = window.attributes.apply {
            if (android.os.Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; fitInsetsSides = 0 }
            if (android.os.Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.setDimAmount(0f)
        // These dialogs are dark (royal maroon): light status / navigation bar icons.
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
}

// ---- Six award styles (owner, 1 Dec 2026): each tune has its own entrance and backdrop ----------

/** The tune for this award, picked once per award (unheard ones first, never the last two). */
@Composable
fun rememberAwardPick(key: Any): AwardPick {
    val context = LocalContext.current
    return remember(key) { AwardTunes.next(context) }
}

/**
 * How the kavach / stamp arrives, matching [tune]; everything lands on [impactMs] (the hit).
 * DHOL falls from the sky (the original), SHEHNAI swings in like a toran, GHANTI swings like a
 * temple bell, BANSURI floats up, TABLA pulses on the three tihai beats, GHUNGROO twirls in.
 */
fun Modifier.awardEntrance(tune: FanfareTune, ms: Float, impactMs: Int, fall: Dp): Modifier =
    if (tune == FanfareTune.DHOL) kavachDrop(ms, impactMs, fall) else graphicsLayer {
        val p = (ms / impactMs).coerceIn(0f, 1f)
        val after = ms - impactMs
        // A small squash-and-settle after the hit, shared by all styles.
        val settle = if (after in 0f..240f) sin(after / 240f * PI.toFloat()) * exp(-after / 120f) else 0f
        val ease = 1f - (1f - p) * (1f - p) * (1f - p) // fast then gentle
        when (tune) {
            FanfareTune.SHEHNAI -> {
                translationX = -fall.toPx() * 0.6f * (1f - ease)
                rotationZ = -35f * (1f - ease) + 6f * settle
                alpha = (p / 0.25f).coerceIn(0f, 1f)
            }
            FanfareTune.GHANTI -> {
                // Pendulum from a point above: big swings that die down onto the hit.
                transformOrigin = TransformOrigin(0.5f, -0.6f)
                rotationZ = if (after < 0f) 28f * cos(p * 3f * PI.toFloat()) * (1f - p) else 8f * settle
                alpha = (p / 0.15f).coerceIn(0f, 1f)
            }
            FanfareTune.BANSURI -> {
                translationY = fall.toPx() * 0.45f * (1f - ease)
                translationX = 18.dp.toPx() * sin(p * 2f * PI.toFloat()) * (1f - p)
                alpha = (p / 0.4f).coerceIn(0f, 1f)
                scaleX = 0.85f + 0.15f * ease + 0.08f * settle; scaleY = scaleX
            }
            FanfareTune.TABLA -> {
                // Three beats (tihai): it grows in steps, then pops on the third.
                val beats = (p * 3f).toInt().coerceAtMost(3)
                val inBeat = (p * 3f) - beats
                val bump = if (after < 0f) 0.12f * exp(-inBeat * 6f) else 0f
                scaleX = 0.35f + 0.22f * beats + bump + 0.15f * settle; scaleY = scaleX
                alpha = (p / 0.1f).coerceIn(0f, 1f)
            }
            FanfareTune.GHUNGROO -> {
                rotationZ = 540f * (1f - ease)
                scaleX = 0.2f + 0.8f * ease + 0.1f * settle; scaleY = scaleX
                alpha = (p / 0.2f).coerceIn(0f, 1f)
            }
            FanfareTune.DHOL -> Unit
        }
    }

/**
 * The festive layer behind the award, matching [tune]: confetti (dhol), marigold petals
 * (shehnai), golden ripples (bell), rising notes (bansuri), a rangoli that blooms (tabla),
 * sparklers (ghungroo). Driven by the award clock and gone by its end (no endless animation).
 */
@Composable
fun AwardParticles(tune: FanfareTune, ms: Float, impactMs: Int, modifier: Modifier = Modifier) {
    val seeds = remember(tune) {
        val r = kotlin.random.Random(tune.ordinal * 31 + 7)
        List(48) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    val end = impactMs + 1000f
    val fade = ((end - ms) / 350f).coerceIn(0f, 1f)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val after = ms - impactMs
        when (tune) {
            FanfareTune.DHOL -> seeds.forEachIndexed { i, s ->
                // Paper confetti falling from the top after the hit.
                if (after < 0f) return@forEachIndexed
                val t = after / 1000f
                val x = s[0] * w + sin(t * 6f + i) * 18f
                val y = -20f + t * h * (0.6f + 0.5f * s[1])
                rotate(t * 360f * (0.5f + s[2]), Offset(x, y)) {
                    drawRect(confettiColors[i % confettiColors.size].copy(alpha = fade), Offset(x - 6f, y - 9f), Size(12f, 18f))
                }
            }
            FanfareTune.SHEHNAI -> seeds.forEachIndexed { i, s ->
                // Marigold petals drifting down all through the tune.
                val t = ms / 1000f
                val x = s[0] * w + sin(t * 2.5f + i) * 30f
                val y = -30f + (t + s[1]) * h * 0.45f % (h + 60f)
                drawOval(
                    (if (i % 3 == 0) Color(0xFFE85D04) else Color(0xFFFFB703)).copy(alpha = 0.9f * fade),
                    Offset(x, y), Size(16f + 10f * s[2], 10f + 6f * s[3]),
                )
            }
            FanfareTune.GHANTI -> {
                // Golden rings spreading from the centre on the bell's hit.
                if (after >= 0f) for (r in 0 until 4) {
                    val t = (after - r * 180f) / 900f
                    if (t !in 0f..1f) continue
                    drawCircle(
                        RoyalGold.copy(alpha = (1f - t) * 0.8f * fade),
                        radius = t * w * 0.7f, center = Offset(w / 2, h * 0.3f),
                        style = Stroke(width = 10f * (1f - t) + 2f),
                    )
                }
            }
            FanfareTune.BANSURI -> seeds.take(18).forEachIndexed { i, s ->
                // Music notes rising and swaying like the flute's breath.
                val t = (ms / 1000f + s[1]) % 1.9f
                val x = s[0] * w + sin(t * 3f + i) * 24f
                val y = h - t / 1.9f * h * 1.1f
                val c = RoyalGoldLight.copy(alpha = 0.85f * fade)
                drawCircle(c, 9f + 4f * s[2], Offset(x, y))
                drawLine(c, Offset(x + 9f, y), Offset(x + 9f, y - 34f), strokeWidth = 4f)
                drawLine(c, Offset(x + 9f, y - 34f), Offset(x + 22f, y - 26f), strokeWidth = 4f)
            }
            FanfareTune.TABLA -> {
                // A rangoli that draws itself out from the centre on the hit.
                if (after >= 0f) {
                    val t = (after / 700f).coerceIn(0f, 1f)
                    val c = Offset(w / 2, h * 0.3f)
                    val colors = listOf(Color(0xFFE63946), Color(0xFFFFB703), Color(0xFF2A9D8F), Color(0xFFF4A261))
                    for (ring in 0 until 4) {
                        val petals = 8 + ring * 4
                        val rad = (90f + ring * 70f) * t
                        for (k in 0 until petals) {
                            val a = (k.toFloat() / petals) * 2f * PI.toFloat() + ring * 0.3f
                            drawCircle(colors[(ring + k) % colors.size].copy(alpha = 0.85f * fade), 10f + 4f * (3 - ring) * t,
                                Offset(c.x + cos(a) * rad, c.y + sin(a) * rad))
                        }
                    }
                }
            }
            FanfareTune.GHUNGROO -> seeds.forEachIndexed { i, s ->
                // Sparkler stars that twinkle in during the shake and burst on the stamp.
                val twinkle = (sin(ms / 70f + i) + 1f) / 2f
                val spread = if (after < 0f) 0.4f else 0.4f + (after / 1000f).coerceAtMost(1f) * 0.6f
                val x = w / 2 + (s[0] - 0.5f) * w * spread * 1.6f
                val y = h * 0.3f + (s[1] - 0.5f) * h * spread
                val r = 5f + 7f * s[2] * twinkle
                val c = (if (i % 2 == 0) RoyalGold else Color.White).copy(alpha = twinkle * fade)
                drawLine(c, Offset(x - r * 2, y), Offset(x + r * 2, y), strokeWidth = 3f)
                drawLine(c, Offset(x, y - r * 2), Offset(x, y + r * 2), strokeWidth = 3f)
                drawCircle(c, r * 0.6f, Offset(x, y))
            }
        }
    }
}

private val confettiColors = listOf(
    Color(0xFFFACC15), Color(0xFF34D399), Color(0xFFF472B6), Color(0xFFFDBA74), Color(0xFF60A5FA), Color(0xFFFFFFFF), Color(0xFFA78BFA),
)

/**
 * "New tune found: Shehnai (3/6). Which one next time?": the little collection that makes the
 * next round interesting. After all six: a reminder that every win is a surprise.
 */
@Composable
fun TuneDiscoveryLine(pick: AwardPick, color: Color, modifier: Modifier = Modifier) {
    val en = isEnglishUi()
    val name = if (en) pick.tune.en else pick.tune.hi
    val text = when {
        pick.isNew && pick.heardCount < pick.total ->
            androidx.compose.ui.res.stringResource(com.gullyhunt.app.R.string.tune_new, name, pick.heardCount, pick.total)
        pick.isNew -> androidx.compose.ui.res.stringResource(com.gullyhunt.app.R.string.tune_all_found, name, pick.total)
        else -> androidx.compose.ui.res.stringResource(com.gullyhunt.app.R.string.tune_again, name)
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = modifier)
}
