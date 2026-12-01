package com.gullyhunt.app.core

import android.content.Context

/**
 * Riddles this player has already seen (on this phone), oldest first, so every game picks
 * fresh ones (owner, 21 Nov 2026). Only riddle ids / texts are kept, nothing else.
 */
class PaheliMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("gullyhunt_paheli", Context.MODE_PRIVATE)

    fun seenIds(): List<String> = prefs.getString(KEY_IDS, "").orEmpty().split(',').filter { it.isNotBlank() }

    fun markSeen(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val list = (seenIds() - ids.toSet()) + ids
        prefs.edit().putString(KEY_IDS, list.takeLast(MAX).joinToString(",")).apply()
    }

    fun seenHome(): Set<String> = prefs.getStringSet(KEY_HOME, emptySet()).orEmpty()

    fun markHome(texts: Collection<String>) {
        if (texts.isEmpty()) return
        prefs.edit().putStringSet(KEY_HOME, (seenHome() + texts).toList().takeLast(MAX_HOME).toSet()).apply()
    }

    private companion object {
        const val KEY_IDS = "seen_ids"
        const val KEY_HOME = "seen_home"
        const val MAX = 300
        const val MAX_HOME = 60
    }
}
