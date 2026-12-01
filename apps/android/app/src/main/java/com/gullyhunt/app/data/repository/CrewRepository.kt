package com.gullyhunt.app.data.repository

import com.gullyhunt.app.core.OperationType
import com.gullyhunt.app.core.handleFirestoreError
import com.gullyhunt.app.data.model.Crew
import com.gullyhunt.play.Rewards
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import kotlin.coroutines.cancellation.CancellationException

/**
 * Persistent teams. Players join with the crew's code themselves (nobody is added without
 * their consent); a Team hunt started with a crew includes every member, and each member
 * earns full points for every stop the team checks in (points are never split).
 */
class CrewRepository(private val db: FirebaseFirestore) {
    private val crews = db.collection("crews")

    fun observeMyCrews(uid: String): Flow<List<Crew>> =
        crews.whereArrayContains("memberUids", uid).snapshots().map {
            it.toObjects(Crew::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).sortedBy { c -> c.name }
        }

    suspend fun create(uid: String, myName: String, name: String): Result<String> = run("crews") {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(30)
        require(clean.length >= 2) { "name" }
        val doc = crews.document()
        doc.set(
            mapOf(
                "name" to clean,
                "leaderUid" to uid,
                "memberUids" to listOf(uid),
                "memberNames" to mapOf(uid to com.gullyhunt.app.core.ProfileInput.publicName(myName)),
                "joinCode" to newCode(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        doc.id
    }

    suspend fun join(uid: String, myName: String, rawCode: String): Result<String> = run("crews") {
        val code = rawCode.trim().uppercase()
        require(code.length == 6) { "code" }
        val doc = crews.whereEqualTo("joinCode", code).limit(1).get().await().documents.firstOrNull()
            ?: throw IllegalArgumentException("not found")
        val crew = doc.toObject(Crew::class.java) ?: throw IllegalStateException("bad crew")
        if (uid in crew.memberUids) return@run doc.id
        require(crew.memberUids.size < Rewards.maxCrewSize) { "full" }
        doc.reference.update(
            mapOf(
                "memberUids" to FieldValue.arrayUnion(uid),
                "memberNames.$uid" to com.gullyhunt.app.core.ProfileInput.publicName(myName),
            )
        ).await()
        doc.id
    }

    /** A member leaves; when the leader leaves, the crew ends (older hunts keep their points). */
    suspend fun leave(uid: String, crew: Crew): Result<String> = run("crews/${crew.id}") {
        if (crew.leaderUid == uid) {
            crews.document(crew.id).delete().await()
        } else {
            crews.document(crew.id).update(
                mapOf(
                    "memberUids" to FieldValue.arrayRemove(uid),
                    "memberNames.$uid" to FieldValue.delete(),
                )
            ).await()
        }
        crew.id
    }

    private suspend fun <T> run(path: String, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, path)
        Result.failure(e)
    }

    private fun newCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        return (1..6).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }
}
