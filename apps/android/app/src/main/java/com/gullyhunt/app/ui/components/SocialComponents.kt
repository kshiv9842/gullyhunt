@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gullyhunt.app.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.gullyhunt.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.data.model.AppEvent
import com.gullyhunt.app.data.model.Crew
import com.gullyhunt.app.data.model.LedgerEntry
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.IndigoContainer
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ChevronRight
import com.gullyhunt.app.ui.theme.MarigoldTertiary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.viewmodel.CheckinMoment
import com.gullyhunt.app.ui.viewmodel.PostDraftState
import com.gullyhunt.play.CivicCheck
import com.gullyhunt.play.LedgerKind
import com.gullyhunt.play.PlayRules
import com.gullyhunt.play.Rewards

/** True when the UI language is English (else Hindi, the default). */
@Composable
fun isEnglishUi(): Boolean {
    LocalConfiguration.current // recompose on configuration changes
    return ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalContext.current.resources.configuration)[0]?.language == "en"
}

/** Profile: switch the whole app between Hindi and English. */
@Composable
fun AppLanguageCard(current: String, onPick: (String) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_language), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(com.gullyhunt.app.core.AppLanguage.HI to stringResource(R.string.lang_hindi), com.gullyhunt.app.core.AppLanguage.EN to stringResource(R.string.lang_english)).forEach { (tag, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = current == tag,
                        onClick = { if (current != tag) onPick(tag) },
                        label = { Text(label) },
                    )
                }
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            var soundOn by remember { mutableStateOf(com.gullyhunt.app.core.FanfarePlayer.enabled(ctx)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sound_label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = soundOn, onCheckedChange = {
                    soundOn = it
                    com.gullyhunt.app.core.FanfarePlayer.setEnabled(ctx, it)
                })
            }
        }
    }
}

@Composable
fun EventBanners(events: List<AppEvent>) {
    val en = isEnglishUi()
    events.forEach { e ->
        Surface(shape = MaterialTheme.shapes.medium, color = MarigoldTertiary.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Campaign, contentDescription = null, tint = MarigoldTertiary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(if (en) e.titleEn.ifBlank { e.titleHi } else e.titleHi.ifBlank { e.titleEn }, style = MaterialTheme.typography.titleMedium)
                    val body = if (en) e.bodyEn.ifBlank { e.bodyHi } else e.bodyHi.ifBlank { e.bodyEn }
                    if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun QuizCard(onOpen: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = NeemEmerald.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = NeemEmerald)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.quiz_card_title, Rewards.safetyQuizPoints), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.quiz_card_detail), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onOpen) { Text(stringResource(R.string.quiz_start)) }
        }
    }
}

