@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gullyhunt.app.ui.screens

import androidx.compose.ui.res.stringResource
import com.gullyhunt.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import com.gullyhunt.app.core.ProfileInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.data.model.LeaderboardEntry
import com.gullyhunt.app.data.model.LeaderboardScope
import com.gullyhunt.app.data.model.PreferredLanguage
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.app.ui.auth.signOutUser
import com.gullyhunt.app.ui.theme.IndigoSecondary
import com.gullyhunt.app.ui.theme.MarigoldTertiary
import com.gullyhunt.app.ui.theme.NeemEmerald
import com.gullyhunt.app.ui.theme.TerracottaPrimary

@Composable
fun LeaderboardScreen(
    currentUserId: String,
    leaderboardState: UiState<List<LeaderboardEntry>>,
    scope: LeaderboardScope = LeaderboardScope.INDIA,
    district: String = "",
    state: String = "",
    myRank: Long? = null,
    onScope: (LeaderboardScope) -> Unit = {},
    onHowToEarn: () -> Unit = {},
    /** My own row, shown under the top 10 when I'm not in it, with my rank in this scope. */
    me: LeaderboardEntry? = null,
    myScopeRank: Long? = null,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = MarigoldTertiary,
                        modifier = Modifier.size(30.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.ranks_title),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = stringResource(R.string.ranks_detail),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = scope == LeaderboardScope.DISTRICT,
                            enabled = district.isNotBlank(),
                            onClick = { onScope(LeaderboardScope.DISTRICT) },
                            label = { Text(district.ifBlank { stringResource(R.string.scope_district) }, maxLines = 1) }
                        )
                        FilterChip(
                            selected = scope == LeaderboardScope.STATE,
                            enabled = state.isNotBlank(),
                            onClick = { onScope(LeaderboardScope.STATE) },
                            label = { Text(state.ifBlank { stringResource(R.string.scope_state) }, maxLines = 1) }
                        )
                        FilterChip(
                            selected = scope == LeaderboardScope.INDIA,
                            onClick = { onScope(LeaderboardScope.INDIA) },
                            label = { Text(stringResource(R.string.scope_india)) }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.ranks_my_rank, myRank?.toString() ?: "–"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onHowToEarn) { Text(stringResource(R.string.how_to_earn)) }
                    }
                }
            }

            when (leaderboardState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = leaderboardState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    val entries = leaderboardState.data
                    if (entries.isEmpty()) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.ranks_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(entries, key = { _, item -> item.uid }) { index, entry ->
                            RankRow(rank = (index + 1).toLong(), entry = entry, isMe = entry.uid == currentUserId)
                        }
                        // Not in the top 10: a gap, then my own row with my real rank here.
                        if (me != null && entries.none { it.uid == currentUserId }) {
                            item(key = "gap") {
                                Text(
                                    "• • •",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                            item(key = "me") { RankRow(rank = myScopeRank, entry = me, isMe = true) }
                        }
                        }
                    }
                }
            }
        }
    }

