package com.gullyhunt.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gullyhunt.app.core.LocationHelper
import com.gullyhunt.app.core.ExplorerLocation
import kotlinx.coroutines.launch

/**
 * Signed-in app: asks for location right after install (first open), and every time the app
 * comes to the front reads a fresh GPS fix, so hunts are always built from where the player
 * is now (not from an old or missing place). Asked at most once per app session, so a player
 * who said no isn't asked again on every resume (Android also stops asking after two "no"s).
 */
@Composable
fun LocationOnLaunch(onLocation: (ExplorerLocation) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var askedThisSession by rememberSaveable { mutableStateOf(false) }

    fun granted() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    fun refresh() {
        scope.launch { LocationHelper.fetchCurrentLocation(context)?.let(onLocation) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) refresh()
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_START) return@LifecycleEventObserver
            when {
                granted() -> refresh()
                !askedThisSession -> {
                    askedThisSession = true
                    launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}
