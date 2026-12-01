package com.gullyhunt.app.data.repository

import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.OperationType
import com.gullyhunt.app.core.handleFirestoreError
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.LeaderboardEntry
import com.gullyhunt.app.data.model.LeaderboardScope
import com.gullyhunt.app.data.model.LedgerEntry
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.play.LedgerIds
import com.gullyhunt.play.LedgerKind
import com.gullyhunt.play.PlayRules
import com.gullyhunt.play.HomeRules
import com.gullyhunt.play.stopAward
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/** Outcome of a write: on the server, queued on the phone (offline), or refused. */
enum class WriteOutcome { SYNCED, PENDING, FAILED }

/**
 * One award. Applied as a single batch: the ledger line + the matching change to the player's
 * totals. firestore.rules accepts the batch only if that ledger id is new and the total moves
 * by exactly its points, so an award can never be paid twice (offline retries, double taps).
 */
data class Award(
    val id: String,
    val kind: LedgerKind,
    val points: Long,
    val ref: String = "",
    val stopIndex: Int = -1,
    val dateKey: String = "",
    val spotsVerified: Long = 0L,
    val huntsCompleted: Long = 0L,
    val dailyStreak: Long? = null,
    val lastDailyDate: String? = null,
)

class PointsRepository(private val db: FirebaseFirestore) {
    companion object {
        /** Live ledger window: plenty for recent hunts, the streak and new-award moments. */
        const val RECENT_LEDGER = 300
        /** Points history page size. */
        const val LEDGER_PAGE = 20
        /** Ranks tab: the top 10, then "you" (owner, 30 Nov 2026). */
        const val TOP_RANKS = 10
        private const val COMMIT_WAIT_MS = 8_000L
    }

    private fun ledger(uid: String) = db.collection("users").document(uid).collection("ledger")