@Composable
fun OfflineCard(online: Boolean, pendingCount: Int) {
    if (online && pendingCount == 0) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CloudOff, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    !online && pendingCount > 0 -> stringResource(R.string.offline_with_pending, pendingCount)
                    !online -> stringResource(R.string.offline_note)
                    else -> stringResource(R.string.syncing_pending, pendingCount)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Every way to earn points, read from the rule objects (so it can't drift from the code). */
@Composable
fun HowToEarnDialog(onDismiss: () -> Unit) {
    val rows = listOf(
        stringResource(R.string.earn_spot) to "+${com.gullyhunt.play.spotPointsFor(com.gullyhunt.engine.Difficulty.EASY)}–${com.gullyhunt.play.spotPointsFor(com.gullyhunt.engine.Difficulty.EXPAND)}",
        stringResource(R.string.earn_challenge) to "+${PlayRules.challengePoints}",
        stringResource(R.string.earn_daily) to "+${PlayRules.dailyBonus}",
        stringResource(R.string.earn_done) to "+${PlayRules.completionBonus}",
        stringResource(R.string.earn_team) to stringResource(R.string.earn_team_value),
        stringResource(R.string.earn_welcome) to "+${Rewards.welcomeBonus}",
        stringResource(R.string.earn_quiz) to "+${Rewards.safetyQuizPoints}",
        stringResource(R.string.earn_post, Rewards.maxScoredPostsPerDay) to "+${Rewards.postPoints}",
        stringResource(R.string.earn_civic) to "+${Rewards.civicCheckPoints}",
        stringResource(R.string.earn_hints, PlayRules.minStopPoints) to PlayRules.hintCosts.joinToString("/") { "−$it" },
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.how_to_earn)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { (label, pts) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(pts, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                HorizontalDivider()
                Text(stringResource(R.string.earn_never_money), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

private data class QuizQ(val q: Int, val options: List<Int>, val correct: Int, val why: Int)

private val SAFETY_QUIZ = listOf(
    QuizQ(R.string.quiz_q1, listOf(R.string.quiz_q1_a, R.string.quiz_q1_b, R.string.quiz_q1_c), 1, R.string.quiz_q1_why),
    QuizQ(R.string.quiz_q2, listOf(R.string.quiz_q2_a, R.string.quiz_q2_b, R.string.quiz_q2_c), 0, R.string.quiz_q2_why),
    QuizQ(R.string.quiz_q3, listOf(R.string.quiz_q3_a, R.string.quiz_q3_b, R.string.quiz_q3_c), 2, R.string.quiz_q3_why),
    QuizQ(R.string.quiz_q4, listOf(R.string.quiz_q4_a, R.string.quiz_q4_b, R.string.quiz_q4_c), 1, R.string.quiz_q4_why),
)

/**
 * Safety quiz: one question at a time, three options, the right answer explained after each.
 * Points are the same whatever the score: the point is that players read the rules.
 */
@Composable
fun SafetyQuizDialog(onFinished: () -> Unit, onDismiss: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val q = SAFETY_QUIZ[index]
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quiz_title_n, index + 1, SAFETY_QUIZ.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(q.q), style = MaterialTheme.typography.titleMedium)
                q.options.forEachIndexed { i, opt ->
                    val chosen = picked == i
                    val color = when {
                        picked == null -> MaterialTheme.colorScheme.surfaceVariant
                        i == q.correct -> NeemEmerald.copy(alpha = 0.25f)
                        chosen -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = color,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = picked == null) { picked = i },
                    ) { Text(stringResource(opt), modifier = Modifier.padding(12.dp)) }
                }
                if (picked != null) {
                    Text(
                        (if (picked == q.correct) stringResource(R.string.quiz_right) else stringResource(R.string.quiz_wrong)) + " " + stringResource(q.why),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked != null, onClick = {
                if (index == SAFETY_QUIZ.lastIndex) onFinished() else { index++; picked = null }
            }) { Text(stringResource(if (index == SAFETY_QUIZ.lastIndex) R.string.quiz_finish else R.string.quiz_next)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * After a successful check-in, full screen: the celebration (new stamp, points), then the
 * optional civic question, then optional "share to feed". Closing it drops the photo.
 */
@Composable
fun CheckinMomentDialog(
    moment: CheckinMoment,
    draft: PostDraftState,
    onCivic: (CivicCheck, Boolean, Boolean?) -> Unit,
    onPrepare: () -> Unit,
    onPublish: (String) -> Unit,
    onClose: () -> Unit,
    onOpenStampBook: () -> Unit = {},
) {
    var homeConsent by remember(moment) { mutableStateOf(false) }
    var civicDone by remember(moment) { mutableStateOf(moment.civic == null) }
    var civicOk by remember(moment) { mutableStateOf<Boolean?>(null) }
    var caption by remember(moment) { mutableStateOf("") }
    val celebrationBg = RoyalMaroon
    val impact = com.gullyhunt.play.Fanfare.BIG.impactMs
    // Each win: a different tune with its own animation (unheard ones first).
    val pick = rememberAwardPick(moment)
    val ms by rememberAwardClock(moment, com.gullyhunt.play.Fanfare.BIG, pick.tune)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        // Edge to edge: otherwise the window starts below the status bar but keeps the full
        // screen height, and its bottom (the Continue / My Village buttons) is cut off.
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FullScreenDialogWindow()
        Surface(color = celebrationBg, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                RoyalRays(Modifier.fillMaxSize(), centerY = 0.22f)
                AwardParticles(pick.tune, ms, impact, Modifier.fillMaxSize())
                Column(
                    Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing).impactShake(ms, impact).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val stamp = moment.newStamp
                    Text(
                        stringResource(if (stamp != null) R.string.moment_new_stamp else R.string.moment_well_done),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = RoyalGold,
                    )
                    // The kavach (or the new stamp) falls from the sky and lands on the drum hit.
                    Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
                        ImpactBurst(ms, impact, Modifier.fillMaxSize())
                        if (stamp != null) {
                            Surface(
                                shape = androidx.compose.foundation.shape.CircleShape,
                                color = androidx.compose.ui.graphics.Color(0xFFFFF7ED),
                                border = androidx.compose.foundation.BorderStroke(6.dp, RoyalGold),
                                shadowElevation = 12.dp,
                                modifier = Modifier.size(190.dp).awardEntrance(pick.tune, ms, impact, fall = 520.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Icon(stampIcon(stamp), contentDescription = null, tint = stampColor(stamp), modifier = Modifier.size(72.dp))
                                    Text(stringResource(stampLabel(stamp)), style = MaterialTheme.typography.titleLarge, color = celebrationBg)
                                }
                            }
                        } else {
                            KavachShield(Modifier.size(170.dp, 187.dp).awardEntrance(pick.tune, ms, impact, fall = 520.dp))
                        }
                    }
                    if (moment.points > 0) {
                        Text(
                            "+${moment.points}",
                            style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.ExtraBold, color = RoyalGold,
                            modifier = Modifier.popInAfter(ms, impact + 150f),
                        )
                    }
                    // The tune collection: "New tune: Shehnai (3/6). Which one next?"
                    TuneDiscoveryLine(pick, color = RoyalGoldLight, modifier = Modifier.fillMaxWidth().popInAfter(ms, impact + 400f))

                    val civic = moment.civic
                    if (!civicDone && civic != null) {
                        WhiteCard {
                            Text(stringResource(R.string.civic_intro, Rewards.civicCheckPoints), style = MaterialTheme.typography.bodySmall)
                            if (civicOk == null) {
                                Text(stringResource(civicQuestion(civic)), style = MaterialTheme.typography.titleMedium)
                                // Wraps instead of pushing the last button off the card's edge.
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onCivic(civic, true, null); civicDone = true }) { Text(stringResource(R.string.yes)) }
                                    OutlinedButton(onClick = { civicOk = false }) { Text(stringResource(R.string.no)) }
                                    TextButton(onClick = { civicDone = true }) { Text(stringResource(R.string.skip)) }
                                }
                            } else {
                                Text(stringResource(R.string.civic_told_q), style = MaterialTheme.typography.titleMedium)
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onCivic(civic, false, true); civicDone = true }) { Text(stringResource(R.string.yes)) }
                                    OutlinedButton(onClick = { onCivic(civic, false, false); civicDone = true }) { Text(stringResource(R.string.no)) }
                                }
                                Text(stringResource(R.string.civic_safety), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else if (moment.photo != null) {
                        WhiteCard {
                            when (draft) {
                                PostDraftState.Idle -> {
                                    Text(stringResource(R.string.share_ask, Rewards.postPoints), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        stringResource(if (moment.home) R.string.share_privacy_home else R.string.share_privacy),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(onClick = onPrepare) {
                                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.share_to_feed))
                                    }
                                }
                                PostDraftState.Preparing, PostDraftState.Posting -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(stringResource(if (draft == PostDraftState.Posting) R.string.posting else R.string.blurring_faces))
                                }
                                is PostDraftState.Ready -> {
                                    Image(draft.preview, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp))
                                    Text(
                                        if (draft.facesBlurred > 0) stringResource(R.string.faces_blurred_n, draft.facesBlurred) else stringResource(R.string.faces_none),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    OutlinedTextField(
                                        value = caption,
                                        onValueChange = { caption = it.take(Rewards.captionMaxChars) },
                                        label = { Text(stringResource(R.string.caption_label)) },
                                        supportingText = { Text(stringResource(R.string.caption_rules)) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (moment.home) {
                                        // Explicit, per-photo consent for a photo from inside a home (never pre-ticked).
                                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.errorContainer) {
                                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(stringResource(R.string.home_consent_warning), style = MaterialTheme.typography.bodySmall)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    androidx.compose.material3.Checkbox(checked = homeConsent, onCheckedChange = { homeConsent = it })
                                                    Text(stringResource(R.string.home_consent_check), style = MaterialTheme.typography.bodyMedium)
                                                }
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = { onPublish(caption) },
                                        enabled = !moment.home || homeConsent,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text(stringResource(R.string.publish)) }
                                }
                                is PostDraftState.Posted -> Text(
                                    if (draft.points > 0) stringResource(R.string.posted_points, draft.points) else stringResource(R.string.posted_no_points, Rewards.maxScoredPostsPerDay),
                                    style = MaterialTheme.typography.bodyMedium, color = NeemEmerald,
                                )
                                is PostDraftState.Error -> Text(draft.message.asString(), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onClose,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = celebrationBg),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text(stringResource(R.string.moment_next_stop), style = MaterialTheme.typography.titleLarge) }
                    if (moment.newStamp != null) {
                        OutlinedButton(
                            onClick = { onClose(); onOpenStampBook() },
                            border = androidx.compose.foundation.BorderStroke(2.dp, RoyalGold.copy(alpha = 0.6f)),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text(stringResource(R.string.stamp_book_title)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WhiteCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}


private fun civicQuestion(c: CivicCheck): Int = when (c) {
    CivicCheck.HAND_PUMP_WORKS -> R.string.civic_hand_pump
    CivicCheck.BUS_SHELTER_OK -> R.string.civic_bus_stop
    CivicCheck.PLAYGROUND_SAFE -> R.string.civic_playground
}

@Composable
fun ProgressCard(profile: UserProfile, ledger: List<LedgerEntry>, postsCount: Int, quizDone: Boolean, rank: Long?, onHowToEarn: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.progress_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.progress_rank, rank?.toString() ?: "–", profile.totalPoints), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.progress_stops, profile.spotsVerified, profile.huntsCompleted), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.progress_posts, postsCount, ledger.count { it.kind == LedgerKind.CIVIC.name }), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(if (quizDone) R.string.progress_quiz_done else R.string.progress_quiz_todo), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onHowToEarn) { Text(stringResource(R.string.how_to_earn)) }
        }
    }
}

@Composable
fun PointsHistory(
    ledger: List<LedgerEntry>,
    loading: Boolean = false,
    end: Boolean = true,
    onLoadMore: () -> Unit = {},
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleMedium)
            if (ledger.isEmpty()) Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyMedium)
            var all by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            (if (all) ledger else ledger.take(com.gullyhunt.app.ui.screens.PREVIEW_COUNT)).forEach { e ->
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(ledgerLabel(e.kind)), style = MaterialTheme.typography.bodyMedium)
                        val pending = e.createdAt == null
                        Text(
                            if (pending) stringResource(R.string.history_pending) else java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(e.createdAt!!.toDate()),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        (if (e.points >= 0) "+" else "") + e.points,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (e.points >= 0) NeemEmerald else MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (ledger.size > com.gullyhunt.app.ui.screens.PREVIEW_COUNT) {
                com.gullyhunt.app.ui.screens.ShowAllButton(all, ledger.size) { all = !all }
            }
            // Older lines come from the server a page at a time (owner, 30 Nov 2026).
            if (all && !end) {
                OutlinedButton(onClick = onLoadMore, enabled = !loading, modifier = Modifier.fillMaxWidth().testTag("history_load_more")) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.load_more))
                }
            }
        }
    }
}

