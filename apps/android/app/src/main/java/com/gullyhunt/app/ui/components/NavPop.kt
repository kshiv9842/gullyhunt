package com.gullyhunt.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val SparkColors = listOf(Color(0xFFF59E0B), Color(0xFFC2410C), Color(0xFFFBBF24), Color(0xFF15803D))

/**
 * Bottom-nav icon that pops when tapped: it jumps up, grows, wiggles and settles on a spring,
 * while a few marigold sparks fly out. `taps` changes on every tap (also on the current tab).
 * Skipped when the phone's "Remove animations" setting is on.
 */
@Composable
fun NavPopIcon(icon: ImageVector, contentDescription: String, taps: Int) {
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val haptic = LocalHapticFeedback.current
    val lift = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val tilt = remember { Animatable(0f) }
    val spark = remember { Animatable(1f) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!animationsOn) return@LaunchedEffect
        coroutineScope {
            launch { lift.snapTo(0f); lift.animateTo(1f, tween(110, easing = FastOutSlowInEasing)); lift.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
            launch { scale.snapTo(1f); scale.animateTo(1.28f, tween(110)); scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
            launch { tilt.snapTo(-14f); tilt.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = Spring.StiffnessMedium)) }
            launch { spark.snapTo(0f); spark.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        }
    }
    val liftPx = with(LocalDensity.current) { 7.dp.toPx() }
    Box(contentAlignment = Alignment.Center) {
        if (spark.value < 1f) {
            Canvas(Modifier.size(44.dp)) {
                val t = spark.value
                val reach = size.minDimension * (0.25f + 0.45f * t)
                repeat(6) { i ->
                    val a = Math.toRadians(-90.0 + i * 60.0 + 20.0 * t)
                    val c = Offset(center.x + (cos(a) * reach).toFloat(), center.y - liftPx * 0.5f + (sin(a) * reach).toFloat())
                    drawCircle(SparkColors[i % SparkColors.size].copy(alpha = 1f - t), radius = 2.6.dp.toPx() * (1f - 0.5f * t), center = c)
                }
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.graphicsLayer {
                translationY = -lift.value * liftPx
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = tilt.value
            },
        )
    }
}

/**
 * Bottom-nav wallpaper: a faint village skyline (huts, neem tree, water tank, bus-stop sign,
 * a kite). When the tab changes, footprints walk along the ground from the
 * old tab to the new one, once. Static otherwise (no endless animation, no battery drain).
 */
@Composable
fun NavWallpaper(selectedIndex: Int, count: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val base = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer
    val earth = Color(0xFFC2410C)
    val leaf = Color(0xFF15803D)
    val sky = Color(0xFFF59E0B)
    // The skyline stands on the top edge of the system navigation bar (gesture strip / buttons).
    val navBarPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(LocalDensity.current).toFloat()
    val walk = remember { Animatable(1f) }
    val from = remember { androidx.compose.runtime.mutableIntStateOf(selectedIndex) }
    val to = remember { androidx.compose.runtime.mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex < 0 || selectedIndex == to.intValue) return@LaunchedEffect
        from.intValue = to.intValue
        to.intValue = selectedIndex
        if (!animationsOn || from.intValue < 0) return@LaunchedEffect
        walk.snapTo(0f)
        walk.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    Canvas(modifier) {
        drawRect(base)
        val w = size.width
        val h = size.height
        // Fixed size (not the bar's height): rises behind the labels at most, never the icons.
        val ground = h - navBarPx - 1.dp.toPx()
        // Rolling ground line.
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, ground)
            var x = 0f
            while (x <= w) { lineTo(x, ground - 3.dp.toPx() * sin(x / w * 6.28f * 3f)); x += 8f }
            lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(path, leaf.copy(alpha = 0.17f))
        val u = 2.9.dp.toPx()
        fun hut(cx: Float, s: Float) {
            val bw = 5.5f * u * s
            val bh = 3.2f * u * s
            drawRect(earth.copy(alpha = 0.15f), Offset(cx - bw / 2, ground - bh), androidx.compose.ui.geometry.Size(bw, bh))
            val roof = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - bw * 0.65f, ground - bh); lineTo(cx, ground - bh - 2.6f * u * s); lineTo(cx + bw * 0.65f, ground - bh); close()
            }
            drawPath(roof, earth.copy(alpha = 0.22f))
        }
        fun tree(cx: Float, s: Float) {
            drawRect(earth.copy(alpha = 0.17f), Offset(cx - 0.35f * u * s, ground - 4f * u * s), androidx.compose.ui.geometry.Size(0.7f * u * s, 4f * u * s))
            drawCircle(leaf.copy(alpha = 0.19f), 2.6f * u * s, Offset(cx, ground - 5.2f * u * s))
            drawCircle(leaf.copy(alpha = 0.15f), 1.9f * u * s, Offset(cx - 2f * u * s, ground - 4.3f * u * s))
            drawCircle(leaf.copy(alpha = 0.15f), 1.9f * u * s, Offset(cx + 2f * u * s, ground - 4.5f * u * s))
        }
        fun tank(cx: Float) {
            val legs = 3.6f * u
            drawLine(earth.copy(alpha = 0.17f), Offset(cx - 1.4f * u, ground), Offset(cx - 1f * u, ground - legs), strokeWidth = 1.5.dp.toPx())
            drawLine(earth.copy(alpha = 0.17f), Offset(cx + 1.4f * u, ground), Offset(cx + 1f * u, ground - legs), strokeWidth = 1.5.dp.toPx())
            drawRoundRect(Color(0xFF0E7490).copy(alpha = 0.17f), Offset(cx - 1.8f * u, ground - legs - 2.4f * u), androidx.compose.ui.geometry.Size(3.6f * u, 2.4f * u), androidx.compose.ui.geometry.CornerRadius(0.5f * u))
        }
        fun busStop(cx: Float) {
            drawLine(earth.copy(alpha = 0.20f), Offset(cx, ground), Offset(cx, ground - 4.8f * u), strokeWidth = 1.5.dp.toPx())
            drawCircle(sky.copy(alpha = 0.27f), 0.9f * u, Offset(cx, ground - 5.3f * u))
        }
        // The skyline, spread under the five tabs.
        hut(w * 0.06f, 0.9f); tree(w * 0.17f, 0.85f); busStop(w * 0.29f); hut(w * 0.40f, 0.7f)
        tank(w * 0.52f); tree(w * 0.64f, 1f); hut(w * 0.77f, 0.85f); tree(w * 0.90f, 0.7f); hut(w * 0.97f, 0.6f)
        // A small kite in the gap between the last two tabs, near the top.
        val kx = w * 0.8f
        val ky = 9.dp.toPx()
        val kite = androidx.compose.ui.graphics.Path().apply {
            moveTo(kx, ky - 1.3f * u); lineTo(kx + 1f * u, ky); lineTo(kx, ky + 1.3f * u); lineTo(kx - 1f * u, ky); close()
        }
        drawPath(kite, Color(0xFFBE185D).copy(alpha = 0.27f))
        drawLine(Color(0xFFBE185D).copy(alpha = 0.17f), Offset(kx, ky + 1.3f * u), Offset(kx - 2.5f * u, ky + 4.5f * u), strokeWidth = 1.dp.toPx())
        // Footprints walk just above the ground (no drawn trail, so they stand out).
        val trailY = ground - 1.2f * u
        val step = Color(0xFF7C2D12)
        // Footprints walking from the old tab to the new one.
        val t = walk.value
        if (t < 1f && count > 0) {
            val fx = (from.intValue + 0.5f) / count * w
            val tx = (to.intValue + 0.5f) / count * w
            val steps = 7
            for (i in 0..steps) {
                val p = i / steps.toFloat()
                if (p > t) break
                val px = fx + (tx - fx) * p
                val alpha = (0.8f * (1f - (t - p) * 1.3f)).coerceIn(0f, 0.8f)
                val side = if (i % 2 == 0) -1f else 1f
                drawOval(
                    step.copy(alpha = alpha),
                    topLeft = Offset(px - 2.4.dp.toPx(), trailY + side * 2.6.dp.toPx() - 1.6.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(4.8.dp.toPx(), 3.2.dp.toPx()),
                )
            }
        }
    }
}
