package com.gullyhunt.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.gullyhunt.play.EmpireDifficulty
import com.gullyhunt.play.EmpireLand
import com.gullyhunt.play.FlagRecord
import com.gullyhunt.play.LandState
import com.gullyhunt.play.empireDayEndMillis
import com.gullyhunt.play.flagIdFor
import com.gullyhunt.play.newOwnerTag
import com.gullyhunt.play.shieldUntilMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.security.SecureRandom
import java.util.Date
import kotlin.random.Random

/** A flag in my private history, plus what only I may see (the place's name). */
data class MyFlag(val record: FlagRecord, val spotName: String, val spotType: String)

/** A land document: what everyone sees (colour + private tag), and how often it changed hands. */
data class LandDoc(val state: LandState, val claims: Long)

/**
 * Empire ("Mera Rajya") storage. Lands carry no uid or name: only a random tag that lives in the
 * owner's private `users/{uid}/empire/me`. firestore.rules check the day, the shield and the tag.
 */
class EmpireRepository(private val db: FirebaseFirestore, private val uid: String) {
    private fun meDoc() = db.collection("users").document(uid).collection("empire").document("me")
    private fun flags() = db.collection("users").document(uid).collection("flags")
    private fun lands() = db.collection("lands")

    /** My private tag; made once (needs the internet the first time). */
    suspend fun ensureTag(): Result<String> = runCatching {
        meDoc().get().await().getString("tag")?.let { return@runCatching it }
        val tag = newOwnerTag(Random(SecureRandom().nextLong()))
        withTimeout(10_000) { meDoc().set(mapOf("tag" to tag, "createdAt" to FieldValue.serverTimestamp())).await() }
        tag
    }

    fun observeFlags(): Flow<List<MyFlag>> = flags().snapshots().map { snap ->
        snap.documents.mapNotNull { d ->
            val landId = d.getString("landId") ?: return@mapNotNull null
            MyFlag(
                FlagRecord(
                    // Records from before 20 Nov 2026 are keyed by day and have no difficulty.
                    dayKey = d.getString("dayKey") ?: d.id,
                    landId = landId,
                    claimedAtMs = d.millis("claimedAt"),
                    took = d.getBoolean("took") == true,
                    wholeDay = d.getBoolean("wholeDay") == true,
                    difficulty = EmpireDifficulty.fromWire(d.getString("difficulty")),
                    id = d.id,
                ),
                spotName = d.getString("spotName").orEmpty(),
                spotType = d.getString("spotType").orEmpty(),
            )
        }
    }

    /** Live state of these lands (Firestore `in` takes 30 ids at a time). */
    fun observeLands(ids: List<String>): Flow<Map<String, LandDoc>> {
        if (ids.isEmpty()) return flowOf(emptyMap())
        val parts = ids.distinct().chunked(30).map { chunk ->
            lands().whereIn(FieldPath.documentId(), chunk).snapshots().map { snap ->
                snap.documents.associate { d ->
                    val claimed = d.millis("claimedAt")
                    d.id to LandDoc(
                        state = LandState(
                            ownerTag = d.getString("ownerTag").orEmpty(),
                            color = d.getString("color").orEmpty(),
                            claimedAtMs = claimed,
                            shieldUntilMs = shieldUntilMillis(claimed),
                            dayKey = d.getString("dayKey").orEmpty(),
                        ),
                        claims = d.getLong("claims") ?: 1L,
                    )
                }
            }
        }
        return combine(parts) { maps ->
            maps.fold(emptyMap()) { a, b -> a + b }
        }
    }

    /** One land's current state, or null if nobody holds it. */
    suspend fun getLand(landId: String): Result<LandDoc?> = runCatching {
        val d = withTimeout(10_000) { lands().document(landId).get().await() }
        if (!d.exists()) null else {
            val claimed = d.millis("claimedAt")
            LandDoc(
                LandState(d.getString("ownerTag").orEmpty(), d.getString("color").orEmpty(), claimed, shieldUntilMillis(claimed), d.getString("dayKey").orEmpty()),
                d.getLong("claims") ?: 1L,
            )
        }
    }

    /** Raises my flag: the land and this claim's private record in one write (rules need both). */
    suspend fun claim(
        land: EmpireLand,
        tag: String,
        color: String,
        existing: LandDoc?,
        district: String,
        dayKey: String,
        difficulty: EmpireDifficulty,
    ): Result<Unit> = runCatching {
        val claims = (existing?.claims ?: 0L) + 1L
        val batch = db.batch()
        batch.set(
            lands().document(land.landId),
            mapOf(
                "ownerTag" to tag,
                "color" to color,
                "claimedAt" to FieldValue.serverTimestamp(),
                "dayKey" to dayKey,
                "district" to district.take(60),
                "claims" to claims,
                "difficulty" to difficulty.name,
            ),
        )
        batch.set(
            flags().document(flagIdFor(land.landId, claims)),
            mapOf(
                "landId" to land.landId,
                "spotName" to land.spot.name.take(80),
                "spotType" to land.spot.type.name,
                "claimedAt" to FieldValue.serverTimestamp(),
                "took" to (existing != null),
                "wholeDay" to false,
                "dayEnd" to Timestamp(Date(empireDayEndMillis(dayKey))),
                "dayKey" to dayKey,
                "difficulty" to difficulty.name,
            ),
        )
        // Online only: a queued claim could be refused later, and the shield must be real.
        withTimeout(10_000) { batch.commit().await() }
    }

    suspend fun markWholeDay(flagId: String): Result<Unit> = runCatching {
        withTimeout(10_000) { flags().document(flagId).update("wholeDay", true).await() }
    }

    private fun DocumentSnapshot.millis(field: String): Long =
        getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: System.currentTimeMillis()
}
