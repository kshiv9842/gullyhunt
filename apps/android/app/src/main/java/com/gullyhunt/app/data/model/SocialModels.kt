package com.gullyhunt.app.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/** One line of the points history (users/{uid}/ledger/{id}). The id makes each award unique. */
@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    /** com.gullyhunt.play.LedgerKind name. */
    val kind: String = "",
    val points: Long = 0L,
    /** Hunt id, post id or quiz id, depending on [kind]. */
    val ref: String = "",
    val stopIndex: Long = -1L,
    val dateKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/** A photo in the public feed (posts/{id}). The JPEG lives in posts/{id}/image/data. */
@Keep
@IgnoreExtraProperties
data class FeedPost(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val caption: String = "",
    /** SpotCategory name of the stop the photo came from. */
    val category: String = "",
    val district: String = "",
    val state: String = "",
    /** ACTIVE, HIDDEN (reported by several players) or REMOVED (by an admin). */
    val status: String = "ACTIVE",
    val likeCount: Long = 0L,
    val reportCount: Long = 0L,
    /** Ledger id that paid for this post, or "" when it earned nothing. */
    val scoredLedgerId: String = "",
    /** Posted by the GullyHunt team (admins): shown as "GullyHunt Team ✓" with an "Example" badge. */
    val official: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/** A persistent team (crews/{id}): stays until the leader ends it, used for Team hunts. */
@Keep
@IgnoreExtraProperties
data class Crew(
    @DocumentId val id: String = "",
    val name: String = "",
    val leaderUid: String = "",
    val memberUids: List<String> = emptyList(),
    /** uid → display name, so members can be listed without reading private profiles. */
    val memberNames: Map<String, String> = emptyMap(),
    val joinCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/** Announcement / seasonal event shown on Home (events/{id}); written by admins only. */
@Keep
@IgnoreExtraProperties
data class AppEvent(
    @DocumentId val id: String = "",
    val titleHi: String = "",
    val titleEn: String = "",
    val bodyHi: String = "",
    val bodyEn: String = "",
    val startAt: Timestamp? = null,
    val endAt: Timestamp? = null,
) {
    fun isActive(nowMillis: Long): Boolean {
        val s = startAt?.toDate()?.time ?: Long.MIN_VALUE
        val e = endAt?.toDate()?.time ?: Long.MAX_VALUE
        return nowMillis in s..e
    }
}

enum class LeaderboardScope { DISTRICT, STATE, INDIA }

enum class ReportReason { FACE_OR_PERSON, PRIVATE_PLACE, RUDE_OR_WRONG, SPAM }
