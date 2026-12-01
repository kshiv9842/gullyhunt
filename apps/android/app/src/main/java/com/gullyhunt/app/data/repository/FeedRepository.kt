package com.gullyhunt.app.data.repository

import android.util.Base64
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.OperationType
import com.gullyhunt.app.core.handleFirestoreError
import com.gullyhunt.app.data.model.FeedPost
import com.gullyhunt.app.data.model.ReportReason
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.play.LedgerIds
import com.gullyhunt.play.LedgerKind
import com.gullyhunt.play.Privacy
import com.gullyhunt.play.Rewards
import com.gullyhunt.play.nextPostSlot
import com.gullyhunt.play.reversalAmount
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.cancellation.CancellationException

/**
 * Public photo feed. Opt-in only: a player chooses to share a check-in photo, faces are
 * pixelated on the phone first, the caption is cleaned of contact details, and the post
 * carries district/state only (never coordinates or the spot's name).
 * Moderation: any player can report; [Rewards.hideAfterReports] reports hide a post until an
 * admin (admins/{uid}) restores or removes it. Removal takes back the post's points.
 */
class FeedRepository(private val db: FirebaseFirestore, private val points: PointsRepository) {

    private val posts = db.collection("posts")

    /**
     * Active posts, newest first; `district` blank = all India. If the composite index isn't
     * deployed yet, falls back to an unordered query sorted on the phone.
     */
    fun observeFeed(district: String): Flow<List<FeedPost>> {
        fun base(): Query = posts.whereEqualTo("status", "ACTIVE").let {
            if (district.isNotBlank()) it.whereEqualTo("district", district) else it
        }
        fun toPosts(q: Query) = q.snapshots().map { snap ->
            snap.toObjects(FeedPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                .take(FEED_SIZE.toInt())
        }
        return toPosts(base().orderBy("createdAt", Query.Direction.DESCENDING).limit(FEED_SIZE))
            .catch { e ->
                val missingIndex = (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION
                if (!missingIndex) throw e
                emitAll(toPosts(base().limit(FEED_SIZE * 3)))
            }
    }

    /**
     * One page of older active posts (newest first) created before `after`, for "load more"
     * (owner, 30 Nov 2026). Uses the same (status, [district,] createdAt desc) indexes.
     */
    suspend fun feedPage(district: String, after: com.google.firebase.Timestamp, size: Long = FEED_SIZE): Result<List<FeedPost>> =
        runCatching {
            var q: Query = posts.whereEqualTo("status", "ACTIVE")
            if (district.isNotBlank()) q = q.whereEqualTo("district", district)
            q.orderBy("createdAt", Query.Direction.DESCENDING).startAfter(after).limit(size).get().await()
                .toObjects(FeedPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeMyPosts(uid: String): Flow<List<FeedPost>> =
        posts.whereEqualTo("authorUid", uid).snapshots().map { snap ->
            snap.toObjects(FeedPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    suspend fun loadImage(postId: String): ByteArray? = try {
        val b64 = posts.document(postId).collection("image").document("data").get().await().getString("jpegB64")
        b64?.let { Base64.decode(it, Base64.DEFAULT) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun isLikedByMe(postId: String, uid: String): Boolean = try {
        posts.document(postId).collection("likes").document(uid).get().await().exists()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun isAdmin(uid: String): Boolean = try {
        db.collection("admins").document(uid).get().await().exists()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /**
     * Publishes a (face-blurred) JPEG. Earns [Rewards.postPoints] for the first
     * [Rewards.maxScoredPostsPerDay] posts of the day. Returns the points earned.
     */
    suspend fun createPost(
        uid: String,
        profile: UserProfile,
        jpeg: ByteArray,
        rawCaption: String,
        category: String,
        district: String,
        state: String,
        ledgerIds: Set<String>,
        official: Boolean = false,
        /** Photo from inside the player's home: only with the consent they just gave. */
        home: Boolean = false,
    ): Result<Long> {
        require(jpeg.size <= Privacy.feedMaxBytes) { "Photo too large" }
        val doc = posts.document()
        val dateKey = CurfewManager.todayDateKey()
        // Team posts never earn points (they seed the feed, they aren't play).
        val slot = if (official) null else nextPostSlot(dateKey, ledgerIds)
        val ledgerId = slot?.let { LedgerIds.postSlot(dateKey, it) }.orEmpty()
        val batch = db.batch()
        batch.set(
            doc,
            mapOf(
                "authorUid" to uid,
                "authorName" to if (official) "GullyHunt Team" else com.gullyhunt.app.core.ProfileInput.publicName(profile.displayName),
                "caption" to Privacy.cleanCaption(rawCaption),
                "category" to category.take(30),
                "district" to district.take(60),
                "state" to state.take(60),
                "status" to "ACTIVE",
                "likeCount" to 0L,
                "reportCount" to 0L,
                "scoredLedgerId" to ledgerId,
                "official" to official,
                "createdAt" to FieldValue.serverTimestamp(),
            ) + if (home) mapOf("home" to true, "consentAt" to FieldValue.serverTimestamp()) else emptyMap(),
        )
        batch.set(
            doc.collection("image").document("data"),
            mapOf("jpegB64" to Base64.encodeToString(jpeg, Base64.NO_WRAP)),
        )
        if (slot != null) {
            points.addAward(
                batch, uid,
                Award(ledgerId, LedgerKind.POST, Rewards.postPoints, ref = doc.id, dateKey = dateKey),
                profile.totalPoints,
            )
        }
        return when (points.commit(batch.commit(), doc.path)) {
            WriteOutcome.FAILED -> Result.failure(IllegalStateException("post failed"))
            else -> Result.success(if (slot != null) Rewards.postPoints else 0L)
        }
    }

    suspend fun setLiked(postId: String, uid: String, liked: Boolean): WriteOutcome {
        val post = posts.document(postId)
        val like = post.collection("likes").document(uid)
        val batch = db.batch()
        if (liked) {
            batch.set(like, mapOf("createdAt" to FieldValue.serverTimestamp()))
            batch.update(post, "likeCount", FieldValue.increment(1))
        } else {
            batch.delete(like)
            batch.update(post, "likeCount", FieldValue.increment(-1))
        }
        return points.commit(batch.commit(), post.path)
    }

    /** One report per player per post; the [Rewards.hideAfterReports]th report hides it. */
    suspend fun report(postId: String, uid: String, reason: ReportReason): Result<Unit> {
        val post = posts.document(postId)
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(post)
                val count = (snap.getLong("reportCount") ?: 0L) + 1
                val status = snap.getString("status") ?: "ACTIVE"
                tx.set(post.collection("reports").document(uid), mapOf("reason" to reason.name, "createdAt" to FieldValue.serverTimestamp()))
                tx.update(
                    post,
                    mapOf(
                        "reportCount" to count,
                        "status" to if (count >= Rewards.hideAfterReports) "HIDDEN" else status,
                    ),
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, post.path)
            Result.failure(e)
        }
    }

    /** Author deletes their post; a scored post gives its points back in the same write. */
    suspend fun deleteMyPost(post: FeedPost, uid: String, profile: UserProfile, ledgerIds: Set<String>): WriteOutcome {
        val doc = posts.document(post.id)
        val batch = db.batch()
        addReversalIfOwed(batch, post, uid, profile, ledgerIds)
        batch.delete(doc.collection("image").document("data"))
        batch.delete(doc)
        return points.commit(batch.commit(), doc.path)
    }

    /** An admin removed this post: its points go back (MARK-style "removal reverses points"). */
    suspend fun reverseRemovedPost(post: FeedPost, uid: String, profile: UserProfile, ledgerIds: Set<String>): WriteOutcome {
        val batch = db.batch()
        if (!addReversalIfOwed(batch, post, uid, profile, ledgerIds)) return WriteOutcome.SYNCED
        return points.commit(batch.commit(), "posts/${post.id}")
    }

    private fun addReversalIfOwed(batch: com.google.firebase.firestore.WriteBatch, post: FeedPost, uid: String, profile: UserProfile, ledgerIds: Set<String>): Boolean {
        val revId = LedgerIds.postReversal(post.id)
        if (post.scoredLedgerId.isBlank() || revId in ledgerIds) return false
        val amount = reversalAmount(Rewards.postPoints, profile.totalPoints)
        points.addAward(batch, uid, Award(revId, LedgerKind.POST_REVERSAL, amount, ref = post.id), profile.totalPoints)
        return true
    }

    /** Admins only (rules check admins/{uid}): ACTIVE (restore) or REMOVED. */
    suspend fun setStatusAsAdmin(postId: String, status: String): WriteOutcome =
        points.commit(posts.document(postId).update("status", status), "posts/$postId")

    companion object {
        /** Posts per page: the live first page and each "load more". */
        const val FEED_SIZE = 20L
    }
}
