package com.gullyhunt.app.core

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The app's own language (Hindi or English), chosen once after sign-in and changeable in
 * Profile. Applied to the activity's resources, so every screen, dialog and snackbar follows
 * it regardless of the phone's system language.
 */
object AppLanguage {
    const val HI = "hi"
    const val EN = "en"
    private const val PREFS = "gullyhunt_lang"
    private const val KEY = "app_lang"

    fun saved(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { it == HI || it == EN }

    /** Saves the choice and rebuilds the screen in that language. */
    fun choose(activity: Activity, tag: String) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).commit()
        activity.recreate()
    }

    /** For Activity.attachBaseContext: the base context with the saved language applied. */
    fun wrap(base: Context): Context {
        val tag = saved(base) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
