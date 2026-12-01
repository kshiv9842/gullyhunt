package com.gullyhunt.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gullyhunt.play.Warmth
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val COLD = Color(0xFF3B82F6)
private val COOL = Color(0xFF22D3EE)
private val WARM = Color(0xFFFACC15)
private val HOT = Color(0xFFF97316)
private val FIRE = Color(0xFFDC2626)

/**
 * Analog "garam-thanda" gauge. The needle has one fixed position per [Warmth] band, so it
 * never reveals the exact distance (only the band, like the text meter it replaces).
 */
@Composable
fun WarmthMeter(warmth: Warmth?, label: String, modifier: Modifier = Modifier) {
    val target = when (warmth) {
        null -> 0f
        Warmth.COLD -> 0.08f
        Warmth.COOL -> 0.30f
        Warmth.WARM -> 0.52f
        Warmth.HOT -> 0.74f
        Warmth.ON_FIRE -> 0.94f
    }
    val position by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "warmthNeedle",
    )
    val bandColor = when (warmth) {
        null -> Color.Gray
        Warmth.COLD -> COLD
        Warmth.COOL -> COOL
        Warmth.WARM -> WARM
        Warmth.HOT -> HOT
        Warmth.ON_FIRE -> FIRE
    }
    val needleColor = MaterialTheme.colorScheme.onSurface
    val trackBg = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp)) {
            Canvas(modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth().height(120.dp)) {
                val stroke = 22.dp.toPx()
                val radius = minOf(size.width / 2f, size.height) - stroke / 2f - 4.dp.toPx()
                val center = Offset(size.width / 2f, size.height - 6.dp.toPx())
                val topLeft = Offset(center.x - radius, center.y - radius)
                val arcSize = Size(radius * 2, radius * 2)

                // Track + coloured arc (cold → hot, left → right).
                drawArc(trackBg, 180f, 180f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(
                    brush = Brush.sweepGradient(
                        // Sweep starts at 3 o'clock: 0.0 is the arc's right end too, so it must be FIRE
                        // (otherwise the round cap there shows the first colour, blue).
                        0.0f to FIRE, 0.50f to COLD, 0.62f to COOL, 0.75f to WARM, 0.88f to HOT, 1.0f to FIRE,
                        center = center,
                    ),
                    startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                )
                // Ticks between the five bands.
                for (i in 1..4) {
                    val a = PI * (1 - i / 5.0)
                    val inner = radius - stroke / 2f - 6.dp.toPx()
                    val outer = radius - stroke / 2f - 1.dp.toPx()
                    drawLine(
                        needleColor.copy(alpha = 0.35f),
                        Offset(center.x + (inner * cos(a)).toFloat(), center.y - (inner * sin(a)).toFloat()),
                        Offset(center.x + (outer * cos(a)).toFloat(), center.y - (outer * sin(a)).toFloat()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
                // Needle.
                val angle = PI * (1 - position)
                val len = radius - stroke / 2f - 10.dp.toPx()
                val tip = Offset(center.x + (len * cos(angle)).toFloat(), center.y - (len * sin(angle)).toFloat())
                drawLine(needleColor, center, tip, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(bandColor, radius = 9.dp.toPx(), center = center)
                drawCircle(needleColor, radius = 4.dp.toPx(), center = center)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (warmth == null) MaterialTheme.colorScheme.onSurfaceVariant else bandColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}
