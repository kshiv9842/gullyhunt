package com.gullyhunt.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.gullyhunt.app.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A hint was just unlocked: which one and what it cost. [id] makes each unlock a new moment. */
data class HintMoment(val id: Long, val level: Int, val cost: Long, val wrong: Boolean = false)

private val Ink = Color(0xFF3B2416)
private val Marigold = Color(0xFFF59E0B)
private val Brick = Color(0xFFC2410C)
private val Leaf = Color(0xFF15803D)

/**
 * Replaces the plain "Hint unlocked" toast: someone races along a lane to where the place is
 * (hint 1 a runner leaving footprints, hint 2 a cyclist leaving a tyre track, hint 3 a runner
 * carrying a map that opens), then the mystery pin drops and the hint is shown with its cost.
 * Leaves by itself; a static last frame when the phone's animations are off.
 */
@Composable
fun HintRevealToast(moment: HintMoment, onDone: () -> Unit) {
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val t = remember(moment.id) { Animatable(if (animationsOn) 0f else 1f) }
    LaunchedEffect(moment.id) {
        if (animationsOn) t.animateTo(1f, tween(TOTAL_MS, easing = LinearEasing))
        delay(if (animationsOn) 900 else 2600)
        onDone()
    }
    val p = t.value
    // Phases: 0–0.62 the race, 0.62–0.80 the pin drops, then the text settles.
    val race = FastOutSlowInEasing.transform((p / 0.62f).coerceIn(0f, 1f))
    val drop = ((p - 0.60f) / 0.20f).coerceIn(0f, 1f)
    val textIn = ((p - 0.66f) / 0.2f).coerceIn(0f, 1f)

    Popup(alignment = Alignment.TopCenter, onDismissRequest = onDone, properties = PopupProperties(focusable = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFFFFF7E8),
            border = BorderStroke(2.dp, Marigold),
            shadowElevation = 14.dp,
            modifier = Modifier.padding(top = 56.dp, start = 16.dp, end = 16.dp).fillMaxWidth()
                .graphicsLayer {
                    // Slides down into place.
                    val k = (p / 0.08f).coerceIn(0f, 1f)
                    translationY = -40.dp.toPx() * (1f - k)
                    alpha = k
                },
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                    if (moment.wrong) drawWrongTurn(p) else {
                        drawLane(moment.level, race, p)
                        drawPin(drop, p)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = textIn; translationY = 8.dp.toPx() * (1f - textIn) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(
                            when {
                                moment.wrong -> R.string.wrong_toast
                                moment.level == 1 -> R.string.hint_toast_1
                                moment.level == 2 -> R.string.hint_toast_2
                                else -> R.string.hint_toast_3
                            }
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.hint_toast_cost, moment.cost),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private const val TOTAL_MS = 2300
private const val START = 0.06f
private const val END = 0.80f

/** The lane, the trail left behind, and the runner / cyclist at [race] (0 → 1). */
private fun DrawScope.drawLane(level: Int, race: Float, p: Float) {
    val w = size.width
    val ground = size.height - 8.dp.toPx()
    // Lane with a few huts and a tree in the distance.
    drawLine(Leaf.copy(alpha = 0.25f), Offset(0f, ground + 3.dp.toPx()), Offset(w, ground + 3.dp.toPx()), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
    listOf(0.22f, 0.47f, 0.66f).forEachIndexed { i, fx ->
        val cx = w * fx
        val s = if (i == 1) 1.1f else 0.85f
        val bw = 18.dp.toPx() * s
        val bh = 11.dp.toPx() * s
        drawRect(Brick.copy(alpha = 0.12f), Offset(cx - bw / 2, ground - bh), Size(bw, bh))
        drawPath(Path().apply { moveTo(cx - bw * 0.65f, ground - bh); lineTo(cx, ground - bh - 9.dp.toPx() * s); lineTo(cx + bw * 0.65f, ground - bh); close() }, Brick.copy(alpha = 0.18f))
    }
    drawCircle(Leaf.copy(alpha = 0.15f), 9.dp.toPx(), Offset(w * 0.34f, ground - 16.dp.toPx()))

    val x0 = w * START
    val x = x0 + (w * END - x0) * race
    // Trail: footprints (runner) or a dashed tyre track (cyclist).
    if (level == 2) {
        drawLine(
            Ink.copy(alpha = 0.35f), Offset(x0, ground), Offset(x - 14.dp.toPx(), ground),
            strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
        )
    } else {
        val step = 13.dp.toPx()
        var fx = x0
        var i = 0
        while (fx < x - 10.dp.toPx()) {
            val side = if (i % 2 == 0) -1f else 1f
            drawOval(Ink.copy(alpha = 0.30f), Offset(fx, ground - 2.dp.toPx() + side * 2.dp.toPx()), Size(5.dp.toPx(), 3.dp.toPx()))
            fx += step; i++
        }
    }
    // Speed lines while moving.
    if (race in 0.02f..0.98f) {
        for (k in 0..2) {
            val y = ground - (14 + k * 7).dp.toPx()
            drawLine(Ink.copy(alpha = 0.25f), Offset(x - (26 + k * 4).dp.toPx(), y), Offset(x - (14 + k * 2).dp.toPx(), y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
    val phase = race * 9f * 2f * PI.toFloat() // legs / pedals turn while racing, stop at the end
    if (level == 2) drawCyclist(x, ground, phase) else drawRunner(x, ground, phase, carryingMap = level >= 3, p = p)
}

private fun DrawScope.drawRunner(x: Float, ground: Float, phase: Float, carryingMap: Boolean, p: Float) {
    val u = 1.dp.toPx()
    val hip = Offset(x, ground - 18 * u)
    val neck = Offset(x + 3 * u, ground - 33 * u)
    val stroke = 3 * u
    val swing = sin(phase)
    // Legs.
    for (s in listOf(1f, -1f)) {
        val a = swing * s
        val knee = Offset(hip.x + 7 * u * a, hip.y + 9 * u)
        val foot = Offset(knee.x - 5 * u + 6 * u * a, ground)
        drawLine(Ink, hip, knee, stroke, StrokeCap.Round)
        drawLine(Ink, knee, foot, stroke, StrokeCap.Round)
    }
    drawLine(Brick, hip, neck, stroke + u, StrokeCap.Round) // kurta
    drawCircle(Ink, 5 * u, Offset(neck.x + 2 * u, neck.y - 6 * u))
    if (carryingMap) {
        // Holds a map up in front; it opens when the runner arrives.
        val open = ((p - 0.58f) / 0.15f).coerceIn(0f, 1f)
        val hand = Offset(neck.x + 9 * u, neck.y + 2 * u)
        drawLine(Ink, Offset(neck.x, neck.y + 3 * u), hand, stroke, StrokeCap.Round)
        val mw = (6 + 16 * open) * u
        val mh = 12 * u
        drawRect(Color(0xFFFDE68A), Offset(hand.x, hand.y - mh), Size(mw, mh))
        drawRect(Brick.copy(alpha = 0.6f), Offset(hand.x, hand.y - mh), Size(mw, mh), style = Stroke(1.2f * u))
        if (open > 0.5f) drawLine(Brick, Offset(hand.x + 3 * u, hand.y - 3 * u), Offset(hand.x + mw - 4 * u, hand.y - mh + 3 * u), 1.4f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))
    } else {
        for (s in listOf(1f, -1f)) {
            val a = -swing * s
            drawLine(Ink, Offset(neck.x, neck.y + 3 * u), Offset(neck.x + 8 * u * a, neck.y + 11 * u), stroke, StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawCyclist(x: Float, ground: Float, phase: Float) {
    val u = 1.dp.toPx()
    val r = 8 * u
    val back = Offset(x - 13 * u, ground - r)
    val front = Offset(x + 13 * u, ground - r)
    for (c in listOf(back, front)) {
        drawCircle(Ink, r, c, style = Stroke(2.2f * u))
        rotate(phase * 57.3f, c) {
            for (k in 0..2) {
                val a = k * PI.toFloat() / 3f
                drawLine(Ink.copy(alpha = 0.6f), Offset(c.x - r * cos(a), c.y - r * sin(a)), Offset(c.x + r * cos(a), c.y + r * sin(a)), 1f * u)
            }
        }
    }
    val crank = Offset(x - 1 * u, ground - r)
    val seat = Offset(x - 5 * u, ground - 24 * u)
    val bar = Offset(x + 9 * u, ground - 26 * u)
    // Frame.
    drawLine(Brick, back, crank, 2.5f * u); drawLine(Brick, crank, front, 2.5f * u)
    drawLine(Brick, back, seat, 2.5f * u); drawLine(Brick, seat, crank, 2.5f * u)
    drawLine(Brick, seat, bar, 2.5f * u); drawLine(Brick, bar, front, 2.5f * u)
    // Rider: pedalling legs, back, arms to the handlebar.
    val pedal = Offset(crank.x + 5 * u * cos(phase), crank.y + 5 * u * sin(phase))
    val pedal2 = Offset(crank.x - 5 * u * cos(phase), crank.y - 5 * u * sin(phase))
    val hip = Offset(seat.x, seat.y - 2 * u)
    for (pd in listOf(pedal, pedal2)) {
        val knee = Offset((hip.x + pd.x) / 2 + 5 * u, (hip.y + pd.y) / 2 - 3 * u)
        drawLine(Ink, hip, knee, 3 * u, StrokeCap.Round); drawLine(Ink, knee, pd, 3 * u, StrokeCap.Round)
    }
    val shoulder = Offset(x + 3 * u, ground - 38 * u)
    drawLine(Leaf, hip, shoulder, 4 * u, StrokeCap.Round)
    drawLine(Ink, shoulder, bar, 3 * u, StrokeCap.Round)
    drawCircle(Ink, 5 * u, Offset(shoulder.x + 3 * u, shoulder.y - 6 * u))
}

/** The mystery pin drops at the end of the lane, bounces, and sends out one ripple. */
private fun DrawScope.drawPin(drop: Float, p: Float) {
    if (drop <= 0f) return
    val u = 1.dp.toPx()
    val w = size.width
    val ground = size.height - 8.dp.toPx()
    val cx = w * 0.92f
    // Falls with a small bounce.
    val fall = if (drop < 0.7f) 1f - (drop / 0.7f) else 0.12f * sin(((drop - 0.7f) / 0.3f) * PI.toFloat())
    val tipY = ground - fall * 40 * u
    val ripple = ((p - 0.72f) / 0.25f).coerceIn(0f, 1f)
    if (ripple > 0f) {
        drawOval(
            Marigold.copy(alpha = 0.8f * (1f - ripple)),
            Offset(cx - 22 * u * ripple, ground - 5 * u * ripple), Size(44 * u * ripple, 10 * u * ripple),
            style = Stroke(2 * u),
        )
    }
    val head = Offset(cx, tipY - 20 * u)
    drawPath(Path().apply {
        moveTo(cx, tipY)
        lineTo(cx - 9 * u, head.y + 4 * u)
        lineTo(cx + 9 * u, head.y + 4 * u)
        close()
    }, Brick)
    drawCircle(Brick, 11 * u, head)
    drawCircle(Color(0xFFFFF7E8), 6.5f * u, head)
    // "?" on the pin.
    val q = Path().apply {
        moveTo(head.x - 2.5f * u, head.y - 2 * u)
        cubicTo(head.x - 2.5f * u, head.y - 5.5f * u, head.x + 3 * u, head.y - 5.5f * u, head.x + 2.5f * u, head.y - 1.5f * u)
        cubicTo(head.x + 2 * u, head.y + 0.5f * u, head.x, head.y + 0.5f * u, head.x, head.y + 2 * u)
    }
    drawPath(q, Brick, style = Stroke(1.8f * u, cap = StrokeCap.Round))
    drawCircle(Brick, 1.1f * u, Offset(head.x, head.y + 4 * u))
}


/**
 * Wrong choice: the runner dashes to a signpost, bumps into it, a red ✗ stamps on the board,
 * dust puffs, the runner tumbles back and a "?" spins over their head.
 */
private fun DrawScope.drawWrongTurn(p: Float) {
    val u = 1.dp.toPx()
    val w = size.width
    val ground = size.height - 8.dp.toPx()
    drawLine(Leaf.copy(alpha = 0.25f), Offset(0f, ground + 3 * u), Offset(w, ground + 3 * u), strokeWidth = 4 * u, cap = StrokeCap.Round)
    // Signpost.
    val sx = w * 0.66f
    drawLine(Ink, Offset(sx, ground), Offset(sx, ground - 34 * u), 3 * u, StrokeCap.Round)
    val boardW = 52 * u
    val boardH = 22 * u
    val bump = ((p - 0.36f) / 0.08f).coerceIn(0f, 1f)
    val wobble = if (p in 0.36f..0.7f) sin((p - 0.36f) * 60f) * 6f * (1f - (p - 0.36f) / 0.34f) else 0f
    rotate(wobble, Offset(sx, ground - 34 * u)) {
        drawRoundRect(Color(0xFFFDE68A), Offset(sx - boardW / 2, ground - 56 * u), Size(boardW, boardH), androidx.compose.ui.geometry.CornerRadius(4 * u))
        drawRoundRect(Brick.copy(alpha = 0.7f), Offset(sx - boardW / 2, ground - 56 * u), Size(boardW, boardH), androidx.compose.ui.geometry.CornerRadius(4 * u), style = Stroke(1.5f * u))
        // Red cross stamps on (big, then settles).
        val stamp = ((p - 0.40f) / 0.12f).coerceIn(0f, 1f)
        if (stamp > 0f) {
            val sc = 1.8f - 0.8f * stamp
            val c = Offset(sx, ground - 45 * u)
            val r = 8 * u * sc
            val red = Color(0xFFDC2626).copy(alpha = stamp)
            drawLine(red, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), 3.5f * u, StrokeCap.Round)
            drawLine(red, Offset(c.x + r, c.y - r), Offset(c.x - r, c.y + r), 3.5f * u, StrokeCap.Round)
        }
    }
    // Runner position: dash in, then knocked back.
    val dash = FastOutSlowInEasing.transform((p / 0.36f).coerceIn(0f, 1f))
    val back = FastOutSlowInEasing.transform(((p - 0.38f) / 0.25f).coerceIn(0f, 1f))
    val x0 = w * START
    val hitX = sx - 18 * u
    val x = x0 + (hitX - x0) * dash - 46 * u * back
    // Footprints behind.
    var fx = x0
    var i = 0
    while (fx < minOf(x, hitX) - 10 * u) {
        val side = if (i % 2 == 0) -1f else 1f
        drawOval(Ink.copy(alpha = 0.3f), Offset(fx, ground - 2 * u + side * 2 * u), Size(5 * u, 3 * u))
        fx += 13 * u; i++
    }
    // Dust puffs at the bump.
    if (bump > 0f && p < 0.8f) {
        val k = ((p - 0.36f) / 0.4f).coerceIn(0f, 1f)
        for (j in 0..3) {
            val dx = (j - 1.5f) * 9 * u * (0.5f + k)
            drawCircle(Color(0xFFB8A58C).copy(alpha = 0.55f * (1f - k)), (4 + 5 * k) * u, Offset(hitX - 4 * u + dx, ground - (3 + 6 * k + j % 2 * 4) * u))
        }
    }
    // The runner: legs going while dashing, leaning back after the bump, then standing.
    val running = p < 0.36f
    val phase = dash * 7f * 2f * PI.toFloat()
    val tilt = if (p < 0.36f) 0f else -22f * (1f - ((p - 0.6f) / 0.2f).coerceIn(0f, 1f))
    rotate(tilt, Offset(x, ground)) {
        val hip = Offset(x, ground - 18 * u)
        val neck = Offset(x + (if (running) 3 else 0) * u, ground - 33 * u)
        val swing = if (running) sin(phase) else 0.25f
        for (sd in listOf(1f, -1f)) {
            val a = swing * sd
            val knee = Offset(hip.x + 7 * u * a, hip.y + 9 * u)
            drawLine(Ink, hip, knee, 3 * u, StrokeCap.Round)
            drawLine(Ink, knee, Offset(knee.x - 3 * u + 5 * u * a, ground), 3 * u, StrokeCap.Round)
            drawLine(Ink, Offset(neck.x, neck.y + 3 * u), Offset(neck.x + 8 * u * (if (running) -a else sd * 0.9f), neck.y + (if (running) 11 else -4) * u), 3 * u, StrokeCap.Round)
        }
        drawLine(Brick, hip, neck, 4 * u, StrokeCap.Round)
        drawCircle(Ink, 5 * u, Offset(neck.x + 2 * u, neck.y - 6 * u))
    }
    // "?" spinning above the head once they stand up.
    val think = ((p - 0.62f) / 0.15f).coerceIn(0f, 1f)
    if (think > 0f) {
        val c = Offset(x + 2 * u, ground - 56 * u)
        rotate(sin(p * 40f) * 15f, c) {
            drawCircle(Color.White.copy(alpha = think), 9 * u, c)
            drawCircle(Brick.copy(alpha = think), 9 * u, c, style = Stroke(1.5f * u))
            val q = Path().apply {
                moveTo(c.x - 3 * u, c.y - 2 * u)
                cubicTo(c.x - 3 * u, c.y - 6 * u, c.x + 3.5f * u, c.y - 6 * u, c.x + 3 * u, c.y - 1.5f * u)
                cubicTo(c.x + 2.5f * u, c.y + 0.5f * u, c.x, c.y + 0.5f * u, c.x, c.y + 2 * u)
            }
            drawPath(q, Brick.copy(alpha = think), style = Stroke(1.8f * u, cap = StrokeCap.Round))
            drawCircle(Brick.copy(alpha = think), 1.1f * u, Offset(c.x, c.y + 4.5f * u))
        }
    }
}
