package com.gullyhunt.app.ui.components

import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gullyhunt.app.R
import kotlinx.coroutines.delay
import kotlin.math.sin

private val Parchment = Color(0xFFFDF0D5)
private val ParchmentEdge = Color(0xFFE8C98F)
private val Ink = Color(0xFF3B2416)
private val Brick = Color(0xFFC2410C)
private val Marigold = Color(0xFFF59E0B)
private val Leaf = Color(0xFF15803D)

/** Which of the three steps the hunt builder is on: 0 places, 1 riddles, 2 saving. */
private fun stepIndex(@StringRes stepRes: Int): Int = when (stepRes) {
    R.string.gen_step_riddles -> 1
    R.string.gen_step_saving -> 2
    else -> 0
}

/**
 * "Building your hunt": a little treasure map where a magnifying glass walks the lanes and
 * drops pins (finding places), a quill writes (riddles), and the chest shines (saving), with
 * a three-step checklist and rotating tips. Can't be dismissed (the hunt is being made).
 */
@Composable
fun BuildingHuntDialog(@StringRes stepRes: Int, locality: String) {
    val step = stepIndex(stepRes)
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val loop = rememberInfiniteTransition(label = "build")
    val walk by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "walk")
    val bob by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "bob")
    val t = if (animationsOn) walk else 0.7f
    val b = if (animationsOn) bob else 0.5f

    val tips = stringArrayResource(R.array.gen_tips)
    var tip by remember { mutableIntStateOf((System.currentTimeMillis() / 1000 % tips.size).toInt()) }
    LaunchedEffect(Unit) { while (true) { delay(3200); tip = (tip + 1) % tips.size } }

    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(2.dp, Marigold),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        ) {
            // Scrolls on short screens (landscape, small phones with large text) instead of cutting off.
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.generating_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                if (locality.isNotBlank()) {
                    Text("📍 $locality", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Canvas(Modifier.fillMaxWidth().height(170.dp)) { drawTreasureMap(step, t, b) }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepRow(0, step, R.string.gen_check_places, b)
                    StepRow(1, step, R.string.gen_check_riddles, b)
                    StepRow(2, step, R.string.gen_check_saving, b)
                }
                Surface(shape = RoundedCornerShape(14.dp), color = Marigold.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                    AnimatedContent(
                        targetState = tip,
                        transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                        label = "tip",
                    ) { i ->
                        Text(
                            tips[i],
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(index: Int, current: Int, @StringRes label: Int, bob: Float) {
    val done = index < current
    val active = index == current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Grows with the phone's text size, so the number / tick never gets squeezed.
        Box(
            Modifier.size((22f * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f)).dp).background(
                when {
                    done -> Leaf
                    active -> Marigold.copy(alpha = 0.35f + 0.4f * bob)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.fillMaxSize().padding(3.dp))
            } else {
                Text("${index + 1}", color = Ink, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Normal,
            color = if (index > current) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Pin spots along the loop (fractions of the path length). */
private val PIN_AT = listOf(0.12f, 0.31f, 0.5f, 0.69f, 0.88f)

private fun DrawScope.drawTreasureMap(step: Int, t: Float, bob: Float) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    // Parchment with a darker rim.
    drawRoundRect(Parchment, cornerRadius = CornerRadius(18 * u))
    drawRoundRect(ParchmentEdge, cornerRadius = CornerRadius(18 * u), style = Stroke(3 * u))
    // A few faint huts, a tree and a pond-free field.
    fun hut(cx: Float, cy: Float, s: Float) {
        val bw = 16 * u * s; val bh = 10 * u * s
        drawRect(Brick.copy(alpha = 0.16f), Offset(cx - bw / 2, cy - bh), Size(bw, bh))
        drawPath(Path().apply { moveTo(cx - bw * 0.65f, cy - bh); lineTo(cx, cy - bh - 8 * u * s); lineTo(cx + bw * 0.65f, cy - bh); close() }, Brick.copy(alpha = 0.22f))
    }
    hut(w * 0.18f, h * 0.30f, 1f); hut(w * 0.80f, h * 0.26f, 0.9f); hut(w * 0.55f, h * 0.88f, 0.8f); hut(w * 0.30f, h * 0.82f, 0.7f)
    drawCircle(Leaf.copy(alpha = 0.18f), 10 * u, Offset(w * 0.5f, h * 0.22f))
    drawCircle(Leaf.copy(alpha = 0.14f), 7 * u, Offset(w * 0.43f, h * 0.25f))
    // Compass rose in the corner.
    val cc = Offset(w - 26 * u, h - 26 * u)
    rotate(if (step == 0) t * 360f * 2 else 0f, cc) {
        drawPath(Path().apply { moveTo(cc.x, cc.y - 13 * u); lineTo(cc.x + 4 * u, cc.y); lineTo(cc.x, cc.y + 13 * u); lineTo(cc.x - 4 * u, cc.y); close() }, Ink.copy(alpha = 0.35f))
        drawPath(Path().apply { moveTo(cc.x, cc.y - 13 * u); lineTo(cc.x + 4 * u, cc.y); lineTo(cc.x - 4 * u, cc.y); close() }, Brick.copy(alpha = 0.8f))
    }

    // The walking loop (a closed lane through the village).
    val loop = Path().apply {
        moveTo(w * 0.12f, h * 0.55f)
        cubicTo(w * 0.12f, h * 0.15f, w * 0.45f, h * 0.42f, w * 0.62f, h * 0.18f)
        cubicTo(w * 0.78f, h * 0.0f, w * 0.95f, h * 0.45f, w * 0.80f, h * 0.62f)
        cubicTo(w * 0.66f, h * 0.80f, w * 0.40f, h * 0.60f, w * 0.30f, h * 0.72f)
        cubicTo(w * 0.20f, h * 0.84f, w * 0.12f, h * 0.75f, w * 0.12f, h * 0.55f)
    }
    val pm = PathMeasure().apply { setPath(loop, false) }
    val len = pm.length
    // Places step: the lane is drawn up to the magnifier; later steps: the whole loop.
    val drawn = if (step == 0) t else 1f
    val seg = Path()
    pm.getSegment(0f, len * drawn, seg, true)
    drawPath(seg, Brick.copy(alpha = 0.75f), style = Stroke(2.5f * u, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9 * u, 7 * u))))
    // Start flag.
    val start = pm.getPosition(0f)
    drawLine(Ink, start, Offset(start.x, start.y - 18 * u), 2 * u)
    drawPath(Path().apply { moveTo(start.x, start.y - 18 * u); lineTo(start.x + 11 * u, start.y - 14 * u); lineTo(start.x, start.y - 10 * u); close() }, Leaf)

    // Pins pop up as the lane reaches them.
    PIN_AT.forEach { f ->
        val shown = if (step == 0) ((drawn - f) / 0.06f).coerceIn(0f, 1f) else 1f
        if (shown > 0f) {
            val p = pm.getPosition(len * f)
            val hop = if (shown < 1f) (1f - shown) * 10 * u else 0f
            drawPin(p.x, p.y - hop, shown, u)
        }
    }

    when (step) {
        0 -> {
            // Magnifying glass walking just ahead of the lane.
            val p = pm.getPosition(len * t)
            val lens = Offset(p.x + 6 * u, p.y - 10 * u - 3 * u * bob)
            drawCircle(Color.White.copy(alpha = 0.55f), 13 * u, lens)
            drawCircle(Ink, 13 * u, lens, style = Stroke(3 * u))
            drawLine(Ink, Offset(lens.x + 9 * u, lens.y + 9 * u), Offset(lens.x + 20 * u, lens.y + 20 * u), 4.5f * u, StrokeCap.Round)
            drawArc(Color.White, 200f, 50f, false, Offset(lens.x - 9 * u, lens.y - 9 * u), Size(18 * u, 18 * u), style = Stroke(2 * u, cap = StrokeCap.Round))
        }
        1 -> {
            // A scroll in the middle with lines being written by a bobbing quill.
            val sx = w * 0.30f; val sy = h * 0.30f; val sw = w * 0.40f; val sh = h * 0.40f
            drawRoundRect(Color(0xFFFFFBF0), Offset(sx, sy), Size(sw, sh), CornerRadius(8 * u))
            drawRoundRect(ParchmentEdge, Offset(sx, sy), Size(sw, sh), CornerRadius(8 * u), style = Stroke(2 * u))
            val lines = 4
            val progress = t * lines
            for (i in 0 until lines) {
                val k = (progress - i).coerceIn(0f, 1f)
                if (k <= 0f) break
                val y = sy + sh * (0.25f + 0.17f * i)
                val wave = Path().apply {
                    moveTo(sx + 12 * u, y)
                    var x = 0f
                    val maxX = (sw - 24 * u) * k
                    while (x < maxX) { x += 4 * u; lineTo(sx + 12 * u + x, y + 2 * u * sin(x / (5 * u))) }
                }
                drawPath(wave, Ink.copy(alpha = 0.7f), style = Stroke(1.6f * u, cap = StrokeCap.Round))
            }
            val li = progress.toInt().coerceAtMost(lines - 1)
            val k = (progress - li).coerceIn(0f, 1f)
            val tip = Offset(sx + 12 * u + (sw - 24 * u) * k, sy + sh * (0.25f + 0.17f * li) - 2 * u * bob)
            // Quill: a feather leaning right.
            drawLine(Ink, tip, Offset(tip.x + 16 * u, tip.y - 26 * u), 2 * u, StrokeCap.Round)
            drawPath(Path().apply {
                moveTo(tip.x + 4 * u, tip.y - 6 * u)
                quadraticTo(tip.x + 24 * u, tip.y - 18 * u, tip.x + 18 * u, tip.y - 34 * u)
                quadraticTo(tip.x + 8 * u, tip.y - 22 * u, tip.x + 4 * u, tip.y - 6 * u)
                close()
            }, Marigold)
        }
        else -> {
            // The treasure chest, glowing.
            val c = Offset(w * 0.5f, h * 0.52f)
            drawCircle(Marigold.copy(alpha = 0.18f + 0.22f * bob), 42 * u, c)
            drawRoundRect(Color(0xFF92400E), Offset(c.x - 24 * u, c.y - 6 * u), Size(48 * u, 26 * u), CornerRadius(4 * u))
            drawRoundRect(Color(0xFFB45309), Offset(c.x - 24 * u, c.y - 20 * u), Size(48 * u, 16 * u), CornerRadius(8 * u))
            drawRect(Color(0xFFFBBF24), Offset(c.x - 4 * u, c.y - 8 * u), Size(8 * u, 10 * u))
            repeat(6) { i ->
                val a = Math.toRadians(i * 60.0 + bob * 30.0)
                val r = 34 * u + 6 * u * bob
                drawCircle(Color(0xFFFDE68A), 2.2f * u, Offset(c.x + (kotlin.math.cos(a) * r).toFloat(), c.y - 6 * u + (kotlin.math.sin(a) * r).toFloat()))
            }
        }
    }
}

private fun DrawScope.drawPin(x: Float, y: Float, alpha: Float, u: Float) {
    val head = Offset(x, y - 14 * u)
    drawPath(Path().apply { moveTo(x, y); lineTo(x - 6 * u, head.y + 3 * u); lineTo(x + 6 * u, head.y + 3 * u); close() }, Brick.copy(alpha = alpha))
    drawCircle(Brick.copy(alpha = alpha), 7.5f * u, head)
    drawCircle(Color.White.copy(alpha = alpha), 3 * u, head)
}
