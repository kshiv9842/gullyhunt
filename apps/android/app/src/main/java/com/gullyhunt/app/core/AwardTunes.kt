package com.gullyhunt.app.core

import android.content.Context
import com.gullyhunt.play.FanfareTune
import com.gullyhunt.play.nextTune
import kotlin.random.Random

/** The tune (and matching animation) for one award, and whether the player just found it. */
data class AwardPick(val tune: FanfareTune, val isNew: Boolean, val heardCount: Int) {
    val total: Int get() = FanfareTune.entries.size
}

/**
 * Which award tunes this player has heard (on this phone), so each win sounds and looks
 * different and new ones come first: a little collection that makes the next round
 * interesting (owner, 1 Dec 2026). Only tune names are stored.
 */
object AwardTunes {
    private const val PREFS = "gullyhunt_ui"
    private const val KEY_HEARD = "tunes_heard"
    private const val KEY_RECENT = "tunes_recent"

    /**
     * The tune for an award about to show. Nothing is saved yet: an award that is replaced
     * before it really plays (e.g. a small card that a full check-in screen covers) must not use
     * up a tune. Call [played] once the award has reached its hit.
     */
    fun next(context: Context): AwardPick {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val heard = prefs.getStringSet(KEY_HEARD, emptySet()).orEmpty().mapNotNull(::tuneOf).toSet()
        val recent = prefs.getString(KEY_RECENT, "").orEmpty().split(',').mapNotNull(::tuneOf)
        val tune = nextTune(heard, recent, Random.Default)
        return AwardPick(tune, isNew = tune !in heard, heardCount = (heard + tune).size)
    }

    /** The award with [tune] really played: it counts as heard and as one of the recent ones. */
    fun played(context: Context, tune: FanfareTune) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val heard = prefs.getStringSet(KEY_HEARD, emptySet()).orEmpty()
        val recent = prefs.getString(KEY_RECENT, "").orEmpty().split(',').filter { it.isNotBlank() }
        prefs.edit()
            .putStringSet(KEY_HEARD, heard + tune.name)
            .putString(KEY_RECENT, (recent + tune.name).takeLast(4).joinToString(","))
            .apply()
    }

    private fun tuneOf(name: String): FanfareTune? = FanfareTune.entries.firstOrNull { it.name == name }
}
