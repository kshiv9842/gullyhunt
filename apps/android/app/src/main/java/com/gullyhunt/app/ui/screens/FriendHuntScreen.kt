package com.gullyhunt.app.ui.screens

import androidx.compose.material3.FilterChip
import androidx.compose.foundation.horizontalScroll
import com.gullyhunt.play.FriendQuizRules
import com.gullyhunt.app.ui.viewmodel.QuizSource
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.testTag
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.data.model.SpotCategory
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.viewmodel.FriendDraft
import com.gullyhunt.play.FriendRules

private val FriendBlue = Color(0xFF4338CA)

@Composable
fun FriendHuntScreen(
    draft: FriendDraft,
    onStart: () -> Unit,
    onToggle: (String) -> Unit,
    onNext: () -> Unit,
    onBackToPick: () -> Unit,
    onRiddle: (String, String) -> Unit,
    onTitle: (String) -> Unit,
    onAi: () -> Unit,
    onCreate: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
    onQuiz: (Boolean) -> Unit = {},
    onArea: (String) -> Unit = {},
    onPaheliyan: () -> Unit = {},
    onAddPaheli: (com.gullyhunt.play.PaheliPack?) -> Unit = {},
    onAddAboutMe: (Int, List<String>, Int) -> Boolean = { _, _, _ -> false },
    onRemoveQuizItem: (Int) -> Unit = {},
    onQuizTitle: (String) -> Unit = {},
    onCreateQuiz: () -> Unit = {},
    onReset: () -> Unit = {},
) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    when (draft) {
                        is FriendDraft.Write -> onBackToPick()
                        is FriendDraft.Quiz, is FriendDraft.Pick, is FriendDraft.Error -> onReset()
                        else -> onBack()
                    }
                }) { Text(stringResource(R.string.back)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = FriendBlue, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    if (draft is FriendDraft.Pick || draft is FriendDraft.Write) {
                        Text(
                            stringResource(R.string.friend_step, if (draft is FriendDraft.Pick) 1 else 2),
                            style = MaterialTheme.typography.labelLarge, color = FriendBlue,
                        )
                    }
                    Text(stringResource(R.string.friend_title), style = MaterialTheme.typography.headlineMedium, color = IndigoSecondary)
                }
            }

            when (draft) {
                FriendDraft.Idle -> {
                    Text(stringResource(R.string.fq_where_title), style = MaterialTheme.typography.titleLarge)
                    // A. The friend's own area: famous places, history.
                    var area by remember { mutableStateOf("") }
                    ChoiceCard(R.string.fq_area_title, R.string.fq_area_body) {
                        OutlinedTextField(
                            value = area,
                            onValueChange = { area = it.take(60) },
                            label = { Text(stringResource(R.string.fq_area_label)) },
                            placeholder = { Text(stringResource(R.string.fq_area_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("fq_area"),
                        )
                        Button(onClick = { onArea(area) }, enabled = area.trim().length >= 2, colors = ButtonDefaults.buttonColors(containerColor = FriendBlue), modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.fq_area_go))
                        }
                    }
                    // B. Places near me (the friend walks to them).
                    ChoiceCard(R.string.fq_near_title, R.string.fq_near_body) {
                        OutlinedButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.friend_find_places)) }
                    }
                    // C. No place needed: desi paheliyan (+ "about me").
                    ChoiceCard(R.string.fq_paheli_title, R.string.fq_paheli_body) {
                        OutlinedButton(onClick = onPaheliyan, modifier = Modifier.fillMaxWidth().testTag("fq_paheliyan")) { Text(stringResource(R.string.fq_paheli_go)) }
                    }
                }
                is FriendDraft.Quiz -> QuizEditor(draft, onAddPaheli, onAddAboutMe, onRemoveQuizItem, onQuizTitle, onCreateQuiz)
                FriendDraft.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.fq_loading))
                }
                is FriendDraft.Error -> {
                    Text(draft.message.asString(), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onStart) { Text(stringResource(R.string.friend_retry)) }
                }
                is FriendDraft.Pick -> {
                    Text(stringResource(R.string.friend_pick_n, FriendRules.minStops, FriendRules.maxStops), style = MaterialTheme.typography.titleLarge)
                    draft.candidates.forEach { s ->
                        val on = s.id in draft.selected
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = if (on) BorderStroke(2.dp, FriendBlue) else null,
                            shadowElevation = if (on) 0.dp else 1.dp,
                            modifier = Modifier.fillMaxWidth().clickable { onToggle(s.id) },
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (on) FriendBlue else Color.Transparent,
                                    border = if (on) null else BorderStroke(2.dp, Color(0xFFA5B4FC)),
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    if (on) Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.name.ifBlank { stringResource(SpotCategory.of(s.type).labelRes) }, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        stringResource(R.string.friend_place_meta, stringResource(SpotCategory.of(s.type).labelRes), draft.distances[s.id] ?: 0),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    SafeNote()
                    Button(
                        onClick = onNext,
                        enabled = draft.selected.size >= FriendRules.minStops,
                        colors = ButtonDefaults.buttonColors(containerColor = FriendBlue),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text(stringResource(R.string.friend_next_write, draft.selected.size), style = MaterialTheme.typography.titleMedium) }
                }
                is FriendDraft.Write -> {
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = onTitle,
                        label = { Text(stringResource(R.string.friend_for_whom)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // How the friend plays: walk to the places (riddles) or from home (Gaon Quiz).
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(false to R.string.friend_mode_walk, true to R.string.friend_mode_quiz).forEach { (q, label) ->
                            FilterChip(
                                selected = draft.quiz == q,
                                onClick = { onQuiz(q) },
                                label = { Text(stringResource(label)) },
                                modifier = Modifier.weight(1f).testTag(if (q) "friend_mode_quiz" else "friend_mode_walk"),
                            )
                        }
                    }
                    if (draft.quiz) {
                        Text(stringResource(R.string.friend_quiz_note), style = MaterialTheme.typography.bodyMedium)
                        draft.stops.forEachIndexed { i, s -> Text("${i + 1}. ${s.name}", style = MaterialTheme.typography.titleSmall) }
                    }
                    if (!draft.quiz) draft.stops.forEachIndexed { i, s ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row {
                                    Text("${i + 1}. ${s.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    if (s.id in draft.aiIds) Text(stringResource(R.string.friend_by_ai), style = MaterialTheme.typography.labelMedium, color = FriendBlue)
                                }
                                OutlinedTextField(
                                    value = draft.riddles[s.id].orEmpty(),
                                    onValueChange = { onRiddle(s.id, it) },
                                    placeholder = { Text(stringResource(R.string.friend_riddle_hint)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (!draft.quiz) {
                        Text(stringResource(R.string.friend_no_names), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = onAi, enabled = !draft.aiWriting, modifier = Modifier.fillMaxWidth()) {
                            if (draft.aiWriting) CircularProgressIndicator(Modifier.size(18.dp)) else Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.friend_ai_fill))
                        }
                    }
                    draft.problem?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
                    Button(onClick = onCreate, colors = ButtonDefaults.buttonColors(containerColor = NeemEmerald), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(stringResource(R.string.friend_create), style = MaterialTheme.typography.titleMedium)
                    }
                }
                is FriendDraft.Created -> {
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.friend_created), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Surface(shape = MaterialTheme.shapes.large, color = Color(0xFFEEF2FF), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.crew_code, draft.code), style = MaterialTheme.typography.headlineMedium, color = IndigoSecondary)
                            Text(stringResource(R.string.friend_code_how), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            // Time-bound games: the code and the hunt end after the friend-hunt time.
                            Text(
                                stringResource(R.string.team_code_valid, com.gullyhunt.app.ui.components.durationText(com.gullyhunt.app.core.HuntTtl.MAX_HOURS_FRIEND * 60)),
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                            )
                        }
                    }
                    val shareText = stringResource(R.string.friend_share_text, draft.title, draft.code)
                    Button(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareText) }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D)),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.friend_send), style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}

