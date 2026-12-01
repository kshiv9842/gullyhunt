package com.gullyhunt.app.ui.components

import androidx.compose.ui.res.stringResource
import com.gullyhunt.app.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary
import kotlin.math.max

@Composable
fun WalkingLoopMapCard(
    hunt: Hunt,
    selectedSpotIndex: Int,
    onSelectSpot: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val surfaceBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NeemEmerald.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = NeemEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.map_safe_loop),
                        style = MaterialTheme.typography.labelMedium,
                        color = NeemEmerald
                    )
                }

                Text(
                    text = "${String.format("%.1f", hunt.totalDistanceKm)} km",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(surfaceBg, MaterialTheme.colorScheme.surface)
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        shape = MaterialTheme.shapes.medium
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 34.dp.toPx()
                    val usableW = (size.width - pad * 2f).coerceAtLeast(40f)
                    val usableH = (size.height - pad * 2f).coerceAtLeast(40f)

                    // Subtle neighborhood block grid lines
                    val stepX = size.width / 6f
                    val stepY = size.height / 5f
                    for (i in 1..5) {
                        drawLine(
                            color = gridColor,
                            start = Offset(stepX * i, 0f),
                            end = Offset(stepX * i, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                    for (j in 1..4) {
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, stepY * j),
                            end = Offset(size.width, stepY * j),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val allLats = listOf(hunt.startLat) + hunt.spots.map { it.latitude }
                    val allLngs = listOf(hunt.startLng) + hunt.spots.map { it.longitude }
                    val minLat = allLats.minOrNull() ?: 0.0
                    val maxLat = allLats.maxOrNull() ?: 0.0
                    val minLng = allLngs.minOrNull() ?: 0.0
                    val maxLng = allLngs.maxOrNull() ?: 0.0
                    val latSpan = max(maxLat - minLat, 0.001)
                    val lngSpan = max(maxLng - minLng, 0.001)

                    fun toPoint(lat: Double, lng: Double): Offset {
                        val x = pad + (((lng - minLng) / lngSpan).toFloat()) * usableW
                        val y = pad + ((1f - ((lat - minLat) / latSpan).toFloat())) * usableH
                        return Offset(x, y)
                    }

                    val startPoint = toPoint(hunt.startLat, hunt.startLng)
                    val spotPoints = hunt.spots.map { toPoint(it.latitude, it.longitude) }

                    if (spotPoints.isNotEmpty()) {
                        // Draw closed safe walking loop path returning to startPoint
                        val loopPath = Path().apply {
                            moveTo(startPoint.x, startPoint.y)
                            spotPoints.forEach { pt -> lineTo(pt.x, pt.y) }
                            close()
                        }
                        drawPath(
                            path = loopPath,
                            color = TerracottaPrimary.copy(alpha = 0.55f),
                            style = Stroke(
                                width = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)
                            )
                        )
                    }

                    // Draw Start / Finish marker
                    drawCircle(
                        color = Color.White,
                        radius = 10.dp.toPx(),
                        center = startPoint
                    )
                    drawCircle(
                        color = IndigoSecondary,
                        radius = 7.dp.toPx(),
                        center = startPoint
                    )

                    // Draw spot nodes
                    spotPoints.forEachIndexed { idx, pt ->
                        val spot = hunt.spots[idx]
                        val isSelected = idx == selectedSpotIndex
                        val nodeColor = when {
                            spot.spotCompleted -> NeemEmerald
                            isSelected -> TerracottaPrimary
                            else -> IndigoSecondary
                        }
                        if (isSelected) {
                            drawCircle(
                                color = nodeColor.copy(alpha = 0.22f),
                                radius = 20.dp.toPx(),
                                center = pt
                            )
                        }
                        drawCircle(
                            color = Color.White,
                            radius = 13.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = nodeColor,
                            radius = 10.5.dp.toPx(),
                            center = pt
                        )

                        drawLabelCentered(
                            textMeasurer = textMeasurer,
                            label = if (spot.spotCompleted) "✓" else "${idx + 1}",
                            center = pt
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Tappable spot selector pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                hunt.spots.forEachIndexed { idx, spot ->
                    val selected = idx == selectedSpotIndex
                    val bgColor = when {
                        spot.spotCompleted -> NeemEmerald.copy(alpha = if (selected) 0.24f else 0.12f)
                        selected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val borderColor = when {
                        spot.spotCompleted -> NeemEmerald
                        selected -> MaterialTheme.colorScheme.primary
                        else -> Color.Transparent
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .testTag("spot_pill_$idx")
                            .clip(RoundedCornerShape(50))
                            .background(bgColor)
                            .border(1.5.dp, borderColor, RoundedCornerShape(50))
                            .clickable { onSelectSpot(idx) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (spot.spotCompleted) NeemEmerald
                                    else if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.secondary
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (spot.spotCompleted) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stringResource(R.string.cd_spot_done),
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Text(
                                    text = "${idx + 1}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = spot.name.take(18),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabelCentered(
    textMeasurer: TextMeasurer,
    label: String,
    center: Offset
) {
    val result = textMeasurer.measure(
        text = label,
        style = TextStyle(
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    )
    drawText(
        textLayoutResult = result,
        topLeft = Offset(
            x = center.x - result.size.width / 2f,
            y = center.y - result.size.height / 2f
        )
    )
}
