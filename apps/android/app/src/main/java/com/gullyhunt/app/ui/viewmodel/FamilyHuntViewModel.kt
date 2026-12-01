package com.gullyhunt.app.ui.viewmodel

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gullyhunt.app.data.repository.AiHuntRepository
import com.gullyhunt.app.data.repository.FamilyHuntStore
import com.gullyhunt.play.HomeRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FamilyState {
    data object Loading : FamilyState
    /** The hider is adding hiding spots (photo + hint). */
    data class Setup(val title: String, val stops: List<Pair<ImageBitmap, String>>) : FamilyState
    /** Hunt saved: hand the phone to the seekers (hints are hidden until they tap). */
    data class HandOver(val title: String, val count: Int) : FamilyState
    data class Playing(
        val title: String,
        val index: Int,
        val count: Int,
        val hint: String,
        val checking: Boolean = false,
        val feedback: String? = null,
        val reveal: ImageBitmap? = null,
        /** True after a spot was just found, false after a miss, null otherwise. */
        val lastOk: Boolean? = null,
    ) : FamilyState
    data class Done(val title: String, val count: Int) : FamilyState
}

/** Family hunt on one phone. No points: it's for fun, and can't be farmed. */
class FamilyHuntViewModel(
    private val store: FamilyHuntStore,
    private val ai: AiHuntRepository,
    private val useEnglish: () -> Boolean,
    /** "Couldn't check right now" in the app language (resolved by the caller). */
    private val unavailableText: () -> String = { "" },
) : ViewModel() {
    private val _state = MutableStateFlow<FamilyState>(FamilyState.Loading)
    val state: StateFlow<FamilyState> = _state.asStateFlow()

    /** Full-size photos of the hiding spots while setting up (memory only until saved). */
    private val pending = mutableListOf<Pair<Bitmap, String>>()
    private var title = ""

    init {
        viewModelScope.launch {
            val hunt = store.load()
            _state.value = when {
                hunt == null -> FamilyState.Setup("", emptyList())
                hunt.found >= hunt.stops.size -> FamilyState.Done(hunt.title, hunt.stops.size)
                hunt.found == 0 -> FamilyState.HandOver(hunt.title, hunt.stops.size)
                else -> playing(hunt.title, hunt.found, hunt.stops.size, hunt.stops[hunt.found].hint)
            }
        }
    }

    private fun unavailable() = unavailableText()

    private fun playing(t: String, i: Int, n: Int, hint: String) = FamilyState.Playing(t, i, n, hint)

    private fun publishSetup() {
        _state.value = FamilyState.Setup(title, pending.map { it.first.asImageBitmap() to it.second })
    }

    fun setTitle(t: String) { title = t.take(40); publishSetup() }

    fun addStop(photo: Bitmap, hint: String) {
        if (pending.size >= HomeRules.familyMaxStops) return
        pending += photo to hint
        publishSetup()
    }

    fun removeStop(i: Int) {
        if (i in pending.indices) pending.removeAt(i)
        publishSetup()
    }

    fun saveAndHandOver() {
        if (pending.size < HomeRules.familyMinStops) return
        viewModelScope.launch {
            store.save(title, pending.toList())
            val n = pending.size
            pending.clear()
            _state.value = FamilyState.HandOver(title, n)
        }
    }

    fun startPlaying() {
        viewModelScope.launch {
            val hunt = store.load() ?: return@launch reset()
            _state.value = playing(hunt.title, hunt.found, hunt.stops.size, hunt.stops[hunt.found].hint)
        }
    }

    fun checkAttempt(photo: Bitmap) {
        val p = _state.value as? FamilyState.Playing ?: return
        _state.value = p.copy(checking = true, feedback = null)
        viewModelScope.launch {
            val hunt = store.load() ?: return@launch reset()
            val ref = store.decode(hunt.stops[p.index]) ?: return@launch reset()
            val result = ai.compareSpotPhotos(ref, photo).getOrNull()
            if (result == null) {
                // No AI answer: never a free pass. Ask to try again (or use "show the spot").
                _state.value = p.copy(checking = false, feedback = unavailable(), lastOk = false)
                return@launch
            }
            val ok = result.verified
            val feedback = result?.let { if (useEnglish()) it.feedbackEn else it.feedbackHi }
            if (ok) {
                val next = p.index + 1
                store.setFound(next)
                _state.value = if (next >= hunt.stops.size) FamilyState.Done(hunt.title, hunt.stops.size)
                else playing(hunt.title, next, hunt.stops.size, hunt.stops[next].hint).copy(feedback = feedback, lastOk = true)
            } else {
                _state.value = p.copy(checking = false, feedback = feedback ?: "", lastOk = false)
            }
        }
    }

    /** Stuck? Show the hider's photo of the spot. */
    fun reveal() {
        val p = _state.value as? FamilyState.Playing ?: return
        viewModelScope.launch {
            val hunt = store.load() ?: return@launch
            _state.value = p.copy(reveal = store.decode(hunt.stops[p.index])?.asImageBitmap())
        }
    }

    /** Ends the hunt and deletes every photo. */
    fun reset() {
        viewModelScope.launch {
            store.clear()
            pending.clear()
            title = ""
            _state.value = FamilyState.Setup("", emptyList())
        }
    }
}
