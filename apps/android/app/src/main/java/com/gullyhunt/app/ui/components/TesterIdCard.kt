package com.gullyhunt.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.app.core.testerId

/**
 * Test builds only: this phone's own App Check debug secret. The tester sends it to the owner,
 * who adds it in the Firebase console (App Check > Manage debug tokens). Nothing is built in.
 */
@Composable
fun TesterIdCard() {
    if (!BuildConfig.DEBUG) return
    val context = LocalContext.current
    val id = remember { testerId(context) }
    val clipboard = LocalClipboardManager.current
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.tester_id_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.tester_id_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (id == null) {
                Text(stringResource(R.string.tester_id_none), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(id, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString(id)) },
                    modifier = Modifier.fillMaxWidth().testTag("tester_id_copy"),
                ) { Text(stringResource(R.string.tester_id_copy)) }
            }
        }
    }
}