@Composable
private fun SafeNote() {
    Surface(shape = MaterialTheme.shapes.medium, color = Color(0xFFECFDF5)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = NeemEmerald)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.friend_safe_note), style = MaterialTheme.typography.bodySmall, color = Color(0xFF065F46))
        }
    }
}

@Composable
private fun ChoiceCard(title: Int, body: Int, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = IndigoSecondary)
            Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

/** "हिंदी|English" options show the app language; the creator's own words show as typed. */
private fun pickLang(o: String, en: Boolean): String = o.split('|').let { if (it.size == 2) (if (en) it[1] else it[0]) else o }

@Composable
private fun QuizEditor(
    q: FriendDraft.Quiz,
    onAddPaheli: (com.gullyhunt.play.PaheliPack?) -> Unit,
    onAddAboutMe: (Int, List<String>, Int) -> Boolean,
    onRemove: (Int) -> Unit,
    onTitle: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val en = com.gullyhunt.app.ui.components.isEnglishUi()
    var aboutOpen by remember { mutableStateOf(false) }
    if (q.area.isNotBlank()) Text(stringResource(R.string.fq_quiz_for_area, q.area), style = MaterialTheme.typography.titleMedium)
    q.note?.let {
        Surface(shape = MaterialTheme.shapes.medium, color = Color(0xFFFEF3C7), modifier = Modifier.fillMaxWidth()) {
            Text(it.asString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
        }
    }
    OutlinedTextField(value = q.title, onValueChange = onTitle, label = { Text(stringResource(R.string.friend_for_whom)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.fq_count, q.items.size, FriendQuizRules.minQuestions, FriendQuizRules.maxQuestions), style = MaterialTheme.typography.labelLarge, color = FriendBlue)
    q.items.forEachIndexed { i, item ->
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${i + 1}. " + stringResource(when (item.source) { QuizSource.FAMOUS -> R.string.fq_src_famous; QuizSource.PAHELI -> R.string.fq_src_paheli; QuizSource.ABOUT_ME -> R.string.fq_src_about }),
                        style = MaterialTheme.typography.labelMedium, color = FriendBlue, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onRemove(i) }) { Text(stringResource(R.string.fq_remove)) }
                }
                Text(if (en) item.stage.riddleEn else item.stage.riddleHi, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.fq_answer, pickLang(item.stage.answer, en)), style = MaterialTheme.typography.bodySmall, color = NeemEmerald)
            }
        }
    }
    val full = q.items.size >= FriendQuizRules.maxQuestions
    // Theme for "+ Paheli": desi, student, office, gaming, masti (fun about yourself).
    var pack by remember { mutableStateOf<com.gullyhunt.play.PaheliPack?>(null) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf<com.gullyhunt.play.PaheliPack?>(null) + com.gullyhunt.play.PaheliPack.entries).forEach { pk ->
            FilterChip(
                selected = pack == pk,
                onClick = { pack = pk },
                label = {
                    Text(stringResource(when (pk) {
                        null -> R.string.pack_any; com.gullyhunt.play.PaheliPack.DESI -> R.string.pack_desi
                        com.gullyhunt.play.PaheliPack.STUDENT -> R.string.pack_student; com.gullyhunt.play.PaheliPack.OFFICE -> R.string.pack_office
                        com.gullyhunt.play.PaheliPack.GAMING -> R.string.pack_gaming; com.gullyhunt.play.PaheliPack.MASTI -> R.string.pack_masti
                    }), maxLines = 1)
                },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { onAddPaheli(pack) }, enabled = !full, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.fq_add_paheli)) }
        OutlinedButton(onClick = { aboutOpen = true }, enabled = !full, modifier = Modifier.weight(1f).testTag("fq_add_about")) { Text(stringResource(R.string.fq_add_about)) }
    }
    Text(stringResource(R.string.fq_about_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    q.problem?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
    Button(
        onClick = onCreate,
        enabled = q.items.size >= FriendQuizRules.minQuestions,
        colors = ButtonDefaults.buttonColors(containerColor = NeemEmerald),
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) { Text(stringResource(R.string.friend_create), style = MaterialTheme.typography.titleMedium) }
    if (aboutOpen) AboutMeDialog(en, onDismiss = { aboutOpen = false }, onAdd = { t, o, a -> if (onAddAboutMe(t, o, a)) aboutOpen = false })
}

/** Pick a question about yourself, edit the 4 answers if you like, mark the true one. */
@Composable
private fun AboutMeDialog(en: Boolean, onDismiss: () -> Unit, onAdd: (Int, List<String>, Int) -> Unit) {
    var template by remember { mutableStateOf(-1) }
    var options by remember { mutableStateOf(listOf<String>()) }
    var answer by remember { mutableStateOf(-1) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fq_add_about)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (template < 0) {
                    com.gullyhunt.play.ABOUT_ME.forEachIndexed { i, t ->
                        OutlinedButton(onClick = { template = i; options = t.options.map { pickLang(it, en) }; answer = -1 }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (en) t.en else t.hi)
                        }
                    }
                } else {
                    val t = com.gullyhunt.play.ABOUT_ME[template]
                    Text(if (en) t.en else t.hi, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.fq_mark_true), style = MaterialTheme.typography.bodySmall)
                    options.forEachIndexed { j, o ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = answer == j, onClick = { answer = j })
                            OutlinedTextField(value = o, onValueChange = { v -> options = options.toMutableList().also { it[j] = v.take(40) } }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (template >= 0) Button(onClick = { onAdd(template, options, answer) }, enabled = answer >= 0 && options.getOrNull(answer)?.isNotBlank() == true) {
                Text(stringResource(R.string.fq_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
