package com.gullyhunt.app.core

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/** What the update check has found. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object UpToDate : UpdateState
    /** A flexible update is downloading (0–100). */
    data class Downloading(val percent: Int) : UpdateState
    /** Downloaded: tap "Restart" to install. */
    data object Ready : UpdateState
    /** Couldn't check (not installed from Play, offline…). */
    data object Unavailable : UpdateState
}

/**
 * Play Store update check (owner, 1 Dec 2026) with Google Play's In-App Updates: on app start /
 * resume, and from Profile. Mode from [AppUpdatePolicy]. Works only for installs from Google
 * Play (test APKs report [UpdateState.Unavailable]); nothing is sent anywhere by us.
 */
class AppUpdates(context: Context) {
    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(context.applicationContext)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val listener = InstallStateUpdatedListener { s ->
        when (s.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                val total = s.totalBytesToDownload()
                _state.value = UpdateState.Downloading(if (total > 0) (s.bytesDownloaded() * 100 / total).toInt() else 0)
            }
            InstallStatus.DOWNLOADED -> _state.value = UpdateState.Ready
            InstallStatus.FAILED, InstallStatus.CANCELED -> _state.value = UpdateState.Idle
            else -> Unit
        }
    }

    init { manager.registerListener(listener) }

    fun release() = manager.unregisterListener(listener)

    /**
     * Checks Play for an update and starts the right flow. `manual` = the player tapped "Check
     * for updates" (then "up to date" is reported too).
     */
    suspend fun check(launcher: ActivityResultLauncher<IntentSenderRequest>, manual: Boolean = false) {
        val info: AppUpdateInfo = try {
            manager.appUpdateInfo.await()
        } catch (e: Exception) {
            Log.i(TAG, "update check unavailable: ${e.javaClass.simpleName}")
            if (manual) _state.value = UpdateState.Unavailable
            return
        }
        // A flexible update finished downloading while the app was away: offer the restart.
        if (info.installStatus() == InstallStatus.DOWNLOADED) { _state.value = UpdateState.Ready; return }
        // A full-screen update was interrupted: carry on with it.
        if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
            start(info, AppUpdateType.IMMEDIATE, launcher); return
        }
        val mode = AppUpdatePolicy.modeFor(
            available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE,
            priority = info.updatePriority(),
            staleDays = info.clientVersionStalenessDays(),
            immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
            flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
        )
        when (mode) {
            UpdateMode.NONE -> if (manual) _state.value = UpdateState.UpToDate
            UpdateMode.FLEXIBLE -> start(info, AppUpdateType.FLEXIBLE, launcher)
            UpdateMode.IMMEDIATE -> start(info, AppUpdateType.IMMEDIATE, launcher)
        }
    }

    private fun start(info: AppUpdateInfo, type: Int, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        runCatching { manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build()) }
            .onFailure { Log.w(TAG, "update flow failed: ${it.javaClass.simpleName}") }
    }

    /** Installs a downloaded flexible update (the app restarts). */
    fun completeUpdate() { manager.completeUpdate() }

    /** The player saw the "up to date / unavailable" message. */
    fun clearMessage() {
        if (_state.value == UpdateState.UpToDate || _state.value == UpdateState.Unavailable) _state.value = UpdateState.Idle
    }

    private companion object { const val TAG = "AppUpdates" }
}