    /**
     * The player's newest [RECENT_LEDGER] ledger lines (newest first), live, with whether they came
     * only from the phone's cache. Paged on the server (owner, 30 Nov 2026): older lines are read
     * page by page ([ledgerPage]) and checked one by one ([isPaid]) instead of all at once.
     */
    fun observeLedger(uid: String): Flow<Pair<List<LedgerEntry>, Boolean>> =
        ledger(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(RECENT_LEDGER.toLong())
            .snapshots(MetadataChanges.INCLUDE).map { snap ->
                val entries = snap.toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                entries to snap.metadata.isFromCache
            }

    /** One page of older ledger lines, newest first, after `after` (null = from the newest). */
    suspend fun ledgerPage(uid: String, after: com.google.firebase.Timestamp?, size: Int = LEDGER_PAGE): Result<List<LedgerEntry>> =
        runCatching {
            var q = ledger(uid).orderBy("createdAt", Query.Direction.DESCENDING)
            if (after != null) q = q.startAfter(after)
            q.limit(size.toLong()).get().await()
                .toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    /**
     * Whether ledger line `id` exists (an award older than the live window). Server first, the
     * phone's cache when offline. Null = unknown (offline and not cached): don't send then.
     */
    suspend fun isPaid(uid: String, id: String): Boolean? {
        val ref = ledger(uid).document(id)
        return runCatching { ref.get(com.google.firebase.firestore.Source.SERVER).await().exists() }.getOrNull()
            ?: runCatching { ref.get(com.google.firebase.firestore.Source.CACHE).await().exists().takeIf { it } }.getOrNull()
    }

    /** Adds `award` (ledger line + totals) to `batch`. `currentTotal` only feeds the level badge. */
    fun addAward(batch: WriteBatch, uid: String, award: Award, currentTotal: Long) {
        batch.set(
            ledger(uid).document(award.id),
            mapOf(
                "kind" to award.kind.name,
                "points" to award.points,
                "ref" to award.ref,
                "stopIndex" to award.stopIndex.toLong(),
                "dateKey" to award.dateKey,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        val update = mutableMapOf<String, Any>(
            "totalPoints" to FieldValue.increment(award.points),
            "level" to CurfewManager.calculateLevelProgress((currentTotal + award.points).coerceAtLeast(0L)).level,
            "lastLedgerId" to award.id,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (award.spotsVerified != 0L) update["spotsVerified"] = FieldValue.increment(award.spotsVerified)
        if (award.huntsCompleted != 0L) update["huntsCompleted"] = FieldValue.increment(award.huntsCompleted)
        award.dailyStreak?.let { update["dailyStreak"] = it }
        award.lastDailyDate?.let { update["lastDailyDate"] = it }
        batch.update(db.collection("users").document(uid), update)
    }

    suspend fun award(uid: String, award: Award, currentTotal: Long): WriteOutcome {
        val batch = db.batch()
        addAward(batch, uid, award, currentTotal)
        return commit(batch.commit(), "users/$uid/ledger/${award.id}")
    }

    /**
     * Awards this player is owed from their hunts and hasn't got yet: every checked-in stop
     * they were on the team for (whoever took the photo), and the completion bonus.
     * Stops checked in before the ledger existed have no `teamUids`; they were already paid.
     */
    fun owedFromHunts(uid: String, hunts: List<Hunt>, ledgerIds: Set<String>, profile: UserProfile?): List<Award> {
        val out = mutableListOf<Award>()
        val today = CurfewManager.todayDateKey()
        for (hunt in hunts) {
            if (hunt.id.isBlank() || uid !in hunt.memberUids || !hunt.scored) continue
            // The creator of a friend hunt never earns from it (firestore.rules refuse it too).
            if (hunt.isFriend && hunt.creatorUid == uid) continue
            val isDaily = hunt.mode == "DAILY"
            hunt.spots.forEachIndexed { idx, spot ->
                val id = LedgerIds.stop(hunt.id, idx)
                if (spot.spotCompleted && uid in spot.teamUids && id !in ledgerIds) {
                    out += Award(id, LedgerKind.STOP, stopAward(spot.points, isDaily), hunt.id, idx, spotsVerified = 1L)
                }
            }
            val doneId = LedgerIds.huntDone(hunt.id)
            if (hunt.status == "COMPLETED" && hunt.spots.any { it.teamUids.isNotEmpty() } && doneId !in ledgerIds) {
                val streakUp = isDaily && profile?.lastDailyDate != today
                out += Award(
                    doneId, LedgerKind.HUNT_DONE, if (hunt.isHome) HomeRules.completionBonus else PlayRules.completionBonus, hunt.id, huntsCompleted = 1L,
                    dailyStreak = if (streakUp) (profile?.dailyStreak ?: 0L) + 1L else null,
                    lastDailyDate = if (isDaily) today else null,
                )
            }
        }
        return out
    }

    /**
     * Copies the player's totals to their public leaderboard row (name, points, level, area;
     * never email, phone or exact location). The rules require the row's points to equal the
     * profile's, so it can't be inflated on its own.
     */
    suspend fun syncLeaderboard(uid: String, profile: UserProfile, district: String, state: String): WriteOutcome {
        val level = CurfewManager.calculateLevelProgress(profile.totalPoints)
        val data = mutableMapOf<String, Any>(
            "uid" to uid,
            "displayName" to com.gullyhunt.app.core.ProfileInput.publicName(profile.displayName),
            "totalPoints" to profile.totalPoints,
            "level" to level.level,
            "huntsCompleted" to profile.huntsCompleted,
            "spotsVerified" to profile.spotsVerified,
            "badgeTitle" to level.badgeTitle,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (district.isNotBlank()) data["district"] = district.take(60)
        if (state.isNotBlank()) data["state"] = state.take(60)
        return commit(db.collection("leaderboard").document(uid).set(data, SetOptions.merge()), "leaderboard/$uid")
    }

    /**
     * Top [TOP_RANKS] players in a scope, sorted on the server (owner, 30 Nov 2026: the Ranks tab
     * shows the top 10 and "you"). Area scopes need the (district|state, totalPoints desc)
     * indexes in firestore.indexes.json; until they are deployed the old read (up to 300 rows,
     * sorted on the phone) is used, so nothing breaks.
     */
    fun observeLeaderboard(scope: LeaderboardScope, area: String): Flow<List<LeaderboardEntry>> {
        val col = db.collection("leaderboard")
        val byPoints = { q: Query -> q.orderBy("totalPoints", Query.Direction.DESCENDING).limit(TOP_RANKS.toLong()) }
        val query = when (scope) {
            LeaderboardScope.INDIA -> byPoints(col)
            LeaderboardScope.STATE -> byPoints(col.whereEqualTo("state", area))
            LeaderboardScope.DISTRICT -> byPoints(col.whereEqualTo("district", area))
        }
        val fallback = when (scope) {
            LeaderboardScope.INDIA -> null
            LeaderboardScope.STATE -> col.whereEqualTo("state", area).limit(300)
            LeaderboardScope.DISTRICT -> col.whereEqualTo("district", area).limit(300)
        }
        fun Flow<com.google.firebase.firestore.QuerySnapshot>.top() = map { snap ->
            snap.toObjects(LeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.totalPoints }
                .take(TOP_RANKS)
        }
        return query.snapshots().top().catch { e ->
            if (fallback == null || !e.isMissingIndex()) throw e
            emitAll(fallback.snapshots().top())
        }
    }

    /** All-India rank: 1 + players with more points. */
    suspend fun indiaRank(points: Long): Long? = rankIn(LeaderboardScope.INDIA, "-", points)

    /** Rank in a scope: 1 + players there with more points (a server count, not a download). */
    suspend fun rankIn(scope: LeaderboardScope, area: String, points: Long): Long? = try {
        val col = db.collection("leaderboard")
        val base = when (scope) {
            LeaderboardScope.INDIA -> col
            LeaderboardScope.STATE -> col.whereEqualTo("state", area)
            LeaderboardScope.DISTRICT -> col.whereEqualTo("district", area)
        }
        base.whereGreaterThan("totalPoints", points).count().get(AggregateSource.SERVER).await().count + 1
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Waits briefly for the server; offline the write stays queued and syncs later by itself. */
    suspend fun commit(task: Task<Void>, path: String): WriteOutcome = try {
        if (withTimeoutOrNull(COMMIT_WAIT_MS) { task.await(); true } == null) WriteOutcome.PENDING
        else WriteOutcome.SYNCED
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, path)
        WriteOutcome.FAILED
    }
}

/** A Firestore "this query needs an index" error, anywhere in the cause chain. */
internal fun Throwable.isMissingIndex(): Boolean = generateSequence(this as Throwable?) { it.cause }.take(6).any {
    (it as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
        com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION
}