@Composable
fun ProfileScreen(
    userProfile: UserProfile?,
    isSaving: Boolean,
    /** Days in a row with points, any mode (from the ledger). */
    playStreak: Int = 0,
    onSaveProfile: (
        displayName: String,
        phoneNumber: String,
        preferredLanguage: String,
        ageVerified: Boolean,
        role: String
    ) -> Unit,
    /** Progress, points history, crews: shown under the stats. */
    extras: @Composable () -> Unit = {},
    /** Under "Sign out": privacy policy and "delete account". */
    bottom: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profile = userProfile ?: return
    val levelInfo = CurfewManager.calculateLevelProgress(profile.totalPoints)

    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var phoneNumber by remember(profile.phoneNumber) { mutableStateOf(profile.phoneNumber) }
    var preferredLanguage by remember(profile.preferredLanguage) {
        mutableStateOf(PreferredLanguage.safeFrom(profile.preferredLanguage))
    }
    var role by remember(profile.role) { mutableStateOf(profile.role) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Level & Progress Hero Card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = IndigoSecondary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MilitaryTech,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.level_n, levelInfo.level),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFDE68A)
                            )
                            Text(
                                text = stringResource(com.gullyhunt.app.core.badgeRes(levelInfo.level)),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            // Age is the player's own 18+ confirmation, not a checked ID: the badge
                            // says "18+ player", never "verified", on its own line under the title
                            // so it never squeezes it (tester report, 30 Nov 2026).
                            if (profile.ageVerified) Surface(
                                shape = RoundedCornerShape(50),
                                color = NeemEmerald,
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.badge_18_verified),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    LinearProgressIndicator(
                        progress = { levelInfo.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50)),
                        color = Color(0xFFFBBF24),
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (levelInfo.isMax) stringResource(R.string.max_level_progress, profile.totalPoints)
                        else stringResource(R.string.next_level_progress, profile.totalPoints, levelInfo.nextLevelPoints),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            // Stats Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProfileStatBox(
                    label = stringResource(R.string.stat_points),
                    value = "${profile.totalPoints}",
                    modifier = Modifier.weight(1f)
                )
                ProfileStatBox(
                    label = stringResource(R.string.stat_spots),
                    value = "${profile.spotsVerified}",
                    modifier = Modifier.weight(1f)
                )
                ProfileStatBox(
                    label = stringResource(R.string.stat_hunts),
                    value = "${profile.huntsCompleted}",
                    modifier = Modifier.weight(1f)
                )
                ProfileStatBox(
                    label = stringResource(R.string.stat_streak),
                    value = "${playStreak}d",
                    icon = Icons.Filled.LocalFireDepartment,
                    modifier = Modifier.weight(1f)
                )
            }

            extras()

            // Editable Settings
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )

                    val nameError = ProfileInput.nameError(displayName)
                    val phoneError = ProfileInput.phoneError(phoneNumber)
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { if (it.length <= ProfileInput.NAME_MAX + 5) displayName = it },
                        label = { Text(stringResource(R.string.field_name)) },
                        singleLine = true,
                        isError = nameError != null,
                        supportingText = nameError?.let { { Text(stringResource(it.res, ProfileInput.NAME_MIN, ProfileInput.NAME_MAX)) } },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("profile_name")
                    )

                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = ProfileInput.filterPhoneTyping(it) },
                        label = { Text(stringResource(R.string.field_mobile)) },
                        singleLine = true,
                        isError = phoneError != null,
                        supportingText = phoneError?.let { { Text(stringResource(it.res)) } },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("profile_phone")
                    )

                    Text(
                        text = stringResource(R.string.field_language),
                        style = MaterialTheme.typography.titleMedium
                    )
                    // Chips size to their own text and wrap to a new line when the screen is
                    // narrow (or the font is large), instead of equal fixed widths that clip.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PreferredLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = preferredLanguage == lang,
                                onClick = { preferredLanguage = lang },
                                label = { Text(lang.displayLabel, maxLines = 1, softWrap = false) },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.field_role),
                        style = MaterialTheme.typography.titleMedium
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = role == "EXPLORER",
                            onClick = { role = "EXPLORER" },
                            label = { Text(stringResource(R.string.role_explorer)) },
                        )
                        FilterChip(
                            selected = role == "TEACHER",
                            onClick = { role = "TEACHER" },
                            label = { Text(stringResource(R.string.role_teacher_detail)) },
                        )
                    }

                    Button(
                        onClick = {
                            onSaveProfile(
                                ProfileInput.cleanName(displayName),
                                ProfileInput.phoneToSave(phoneNumber),
                                preferredLanguage.code,
                                true,
                                role
                            )
                        },
                        enabled = ProfileInput.nameError(displayName) == null &&
                            ProfileInput.phoneError(phoneNumber) == null && !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_profile_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.save))
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    signOutUser(credentialManager = credentialManager, scope = scope)
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.sign_out))
            }

            bottom()
        }
    }
}

@Composable
private fun ProfileStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = TerracottaPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** One row of the Ranks list: rank badge, name (and "you"), level, points. */
@Composable
private fun RankRow(rank: Long?, entry: LeaderboardEntry, isMe: Boolean) {
    val rankColor = when (rank?.toInt()) {
        1 -> MarigoldTertiary
        2 -> IndigoSecondary
        3 -> TerracottaPrimary
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isMe) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isMe) 3.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isMe) Modifier.border(
                    1.5.dp,
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.shapes.medium
                ) else Modifier
            )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(rankColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = rank?.let { "#$it" } ?: "–",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (rank != null && rank <= 3) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isMe) stringResource(R.string.ranks_you, entry.displayName) else entry.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    // Level from points, not the stored row: old rows still say the old level.
                    text = CurfewManager.calculateLevelProgress(entry.totalPoints).level.let { lvl ->
                        stringResource(R.string.ranks_row, lvl, stringResource(com.gullyhunt.app.core.badgeRes(lvl)), entry.huntsCompleted)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${entry.totalPoints}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.pts),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
}
}
