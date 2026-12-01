package com.gullyhunt.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Church
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Water
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.engine.SpotType
import com.gullyhunt.play.Stamp

fun stampLabel(s: Stamp): Int = when (s) {
    Stamp.RELIGIOUS -> R.string.stamp_religious
    Stamp.SCHOOL -> R.string.stamp_school
    Stamp.HAND_PUMP -> R.string.stamp_hand_pump
    Stamp.SHOP -> R.string.stamp_shop
    Stamp.PANCHAYAT -> R.string.stamp_panchayat
    Stamp.TREE -> R.string.stamp_tree
    Stamp.STATUE -> R.string.stamp_statue
    Stamp.PLAYGROUND -> R.string.stamp_playground
    Stamp.WATER_TANK -> R.string.stamp_water_tank
    Stamp.BUS_STOP -> R.string.stamp_bus_stop
    Stamp.WATER_FROM_AFAR -> R.string.stamp_water
    Stamp.CHALLENGE -> R.string.stamp_challenge
}

fun stampIcon(s: Stamp): ImageVector = when (s) {
    Stamp.RELIGIOUS -> Icons.Filled.Church
    Stamp.SCHOOL -> Icons.Filled.School
    Stamp.HAND_PUMP -> Icons.Filled.WaterDrop
    Stamp.SHOP -> Icons.Filled.Storefront
    Stamp.PANCHAYAT -> Icons.Filled.AccountBalance
    Stamp.TREE -> Icons.Filled.Forest
    Stamp.STATUE -> Icons.Filled.EmojiEvents
    Stamp.PLAYGROUND -> Icons.Filled.Park
    Stamp.WATER_TANK -> Icons.Filled.Water
    Stamp.BUS_STOP -> Icons.Filled.DirectionsBus
    Stamp.WATER_FROM_AFAR -> Icons.Filled.Waves
    Stamp.CHALLENGE -> Icons.Filled.PhotoCamera
}

fun stampColor(s: Stamp): Color = when (s) {
    Stamp.RELIGIOUS -> Color(0xFFC2410C)
    Stamp.SCHOOL -> Color(0xFF4338CA)
    Stamp.HAND_PUMP -> Color(0xFF0369A1)
    Stamp.SHOP -> Color(0xFFB45309)
    Stamp.PANCHAYAT -> Color(0xFF7C3AED)
    Stamp.TREE -> Color(0xFF4D7C0F)
    Stamp.STATUE -> Color(0xFFBE185D)
    Stamp.PLAYGROUND -> Color(0xFF047857)
    Stamp.WATER_TANK -> Color(0xFF0E7490)
    Stamp.BUS_STOP -> Color(0xFF1D4ED8)
    Stamp.WATER_FROM_AFAR -> Color(0xFF0F766E)
    Stamp.CHALLENGE -> Color(0xFF9D174D)
}

/** Stamps from every stop checked in across the player's hunts (Ghar Mode gives none). */
fun collectedStamps(hunts: List<Hunt>): Set<Stamp> = hunts.flatMap { hunt ->
    hunt.spots.filter { it.spotCompleted && !it.solvedFromHome && !it.isQuizOnly }.mapNotNull { spot ->
        Stamp.forStop(SpotType.entries.firstOrNull { it.name == spot.category }, spot.isChallenge, hunt.isHome)
    }
}.toSet()

@Composable
fun StampProgressCard(collected: Set<Stamp>, onOpen: () -> Unit) {
    val total = Stamp.entries.size
    val next = Stamp.entries.firstOrNull { it !in collected }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onOpen),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stamp_book_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.stamp_count, collected.size, total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stamp.entries.forEach { s ->
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                            .then(if (s in collected) Modifier.background(stampColor(s)) else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    )
                }
            }
            Text(
                if (next == null) stringResource(R.string.stamp_all_done) else stringResource(R.string.stamp_next, stringResource(stampLabel(next))),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A stamp as a round badge: filled when collected, dashed "?" when not yet. */
@Composable
fun StampBadge(stamp: Stamp, collected: Boolean, size: Int = 72) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = CircleShape,
            color = if (collected) stampColor(stamp) else MaterialTheme.colorScheme.surface,
            border = if (collected) null else BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(size.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (collected) Icon(stampIcon(stamp), contentDescription = null, tint = Color.White, modifier = Modifier.size((size / 2).dp))
                else Text("?", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.outline)
            }
        }
        Text(
            stringResource(stampLabel(stamp)),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = if (collected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun StampBookScreen(collected: Set<Stamp>, onBack: () -> Unit) {
    val total = Stamp.entries.size
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(3) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    Text(stringResource(R.string.stamp_book_title), style = MaterialTheme.typography.headlineMedium)
                }
            }
            item(span = { GridItemSpan(3) }) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.stamp_count, collected.size, total), style = MaterialTheme.typography.headlineSmall)
                        LinearProgressIndicator(
                            progress = { collected.size / total.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Text(stringResource(R.string.stamp_reward), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(Stamp.entries) { s -> StampBadge(s, s in collected) }
            item(span = { GridItemSpan(3) }) { Spacer(Modifier.width(1.dp)) }
        }
    }
}
