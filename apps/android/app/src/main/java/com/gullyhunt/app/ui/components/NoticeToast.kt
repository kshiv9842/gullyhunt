package com.gullyhunt.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.core.NoticeKind
import com.gullyhunt.app.ui.theme.NeemEmerald

/** A toast message with its kind (success ✓ green, failure red, info dark). */
class NoticeVisuals(
    override val message: String,
    val kind: NoticeKind,
    /** A button on the toast (e.g. "Restart" for a downloaded update); it then stays up. */
    override val actionLabel: String? = null,
) : SnackbarVisuals {
    override val withDismissAction: Boolean = false
    override val duration: SnackbarDuration = if (actionLabel != null) SnackbarDuration.Indefinite else SnackbarDuration.Short
}

/** Shows a [NoticeVisuals] (owner, 30 Nov 2026: a clear success toast after every action). */
suspend fun SnackbarHostState.showNotice(message: String, kind: NoticeKind, actionLabel: String? = null): androidx.compose.material3.SnackbarResult =
    showSnackbar(NoticeVisuals(message, kind, actionLabel))

@Composable
fun NoticeSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = state, modifier = modifier) { data ->
        val kind = (data.visuals as? NoticeVisuals)?.kind ?: NoticeKind.INFO
        val (bg, icon) = when (kind) {
            NoticeKind.SUCCESS -> NeemEmerald to Icons.Filled.CheckCircle
            NoticeKind.FAILURE -> MaterialTheme.colorScheme.error to Icons.Filled.ErrorOutline
            NoticeKind.INFO -> Color(0xFF2B2420) to Icons.Filled.Info
        }
        Snackbar(
            containerColor = bg,
            contentColor = Color.White,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.padding(12.dp).testTag("notice_${kind.name.lowercase()}"),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                data.visuals.actionLabel?.let { label ->
                    androidx.compose.material3.TextButton(onClick = { data.performAction() }, modifier = Modifier.testTag("notice_action")) {
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
