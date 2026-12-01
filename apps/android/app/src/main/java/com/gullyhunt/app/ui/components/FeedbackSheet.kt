@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gullyhunt.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gullyhunt.app.R
import com.gullyhunt.play.FeedbackRules

/** The rating faces, worst to best (1–5). */
private val FACES = listOf("😞", "😕", "😐", "🙂", "😍")

private fun categoryLabel(c: String): Int = when (c) {
    "BUG" -> R.string.feedback_cat_bug
    "IDEA" -> R.string.feedback_cat_idea
    "RIDDLES" -> R.string.feedback_cat_riddles
    "PLACES" -> R.string.feedback_cat_places
    else -> R.string.feedback_cat_other
}

/**
 * Feedback bottom sheet (owner, 1 Dec 2026): how was it (1–5), what about, and an optional
 * message. `onSend(rating, category, message, done)`: call `done(sent)` when the send finished;
 * the sheet then closes on success. `asked` = the app opened it by itself (after some hunts).
 */
@Composable
fun FeedbackSheet(
    asked: Boolean,
    onDismiss: () -> Unit,
    onSend: (rating: Int, category: String, message: String, done: (Boolean) -> Unit) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var sending by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, modifier = Modifier.testTag("feedback_sheet")) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(if (asked) R.string.feedback_title_asked else R.string.feedback_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(stringResource(R.string.feedback_how), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FACES.forEachIndexed { i, face ->
                    val value = i + 1
                    val picked = rating == value
                    Surface(
                        shape = CircleShape,
                        color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (picked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.size(54.dp).clickable { rating = value }.testTag("feedback_rating_$value"),
                    ) {
                        Box(contentAlignment = Alignment.Center) { Text(face, fontSize = 28.sp) }
                    }
                }
            }
            if (rating > 0) {
                Text(
                    stringResource(listOf(R.string.feedback_r1, R.string.feedback_r2, R.string.feedback_r3, R.string.feedback_r4, R.string.feedback_r5)[rating - 1]),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(stringResource(R.string.feedback_about), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedbackRules.categories.forEach { c ->
                    FilterChip(
                        selected = category == c,
                        onClick = { category = if (category == c) "" else c },
                        label = { Text(stringResource(categoryLabel(c))) },
                        modifier = Modifier.testTag("feedback_cat_${c.lowercase()}"),
                    )
                }
            }
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(FeedbackRules.maxChars) },
                label = { Text(stringResource(R.string.feedback_message)) },
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.feedback_privacy), modifier = Modifier.weight(1f))
                        Text("${message.length}/${FeedbackRules.maxChars}")
                    }
                },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).testTag("feedback_message"),
            )
            Button(
                onClick = {
                    sending = true
                    onSend(rating, category.ifBlank { "OTHER" }, message) { ok -> sending = false; if (ok) onDismiss() }
                },
                enabled = rating > 0 && !sending,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("feedback_send"),
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.feedback_send))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.feedback_later)) }
        }
    }
}
