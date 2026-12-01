package com.gullyhunt.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.engine.Engine
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import androidx.compose.runtime.LaunchedEffect
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Hint 3: a real Google map with only the current stop (and the player). Never the whole
 * route. Google place data may only be shown on a Google map, which this is.
 */
@Composable
fun HintMapCard(
    spot: LatLng,
    player: LatLng?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val animationsOn = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    // Starts high above the area, then flies down (tilted, turning) to the stop and the player.
    val camera = rememberCameraPositionState {
        position = if (animationsOn) CameraPosition(spot, 11.5f, 0f, -40f) else CameraPosition.fromLatLngZoom(spot, 16f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(!animationsOn) }
    // Mystery pin: pops in after landing.
    val pin = remember { Animatable(if (animationsOn) 0f else 1f) }
    LaunchedEffect(spot, player != null, mapLoaded) {
        if (!mapLoaded) return@LaunchedEffect
        val target = if (player != null) {
            // Frame the whole check-in circle and its radar waves, not just the pin.
            val m = Engine.checkinRadiusMeters * 2.4
            val dLat = m / 111_320.0
            val dLng = m / (111_320.0 * kotlin.math.cos(Math.toRadians(spot.latitude)).coerceAtLeast(0.01))
            val bounds = LatLngBounds.builder().include(player)
                .include(LatLng(spot.latitude + dLat, spot.longitude + dLng))
                .include(LatLng(spot.latitude - dLat, spot.longitude - dLng))
                .build()
            CameraUpdateFactory.newLatLngBounds(bounds, 60)
        } else {
            CameraUpdateFactory.newCameraPosition(CameraPosition(spot, 16.5f, 35f, 20f))
        }
        if (animationsOn) {
            runCatching { camera.animate(CameraUpdateFactory.newCameraPosition(CameraPosition(spot, 14f, 45f, 15f)), 1100) }
            runCatching { camera.animate(target, 900) }
            landed = true
            pin.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        } else {
            runCatching { camera.move(target) }
        }
    }
    // Radar waves from the check-in circle (two, half a beat apart). Only while on screen.
    val waves = rememberInfiniteTransition(label = "radar")
    val wave by waves.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    val r = Engine.checkinRadiusMeters
    Surface(
        shape = MaterialTheme.shapes.large,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.hint_map_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().height(280.dp).clip(MaterialTheme.shapes.medium)
            ) {
            GoogleMap(
                modifier = Modifier.matchParentSize(),
                cameraPositionState = camera,
                properties = MapProperties(mapType = MapType.NORMAL),
                uiSettings = MapUiSettings(zoomControlsEnabled = true, mapToolbarEnabled = false),
                onMapLoaded = { mapLoaded = true },
            ) {
                Marker(
                    state = remember(spot) { MarkerState(position = spot) },
                    title = stringResource(R.string.mystery_place),
                    alpha = pin.value.coerceIn(0f, 1f),
                    // A little hop: the pin's anchor rises and settles.
                    anchor = androidx.compose.ui.geometry.Offset(0.5f, 1f + 0.6f * (1f - pin.value)),
                )
                Circle(
                    center = spot,
                    radius = Engine.checkinRadiusMeters,
                    strokeColor = Color(0xFFC84314),
                    fillColor = Color(0x22C84314),
                    strokeWidth = 3f,
                )
                if (player != null) {
                    Marker(
                        state = remember(player) { MarkerState(position = player) },
                        title = stringResource(R.string.you_are_here),
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE),
                    )
                }
            }
            // Radar waves drawn over the map (cheap Compose drawing; recreating map circles
            // every frame allocated ~150 MB every few seconds). Touches pass through to the map.
            if (landed && animationsOn) {
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    val proj = camera.projection ?: return@Canvas
                    val c = proj.toScreenLocation(spot)
                    val edge = proj.toScreenLocation(LatLng(spot.latitude + r / 111_320.0, spot.longitude))
                    val rPx = kotlin.math.hypot((edge.x - c.x).toFloat(), (edge.y - c.y).toFloat())
                    if (rPx <= 0f) return@Canvas
                    val center = androidx.compose.ui.geometry.Offset(c.x.toFloat(), c.y.toFloat())
                    for (k in 0..1) {
                        val t = (wave + k * 0.5f) % 1f
                        val radius = rPx * (1f + 2.2f * FastOutSlowInEasing.transform(t))
                        drawCircle(Color(0xFFF59E0B).copy(alpha = 0.10f * (1f - t)), radius, center)
                        drawCircle(Color(0xFFF59E0B).copy(alpha = 0.85f * (1f - t)), radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
                    }
                }
            }
            }
            Text(
                stringResource(R.string.hint_map_detail, Engine.checkinRadiusMeters.toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
