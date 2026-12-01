package com.gullyhunt.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.app.ui.components.rememberInAppCamera
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary
import com.gullyhunt.app.ui.viewmodel.FamilyState
import com.gullyhunt.play.HomeRules

/** "Parivaar ke liye ghar ki khoj": hide things at home, photo each spot, pass the phone. */
@Composable
fun FamilyHuntScreen(
    state: FamilyState,
    onTitle: (String) -> Unit,
    onAddStop: (Bitmap, String) -> Unit,
    onRemoveStop: (Int) -> Unit,
    onSave: () -> Unit,
    onStartPlaying: () -> Unit,
    onAttempt: (Bitmap) -> Unit,
    onReveal: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    var newSpot by remember { mutableStateOf<Bitmap?>(null) }
    val cameraForSpot = rememberInAppCamera { newSpot = it }
    val cameraForAttempt = rememberInAppCamera(onAttempt)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                if (state !is FamilyState.Setup || state.stops.isNotEmpty()) {
                    TextButton(onClick = onReset) { Text(stringResource(R.string.family_reset)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = TerracottaPrimary, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.mode_family), style = MaterialTheme.typography.headlineMedium)
            }

            when (state) {
                FamilyState.Loading -> CircularProgressIndicator()

                is FamilyState.Setup -> {
                    Text(stringResource(R.string.family_setup_how, HomeRules.familyMinStops, HomeRules.familyMaxStops), style = MaterialTheme.typography.bodyMedium)
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(stringResource(R.string.family_privacy), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                    var title by remember { mutableStateOf(state.title) }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(40); onTitle(title) },
                        label = { Text(stringResource(R.string.family_title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.stops.forEachIndexed { i, (img, hint) ->
                        Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.family_stop_n, i + 1), style = MaterialTheme.typography.titleSmall)
                                    Text(hint, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton(onClick = { onRemoveStop(i) }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.family_remove)) }
                            }
                        }
                    }
                    if (state.stops.size < HomeRules.familyMaxStops) {
                        OutlinedButton(onClick = cameraForSpot, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.family_add_spot))
                        }
                    }
                    Button(
                        onClick = onSave,
                        enabled = state.stops.size >= HomeRules.familyMinStops,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                    ) { Text(stringResource(R.string.family_ready)) }
                    Text(stringResource(R.string.family_no_points), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                is FamilyState.HandOver -> {
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.family_handover_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.family_handover_detail, state.count), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Button(onClick = onStartPlaying, modifier = Modifier.fillMaxWidth().height(60.dp)) { Text(stringResource(R.string.family_start)) }
                }

                is FamilyState.Playing -> {
                    if (state.title.isNotBlank()) Text("“${state.title}”", style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.family_progress, state.index + 1, state.count), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.family_hint_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(state.hint.ifBlank { stringResource(R.string.family_no_hint) }, style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    state.feedback?.let {
                        Text(
                            if (state.lastOk == true) stringResource(R.string.family_found_prev) + " " + it
                            else it.ifBlank { stringResource(R.string.family_not_yet) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.lastOk == true) NeemEmerald else MaterialTheme.colorScheme.error,
                        )
                    }
                    state.reveal?.let {
                        Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)))
                    }
                    if (state.checking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.family_checking))
                        }
                    } else {
                        Button(onClick = cameraForAttempt, modifier = Modifier.fillMaxWidth().height(58.dp)) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.family_found_it))
                        }
                        if (state.reveal == null) TextButton(onClick = onReveal) { Text(stringResource(R.string.family_reveal)) }
                    }
                }

                is FamilyState.Done -> {
                    Spacer(Modifier.height(20.dp))
                    Icon(Icons.Filled.Celebration, contentDescription = null, tint = TerracottaPrimary, modifier = Modifier.size(72.dp).align(Alignment.CenterHorizontally))
                    Text(stringResource(R.string.family_done_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.family_done_detail, state.count), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Button(onClick = onReset, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(stringResource(R.string.family_new)) }
                }
            }
        }
    }

    newSpot?.let { photo ->
        var hint by remember(photo) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newSpot = null },
            title = { Text(stringResource(R.string.family_hint_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.family_hint_help), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = hint,
                        onValueChange = { hint = it.take(HomeRules.familyHintMaxChars) },
                        label = { Text(stringResource(R.string.family_hint_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = hint.isNotBlank(), onClick = { onAddStop(photo, hint); newSpot = null }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { newSpot = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
