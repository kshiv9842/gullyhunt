package com.gullyhunt.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.testTag
import com.gullyhunt.app.ui.components.isEnglishUi
import com.gullyhunt.engine.SpotType
import com.gullyhunt.play.aasPassCorrect
import com.gullyhunt.play.aasPassVisible
import com.gullyhunt.play.genericStage
import com.gullyhunt.play.typeNameEn
import com.gullyhunt.play.typeNameHi
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.app.ui.components.rememberInAppCamera
import com.gullyhunt.app.ui.theme.MarigoldTertiary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary

sealed interface PracticeState {
    data object Idle : PracticeState
    data object Checking : PracticeState
    data class Result(val ok: Boolean, val feedback: String) : PracticeState
}

private const val PAGES = 5

/**
 * First run (and Profile → "How to play"): what the game is, the two ways to play, one stop step
 * by step, what you earn, then practice: an Aas Pass riddle (no camera) and a photo find.
 * No points, nothing stored.
 */
@Composable
fun TutorialScreen(practice: PracticeState, onPracticePhoto: (Bitmap) -> Unit, onDone: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var riddleSolved by remember { mutableStateOf(false) }
    val camera = rememberInAppCamera(onPracticePhoto)
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                if (page > 0) TextButton(onClick = { page-- }) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDone, modifier = Modifier.testTag("tutorial_skip")) { Text(stringResource(R.string.skip)) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (page) {
                    0 -> {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier.size(200.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).align(Alignment.CenterHorizontally),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Map, contentDescription = null, tint = TerracottaPrimary, modifier = Modifier.size(110.dp))
                            Box(Modifier.align(Alignment.TopEnd).padding(20.dp).size(56.dp).clip(CircleShape).background(Color(0xFFF59E0B)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                        Text(stringResource(R.string.tut1_title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.tut1_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    1 -> {
                        Text(stringResource(R.string.tut_routes_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        StepCard(Icons.Filled.DirectionsWalk, MaterialTheme.colorScheme.primaryContainer, TerracottaPrimary, R.string.tut_route_walk_title, R.string.tut_route_walk_body)
                        StepCard(Icons.Filled.Home, Color(0xFFE0E7FF), Color(0xFF4338CA), R.string.tut_route_home_title, R.string.tut_route_home_body)
                        Note(Icons.Filled.Bedtime, R.string.tut_routes_night)
                    }
                    2 -> {
                        Text(stringResource(R.string.tut2_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        StepCard(Icons.Filled.MenuBook, MaterialTheme.colorScheme.primaryContainer, TerracottaPrimary, R.string.tut2_s1_title, R.string.tut2_s1_body)
                        StepCard(Icons.Filled.Speed, Color(0xFFFEF3C7), MarigoldTertiary, R.string.tut2_s2_title, R.string.tut2_s2_body)
                        StepCard(Icons.Filled.CameraAlt, Color(0xFFD1FAE5), NeemEmerald, R.string.tut2_s3_title, R.string.tut2_s3_body)
                        Note(Icons.Filled.Lightbulb, R.string.tut_hints)
                        Note(Icons.Filled.Shield, R.string.tut2_safety)
                    }
                    3 -> {
                        Text(stringResource(R.string.tut_earn_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        StepCard(Icons.Filled.Star, Color(0xFFFEF3C7), MarigoldTertiary, R.string.tut_earn_points_title, R.string.tut_earn_points_body)
                        StepCard(Icons.Filled.Verified, Color(0xFFFCE7F3), Color(0xFFBE185D), R.string.tut_earn_stamps_title, R.string.tut_earn_stamps_body)
                        StepCard(Icons.Filled.Flag, Color(0xFFFEE2E2), Color(0xFF8B1A1A), R.string.tut_earn_flag_title, R.string.tut_earn_flag_body)
                        StepCard(Icons.Filled.Groups, Color(0xFFE0F2FE), Color(0xFF0369A1), R.string.tut_earn_more_title, R.string.tut_earn_more_body)
                        Note(Icons.Filled.Info, R.string.tut_earn_no_money)
                    }
                    else -> {
                        Text(stringResource(R.string.tut3_tag), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.tut_practice_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        PracticeRiddle(onSolved = { riddleSolved = true })
                        if (riddleSolved) {
                            Text(stringResource(R.string.tut3_title), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.tut3_body), style = MaterialTheme.typography.bodyMedium)
                            when (practice) {
                                PracticeState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(22.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(stringResource(R.string.family_checking))
                                }
                                is PracticeState.Result -> Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = if (practice.ok) Color(0xFFD1FAE5) else MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (practice.ok) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = NeemEmerald, modifier = Modifier.size(32.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(stringResource(if (practice.ok) R.string.tut3_ok else R.string.tut3_try_again), style = MaterialTheme.typography.titleMedium)
                                            if (practice.feedback.isNotBlank()) Text(practice.feedback, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                                PracticeState.Idle -> OutlinedButton(onClick = { camera() }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.tut_practice_photo))
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(PAGES) { i ->
                    Box(
                        Modifier.padding(horizontal = 4.dp).height(8.dp).width(if (i == page) 24.dp else 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (i == page) TerracottaPrimary else MaterialTheme.colorScheme.outline)
                    )
                }
            }
            val last = page == PAGES - 1
            Button(
                onClick = { if (last) onDone() else page++ },
                // The riddle teaches the home route; the photo is optional (it needs the AI / something red).
                enabled = !last || riddleSolved,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("tutorial_next"),
            ) {
                Text(
                    stringResource(
                        when {
                            page == PAGES - 2 -> R.string.tut_try
                            last -> if (riddleSolved) R.string.tut_start_playing else R.string.tut_practice_first
                            else -> R.string.tut_next
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
    }
}

/** A real Aas Pass stage, offline: a wrong pick removes one wrong choice, as in the game. */
@Composable
private fun PracticeRiddle(onSolved: () -> Unit) {
    val stage = remember { genericStage("tutorial") }
    var wrong by remember { mutableIntStateOf(0) }
    var solved by remember { mutableStateOf(false) }
    val en = isEnglishUi()
    fun label(o: String) = SpotType.entries.firstOrNull { it.name == o }?.let { if (en) typeNameEn(it) else typeNameHi(it) } ?: o
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.aas_badge), style = MaterialTheme.typography.labelMedium, color = Color(0xFF4338CA))
            Text(if (en) stage.riddleEn else stage.riddleHi, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.aas_ask_type), style = MaterialTheme.typography.titleSmall)
            if (solved) {
                Text(stringResource(R.string.tut_practice_riddle_ok, label(stage.answer)), color = NeemEmerald, style = MaterialTheme.typography.titleSmall)
            } else {
                aasPassVisible(stage, wrong).forEach { o ->
                    OutlinedButton(
                        onClick = { if (aasPassCorrect(stage, o)) { solved = true; onSolved() } else wrong++ },
                        modifier = Modifier.fillMaxWidth().testTag("tutorial_option"),
                    ) { Text(label(o)) }
                }
                if (wrong > 0) Text(stringResource(R.string.tut_practice_riddle_wrong), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Note(icon: ImageVector, text: Int) {
    Surface(shape = MaterialTheme.shapes.medium, color = Color(0xFFECFDF5), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = NeemEmerald)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF065F46))
        }
    }
}

@Composable
private fun StepCard(icon: ImageVector, bg: Color, tint: Color, title: Int, body: Int) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(bg), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
