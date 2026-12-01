package com.gullyhunt.app.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.google.firebase.FirebaseApp

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val PER_PHONE_MARK = "gullyhunt.per_phone_secret"

private fun debugStore(context: Context) = context.getSharedPreferences(
    "$DEBUG_STORE_PREFIX${FirebaseApp.getInstance().persistenceKey}",
    Context.MODE_PRIVATE,
)

/** Debug builds: this phone's own App Check debug secret ("Tester ID"), once it exists. */
fun testerId(context: Context): String? =
    if (!BuildConfig.DEBUG) null
    else runCatching { debugStore(context).getString(DEBUG_SECRET_KEY, null) }.getOrNull()?.takeIf { it.isNotBlank() }

/**
 * App Check proves requests come from our real app. Release: Play Integrity (installs from
 * Google Play). Debug: a per-phone debug secret the owner adds in the Firebase console (Profile
 * shows it as "Tester ID"). Nothing secret is built into any APK. The provider itself is picked
 * per build type in src/debug and src/release ([installAppCheckProvider]).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        if (BuildConfig.DEBUG) {
            val prefs = debugStore(context)
            // One-time: forget the shared token older test builds had built in (it was revoked).
            if (!prefs.getBoolean(PER_PHONE_MARK, false)) {
                prefs.edit().remove(DEBUG_SECRET_KEY).putBoolean(PER_PHONE_MARK, true).commit()
            }
            // AI Studio may pass a token in the launch Intent; commit() so it's stored before
            // the debug provider reads it.
            intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotBlank() }?.let { token ->
                prefs.edit().putString(DEBUG_SECRET_KEY, token).commit()
                Log.d(TAG, "App Check debug secret taken from the launch Intent.")
            }
        }
        installAppCheckProvider()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
