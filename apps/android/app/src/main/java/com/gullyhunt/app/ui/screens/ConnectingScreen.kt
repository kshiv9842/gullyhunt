package com.gullyhunt.app.ui.screens

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.google.firebase.Firebase
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Shown while the profile loads after sign-in. If nothing arrives within [STUCK_AFTER_MS],
 * it checks App Check, sign-in and Firestore one by one and shows what failed, so a player
 * (or tester) is never left with an endless spinner.
 */
@Composable
fun ConnectingScreen(databaseId: String, onSignOut: () -> Unit) {
    val context = LocalContext.current
    var stuck by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(Unit) {
        delay(STUCK_AFTER_MS)
        stuck = true
        report = diagnose(databaseId)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.connecting), style = MaterialTheme.typography.titleMedium)
        if (stuck) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.connecting_slow), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            report.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { (context as? Activity)?.recreate() }) { Text(stringResource(R.string.retry)) }
            OutlinedButton(onClick = onSignOut) { Text(stringResource(R.string.sign_out)) }
        }
    }
}

private const val STUCK_AFTER_MS = 15_000L

/** One line per check. No personal data (no email, no uid). */
private suspend fun diagnose(databaseId: String): List<String> {
    val lines = ArrayList<String>()
    lines += "Sign-in: " + if (Firebase.auth.currentUser != null) "OK" else "NOT SIGNED IN"
    lines += "App Check: " + try {
        withTimeout(10_000) { FirebaseAppCheck.getInstance().getAppCheckToken(false).await() }
        "OK"
    } catch (e: Exception) {
        "FAIL ${e.javaClass.simpleName}: ${e.message?.take(160)}"
    }
    lines += "Firestore: " + try {
        val uid = Firebase.auth.currentUser?.uid ?: "none"
        withTimeout(10_000) {
            FirebaseFirestore.getInstance(databaseId).collection("users").document(uid).get(Source.SERVER).await()
        }
        "OK"
    } catch (e: Exception) {
        "FAIL ${e.javaClass.simpleName}: ${e.message?.take(160)}"
    }
    return lines
}
