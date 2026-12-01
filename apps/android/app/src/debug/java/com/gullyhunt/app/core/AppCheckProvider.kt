package com.gullyhunt.app.core

import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/** Debug builds: per-phone debug secret (Profile > Tester ID), allowed by the owner in Firebase. */
internal fun installAppCheckProvider() {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    Log.d("AppCheckInit", "DebugAppCheckProviderFactory installed.")
}
