package com.gullyhunt.app.ui.components

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.app.data.repository.AccountDeletion
import kotlinx.coroutines.launch

/** Opens a public page (privacy policy, account deletion) in the browser. */
fun openWebPage(context: android.content.Context, url: String) {
    if (url.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** "Privacy policy" link (Play rule: reachable inside the app). Hidden until the URL is set. */
@Composable
fun PrivacyPolicyLink(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (BuildConfig.PRIVACY_POLICY_URL.isBlank()) return
    TextButton(onClick = { openWebPage(context, BuildConfig.PRIVACY_POLICY_URL) }, modifier = modifier.testTag("privacy_policy")) {
        Text(stringResource(R.string.privacy_policy))
    }
}

/**
 * Bottom of Profile: delete the account (owner, 2 Dec 2026; a Google Play rule). Says plainly
 * what goes, asks for a tick, signs in with Google again, then deletes everything.
 * `onMessage(textRes, success)` shows the result.
 */
@Composable
fun AccountDeleteCard(onMessage: (Int, Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        PrivacyPolicyLink()
        TextButton(onClick = { sure = false; open = true }, modifier = Modifier.testTag("delete_account")) {
            Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error)
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { if (!busy) open = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.delete_what))
                    Text(stringResource(R.string.delete_keep), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sure, onCheckedChange = { sure = it }, enabled = !busy, modifier = Modifier.testTag("delete_sure"))
                        Text(stringResource(R.string.delete_sure))
                    }
                    if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete_working))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val activity = context as? Activity ?: return@Button
                        busy = true
                        scope.launch {
                            val out = AccountDeletion().run(activity)
                            busy = false
                            when (out) {
                                AccountDeletion.Outcome.Deleted -> { open = false; onMessage(R.string.delete_done, true); activity.recreate() }
                                AccountDeletion.Outcome.Cancelled -> Unit
                                is AccountDeletion.Outcome.Failed -> onMessage(out.reason, false)
                            }
                        }
                    },
                    enabled = sure && !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.padding(start = 4.dp).testTag("delete_confirm"),
                ) { Text(stringResource(R.string.delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { open = false }, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
