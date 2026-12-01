package com.gullyhunt.app.data.repository

import com.gullyhunt.app.data.model.AppEvent
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.engine.GenericChallenge
import com.gullyhunt.play.CivicCheck
import com.gullyhunt.play.LedgerIds
import com.gullyhunt.play.LedgerKind
import com.gullyhunt.play.Rewards
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * Content admins publish in Firestore (no app update needed): event banners and regional
 * challenge packs. Players can only read these. Also the civic "is it working?" answers.
 */
class ContentRepository(private val db: FirebaseFirestore, private val points: PointsRepository) {

    /**
     * In-app feedback to the team (`feedback/{id}`; players can only create, admins read).
     * Contact details are removed first. Offline it waits in the phone's queue (PENDING).
     */
    suspend fun sendFeedback(uid: String, rating: Int, category: String, message: String, appVersion: String, lang: String): WriteOutcome {
        val doc = db.collection("feedback").document()
        return points.commit(
            doc.set(
                mapOf(
                    "uid" to uid,
                    "rating" to rating.coerceIn(com.gullyhunt.play.FeedbackRules.minRating, com.gullyhunt.play.FeedbackRules.maxRating).toLong(),
                    "category" to category.takeIf { it in com.gullyhunt.play.FeedbackRules.categories }.orEmpty().ifBlank { "OTHER" },
                    "message" to com.gullyhunt.play.Privacy.cleanFeedback(message),
                    "appVersion" to appVersion.take(20),
                    "lang" to lang.take(4),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ),
            doc.path,
        )
    }

    fun observeEvents(): Flow<List<AppEvent>> =
        db.collection("events").snapshots().map { it.toObjects(AppEvent::class.java) }

    /**
     * Extra challenges for `state` (plus packs marked "*", for everyone). Never blocks a hunt:
     * returns an empty list on any error or after a short wait.
     * Doc shape: { state: "Uttar Pradesh" | "*", challenges: [{id, hi, en, verifyLabel}] }.
     */
    suspend fun challengePack(state: String): List<GenericChallenge> = try {
        withTimeoutOrNull(PACK_WAIT_MS) {
            val keys = listOf("*") + listOfNotNull(state.takeIf { it.isNotBlank() })
            db.collection("challengePacks").whereIn("state", keys).get().await().documents.flatMap { doc ->
                @Suppress("UNCHECKED_CAST") // Firestore arrays of maps arrive as List<Map<String, Any>>.
                val list = doc.get("challenges") as? List<Map<String, Any?>> ?: emptyList()
                list.mapNotNull { m ->
                    val id = (m["id"] as? String)?.takeIf { it.matches(Regex("^[a-z0-9_]{3,40}$")) } ?: return@mapNotNull null
                    val hi = (m["hi"] as? String)?.take(160)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val en = (m["en"] as? String)?.take(160)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val label = (m["verifyLabel"] as? String)?.take(60)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    GenericChallenge("pack_$id", hi, en, label)
                }
            }
        } ?: emptyList()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    /**
     * Saves a civic answer (place id only, never coordinates or a photo) and pays
     * [Rewards.civicCheckPoints] once per stop, whatever the answer.
     */
    suspend fun submitCivic(
        uid: String,
        profile: UserProfile?,
        huntId: String,
        stopIndex: Int,
        placeId: String,
        check: CivicCheck,
        ok: Boolean,
        toldSomeone: Boolean?,
    ): WriteOutcome {
        val batch = db.batch()
        batch.set(
            db.collection("civicReports").document("${huntId}_${stopIndex}_$uid"),
            mapOf(
                "uid" to uid,
                "huntId" to huntId,
                "stopIndex" to stopIndex.toLong(),
                "placeId" to placeId.take(80),
                "check" to check.name,
                "ok" to ok,
                "toldSomeone" to (toldSomeone ?: false),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        points.addAward(
            batch, uid,
            Award(LedgerIds.civic(huntId, stopIndex), LedgerKind.CIVIC, Rewards.civicCheckPoints, huntId, stopIndex),
            profile?.totalPoints ?: 0L,
        )
        return points.commit(batch.commit(), "civicReports")
    }

    private companion object {
        const val PACK_WAIT_MS = 3_000L
    }
}