fun ledgerLabel(kind: String): Int = when (runCatching { LedgerKind.valueOf(kind) }.getOrNull()) {
    LedgerKind.WELCOME -> R.string.ledger_welcome
    LedgerKind.QUIZ -> R.string.ledger_quiz
    LedgerKind.STOP -> R.string.ledger_stop
    LedgerKind.HUNT_DONE -> R.string.ledger_done
    LedgerKind.POST -> R.string.ledger_post
    LedgerKind.POST_REVERSAL -> R.string.ledger_reversal
    LedgerKind.CIVIC -> R.string.ledger_civic
    null -> R.string.ledger_other
}

@Composable
fun CrewSection(
    myUid: String,
    crews: List<Crew>,
    context: Context,
    onCreate: (String) -> Unit,
    onJoin: (String) -> Unit,
    onLeave: (Crew) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf<Crew?>(null) }
    Surface(shape = MaterialTheme.shapes.large, color = IndigoSecondary.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Groups, contentDescription = null, tint = IndigoSecondary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.crew_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(R.string.crew_detail, Rewards.maxCrewSize), style = MaterialTheme.typography.bodySmall)
            crews.forEach { crew ->
                HorizontalDivider()
                Text(crew.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    crew.memberUids.joinToString(", ") { crew.memberNames[it] ?: "?" },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.crew_code, crew.joinCode), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    val shareText = stringResource(R.string.crew_share_text, crew.name, crew.joinCode)
                    TextButton(onClick = {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareText)
                        }, null))
                    }) { Text(stringResource(R.string.team_invite)) }
                    TextButton(onClick = { confirmLeave = crew }) {
                        Text(stringResource(if (crew.leaderUid == myUid) R.string.crew_end else R.string.crew_leave))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showCreate = true }) { Text(stringResource(R.string.crew_create)) }
                OutlinedButton(onClick = { showJoin = true }) { Text(stringResource(R.string.crew_join)) }
            }
        }
    }
    if (showCreate || showJoin) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false; showJoin = false },
            title = { Text(stringResource(if (showCreate) R.string.crew_create else R.string.crew_join)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = if (showCreate) it.take(30) else it.uppercase().take(6) },
                    label = { Text(stringResource(if (showCreate) R.string.crew_name else R.string.crew_code_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (showCreate) onCreate(text) else onJoin(text)
                    showCreate = false; showJoin = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false; showJoin = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmLeave?.let { crew ->
        AlertDialog(
            onDismissRequest = { confirmLeave = null },
            title = { Text(crew.name) },
            text = { Text(stringResource(if (crew.leaderUid == myUid) R.string.crew_end_confirm else R.string.crew_leave_confirm)) },
            confirmButton = { TextButton(onClick = { onLeave(crew); confirmLeave = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { confirmLeave = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}


@Composable
fun FriendHuntCard(onOpen: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = IndigoSecondary,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).testTag("friend_hunt_card"),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f), modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.material.icons.Icons.Filled.CardGiftcard, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stringResource(R.string.friend_card_title), style = MaterialTheme.typography.titleLarge, color = androidx.compose.ui.graphics.Color.White)
                Text(stringResource(R.string.friend_card_detail), style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color(0xFFC7D2FE))
            }
        }
    }
}

@Composable
fun FriendInviteBanner(fromName: String, onOpen: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = IndigoContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = androidx.compose.ui.graphics.Color(0xFF4338CA), modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(fromName.take(1).ifBlank { "?" }, color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.friend_invite_banner, fromName.ifBlank { stringResource(R.string.friend_someone) }),
                style = MaterialTheme.typography.bodyLarge, color = IndigoSecondary, modifier = Modifier.weight(1f),
            )
            Icon(androidx.compose.material.icons.Icons.Filled.ChevronRight, contentDescription = null, tint = IndigoSecondary)
        }
    }
}
