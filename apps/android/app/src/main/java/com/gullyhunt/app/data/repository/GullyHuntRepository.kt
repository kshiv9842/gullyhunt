package com.gullyhunt.app.data.repository

import android.content.Context
import com.gullyhunt.app.R
import com.gullyhunt.app.core.HuntTtl
import com.gullyhunt.app.core.CurfewManager
import com.gullyhunt.app.core.OperationType
import com.gullyhunt.app.core.handleFirestoreError
import com.gullyhunt.app.data.model.Hunt
import com.gullyhunt.app.data.model.LeaderboardEntry
import com.gullyhunt.app.data.model.UserProfile
import com.gullyhunt.play.PlayRules
import com.gullyhunt.spots.GooglePlacesConfig
import com.gullyhunt.play.StopKind
import com.gullyhunt.play.basePoints
import com.gullyhunt.play.pointsAfterHints
import com.gullyhunt.play.stopAward
import kotlinx.coroutines.withTimeoutOrNull
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.cancellation.CancellationException

/** The hunt's game time is over (its code / actions no longer work). */
class HuntExpiredException : IllegalStateException("This hunt's game time is over.")

class GullyHuntRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        /** Live window of the player's hunts (history, owed points, the home list). */
        const val RECENT_HUNTS = 30
        /** Older hunts per "load more". */
        const val HUNTS_PAGE = 20
        /** "Building your hunt": wait this long for the server to confirm a new hunt. */
        const val CREATE_ACK_WAIT_MS = 5_000L
        /** Place / challenge ids kept in the private history (firestore.rules allow 1000). */
        const val HISTORY_MAX = 800
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    /**
     * The player's newest [RECENT_HUNTS] hunts, live, newest first. Paged on the server (owner,
     * 30 Nov 2026): older hunts come a page at a time from [myHuntsPage]. Needs the
     * (memberUids, createdAt desc) index in firestore.indexes.json; until it is deployed the old
     * unbounded query is used, so nothing breaks.
     */
    fun observeMyHunts(userId: String): Flow<List<Hunt>> = flow {
        val path = "hunts"
        val mine = db.collection("hunts").whereArrayContains("memberUids", userId)
        fun Flow<com.google.firebase.firestore.QuerySnapshot>.asHunts() = map { snapshot ->
            snapshot.toObjects(Hunt::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
        }
        emitAll(
            mine.orderBy("createdAt", Query.Direction.DESCENDING).limit(RECENT_HUNTS.toLong())
                .snapshots().asHunts()
                .catch { error ->
                    // The Firestore error can arrive wrapped: look through the whole cause chain.
                    val noIndex = error.isMissingIndex()
                    if (!noIndex) {
                        logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                        throw error
                    }
                    emitAll(mine.snapshots().asHunts())
                }
        )
    }

    // ---- Place history (owner, 30 Nov 2026) ------------------------------------------------------
    // Hunts are deleted when their game time ends, so the ids of places / challenges a player
    // finished are kept here (ids only: no names, no coordinates), private to the player, so the
    // next hunt still brings new places. Capped at [HISTORY_MAX] ids each, newest kept.

    private fun historyDoc(uid: String) = db.collection("users").document(uid).collection("history").document("places")

    /** (place ids, challenge ids) this player finished; empty when there is none yet. */
    suspend fun loadPlaceHistory(uid: String): Pair<List<String>, List<String>> = try {
        val d = historyDoc(uid).get().await()
        @Suppress("UNCHECKED_CAST") // Firestore lists of strings
        ((d.get("spotIds") as? List<String>).orEmpty()) to ((d.get("challengeIds") as? List<String>).orEmpty())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList<String>() to emptyList()
    }

    /**
     * A hunt made by an older app has no end time: its creator gives it one once (created +
     * game time, or now if that has passed), so it ends and the TTL policy deletes it too.
     */
    suspend fun backfillExpiry(hunt: Hunt, nowMillis: Long): Boolean = try {
        val created = hunt.createdAt?.toDate()?.time ?: nowMillis
        val end = HuntTtl.expiresAtMillis(created, hunt.mode, hunt.routes[hunt.creatorUid] == "AAS_PASS")
            .coerceAtLeast(nowMillis)
        db.collection("hunts").document(hunt.id).update(
            mapOf("expiresAt" to com.google.firebase.Timestamp(java.util.Date(end)), "updatedAt" to FieldValue.serverTimestamp()),
        ).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** Writes the whole (trimmed) history: the newest [HISTORY_MAX] ids of each kind. */
    suspend fun savePlaceHistory(uid: String, spotIds: List<String>, challengeIds: List<String>): Boolean = try {
        historyDoc(uid).set(
            mapOf(
                "spotIds" to spotIds.distinct().takeLast(HISTORY_MAX),
                "challengeIds" to challengeIds.distinct().takeLast(HISTORY_MAX),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** One page of the player's older hunts, newest first, created before `after`. */
    suspend fun myHuntsPage(userId: String, after: com.google.firebase.Timestamp, size: Int = HUNTS_PAGE): Result<List<Hunt>> =
        runCatching {
            db.collection("hunts").whereArrayContains("memberUids", userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .startAfter(after)
                .limit(size.toLong())
                .get().await()
                .toObjects(Hunt::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeHunt(huntId: String): Flow<Hunt?> = flow {
        val uid = requireUserId()
        val path = "hunts/$huntId"
        emitAll(
            db.collection("hunts").document(huntId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            Hunt::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeLeaderboard(): Flow<List<LeaderboardEntry>> = flow {
        val uid = requireUserId()
        val path = "leaderboard"
        emitAll(
            db.collection("leaderboard")
                .orderBy("totalPoints", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LeaderboardEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveUserProfile(
        displayName: String,
        phoneNumber: String,
        preferredLanguage: String,
        ageVerified: Boolean,
        role: String,
        existingProfile: UserProfile?
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(40)
            require(cleanName.length >= 2) { "Display name must be at least 2 characters." }
            require(ageVerified) { "You must confirm you are 18+ to play GullyHunt." }
            val cleanPhone = phoneNumber.trim().take(20)
            val safeLang = preferredLanguage.takeIf { it in listOf("EN", "HI", "BOTH") } ?: "HI"
            val safeRole = role.takeIf { it in listOf("EXPLORER", "TEACHER") } ?: "EXPLORER"

            path = "users/$uid"
            val userDoc = db.collection("users").document(uid)

            val totalPoints = existingProfile?.totalPoints ?: 0L
            val levelInfo = CurfewManager.calculateLevelProgress(totalPoints)
            val huntsCompleted = existingProfile?.huntsCompleted ?: 0L
            val spotsVerified = existingProfile?.spotsVerified ?: 0L
            val dailyStreak = existingProfile?.dailyStreak ?: 0L
            val lastDailyDate = existingProfile?.lastDailyDate ?: ""

            if (existingProfile == null) {
                val createPayload = mapOf(
                    "uid" to uid,
                    "displayName" to cleanName,
                    "phoneNumber" to cleanPhone,
                    "preferredLanguage" to safeLang,
                    "ageVerified" to true,
                    "role" to safeRole,
                    "totalPoints" to 0L,
                    "level" to 1L,
                    "huntsCompleted" to 0L,
                    "spotsVerified" to 0L,
                    "dailyStreak" to 0L,
                    "lastDailyDate" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to cleanName,
                    "phoneNumber" to cleanPhone,
                    "preferredLanguage" to safeLang,
                    "ageVerified" to true,
                    "role" to safeRole,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc.update(updatePayload).await()
            }

            // Keep public non-PII leaderboard entry in sync
            val leaderboardRef = db.collection("leaderboard").document(uid)
            val leaderboardSnap = leaderboardRef.get().await()
            if (!leaderboardSnap.exists()) {
                leaderboardRef.set(
                    mapOf(
                        "uid" to uid,
                        "displayName" to cleanName,
                        "totalPoints" to totalPoints,
                        "level" to levelInfo.level,
                        "huntsCompleted" to huntsCompleted,
                        "spotsVerified" to spotsVerified,
                        "badgeTitle" to levelInfo.badgeTitle,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                leaderboardRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "totalPoints" to totalPoints,
                        "level" to levelInfo.level,
                        "huntsCompleted" to huntsCompleted,
                        "spotsVerified" to spotsVerified,
                        "badgeTitle" to levelInfo.badgeTitle,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Saves a new hunt. The write lands in the phone's Firestore cache at once; the server's
     * answer is awaited at most [CREATE_ACK_WAIT_MS], then the hunt opens from the cache (a slow
     * network must not hold "Building your hunt"). A late refusal comes to [onLateFailure].
     */
    suspend fun createHunt(hunt: Hunt, onLateFailure: (Exception) -> Unit = {}): Result<String> {
        var path = "hunts"
        return try {
            val uid = requireUserId()
            require(hunt.title.trim().length >= 3) { "Hunt title must be at least 3 characters." }
            require(hunt.spots.isNotEmpty()) { "Hunt must include at least one spot." }
            val docRef = db.collection("hunts").document()
            path = docRef.path
            val now = System.currentTimeMillis()
            val prepared = hunt.copy(
                creatorUid = uid,
                memberUids = if (uid in hunt.memberUids) hunt.memberUids else listOf(uid),
                spotCount = hunt.spots.size.toLong(),
                // Every hunt is time-bound; the time depends on the kind of game.
                expiresAt = com.google.firebase.Timestamp(
                    java.util.Date(HuntTtl.expiresAtMillis(now, hunt.mode, hunt.routes[uid] == "AAS_PASS")),
                ),
            )
            try {
                val write = docRef.set(prepared.toCreateMap())
                val acked = kotlinx.coroutines.withTimeoutOrNull(CREATE_ACK_WAIT_MS) { write.await(); true }
                if (acked == null) {
                    android.util.Log.i("GullyHuntRepo", "createHunt: server slow, opening the hunt from the phone's copy")
                    write.addOnFailureListener { e -> handleFirestoreError(e, OperationType.CREATE, docRef.path); onLateFailure(e) }
                }
            } catch (e: Exception) {
                // Test builds: the hunt's shape (no names, ids or places) so a rules refusal can be traced.
                if (com.gullyhunt.app.BuildConfig.DEBUG) {
                    android.util.Log.w(
                        "HuntCreateDebug",
                        "mode=${prepared.mode} titleLen=${prepared.title.length} localityLen=${prepared.localityName.length} " +
                            "distKm=${prepared.totalDistanceKm} spots=${prepared.spots.size} members=${prepared.memberUids.size} " +
                            "routes=${prepared.routes.keys.map { if (it == uid) "me" else "other" }}:${prepared.routes.values} " +
                            "difficulty='${prepared.difficulty}' scored=${prepared.scored} dailyDateLen=${prepared.dailyDate.length} " +
                            "joinCodeLen=${prepared.joinCode.length} fromNameLen=${prepared.fromName.length} keys=${prepared.toCreateMap().keys.sorted()}",
                    )
                }
                throw e
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinHuntByCode(rawCode: String): Result<String> {
        val code = rawCode.trim().uppercase()
        val path = "hunts"
        return try {
            val uid = requireUserId()
            require(code.length in 4..12) { "Enter a valid invite code (4–12 characters)." }

            val querySnapshot = db.collection("hunts")
                .whereEqualTo("openToJoin", true)
                .whereEqualTo("joinCode", code)
                .limit(1)
                .get()
                .await()

            val doc = querySnapshot.documents.firstOrNull()
                ?: return Result.failure(IllegalArgumentException("No active Team or School hunt found with code $code."))

            val hunt = doc.toObject(Hunt::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Could not read hunt details."))

            if (hunt.status == "COMPLETED") {
                return Result.failure(IllegalStateException("That hunt has already been completed."))
            }

            // Time-bound games: an ended hunt's code no longer works.
            if (hunt.isExpired()) return Result.failure(HuntExpiredException())

            if (uid in hunt.memberUids) {
                return Result.success(doc.id)
            }

            if (hunt.memberUids.size >= 20) {
                return Result.failure(IllegalStateException("This hunt has reached its 20-player team limit."))
            }

            val updatedMembers = hunt.memberUids + uid
            db.collection("hunts").document(doc.id)
                .update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()

            Result.success(doc.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * The hunt as it is now (server, or the phone's cache with queued writes when offline), so a
     * write never brings back an older copy of the other stops.
     */
    private suspend fun latest(hunt: Hunt): Hunt = runCatching {
        withTimeoutOrNull(5_000L) {
            db.collection("hunts").document(hunt.id).get().await()
                .toObject(Hunt::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
    }.getOrNull() ?: hunt

    /** Sets this player's route on a hunt, once (rules refuse a change). */
    suspend fun setMyRoute(hunt: Hunt, route: com.gullyhunt.play.HuntRoute): Result<Unit> = runCatching {
        val uid = requireUserId()
        if (hunt.hasRouteFor(uid)) return@runCatching
        withTimeoutOrNull(8_000L) {
            db.collection("hunts").document(hunt.id)
                .update(mapOf("routes.$uid" to route.name, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
    }

    /**
     * Unlocks the next hint level (1 → text hint, 2 → direction, 3 → spot on the map).
     * Each level lowers what the stop is worth (PlayRules.hintCosts). Returns the new level.
     */
    suspend fun unlockSpotHint(huntIn: Hunt, spotIndex: Int): Result<Int> {
        val path = "hunts/${huntIn.id}"
        return try {
            requireUserId()
            val hunt = latest(huntIn)
            require(hunt.id.isNotBlank()) { "Missing hunt ID." }
            if (hunt.status == "COMPLETED") {
                return Result.failure(IllegalStateException("Hunt is already completed."))
            }
            if (spotIndex !in hunt.spots.indices) {
                return Result.failure(IllegalArgumentException("Invalid spot index."))
            }
            val currentSpot = hunt.spots[spotIndex]
            val level = currentSpot.hintLevel.toInt()
            if (currentSpot.spotCompleted || level >= PlayRules.maxHintLevel) {
                return Result.success(level)
            }
            val newLevel = level + 1
            val base = basePoints(if (currentSpot.isChallenge) StopKind.CHALLENGE else StopKind.SPOT, hunt.engineDifficulty)
            val updatedSpots = hunt.spots.mapIndexed { idx, spot ->
                if (idx == spotIndex) {
                    spot.copy(
                        hintUnlocked = true,
                        hintLevel = newLevel.toLong(),
                        points = pointsAfterHints(base, newLevel),
                    )
                } else {
                    spot
                }
            }

            db.collection("hunts").document(hunt.id)
                .update(
                    mapOf(
                        "spots" to updatedSpots.map { it.toMap() },
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()

            Result.success(newLevel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Marks a stop as checked in for the whole team. Points are not written here: every
     * member's app then claims the stop from its own ledger (PointsRepository.owedFromHunts),
     * so each member gets the full points exactly once, even offline.
     * Returns what this check-in is worth to the player (stop + completion bonus).
     * TODO(server): the check-in itself is still written by the client; move it to a Cloud
     * Function with server-side photo verification before launch.
     */
    suspend fun completeSpotCheckIn(
        huntIn: Hunt,
        spotIndex: Int,
        aiFeedback: String,
    ): Result<Long> {
        val path = "hunts/${huntIn.id}"
        return try {
            val uid = requireUserId()
            // The photo check can take ~45 s; meanwhile other stops may have been done or hinted.
            val hunt = latest(huntIn)
            require(hunt.id.isNotBlank()) { "Missing hunt ID." }
            if (hunt.status == "COMPLETED") {
                return Result.failure(IllegalStateException("This hunt is already completed."))
            }
            if (spotIndex !in hunt.spots.indices) {
                return Result.failure(IllegalArgumentException("Invalid spot index."))
            }
            val targetSpot = hunt.spots[spotIndex]
            if (targetSpot.spotCompleted) {
                return Result.success(0L)
            }

            val updatedSpots = hunt.spots.mapIndexed { idx, spot ->
                if (idx == spotIndex) {
                    spot.copy(
                        spotCompleted = true,
                        verifiedByUid = uid,
                        aiFeedback = aiFeedback.take(300),
                        // A friend hunt's creator never earns points from it.
                        teamUids = hunt.memberUids.ifEmpty { listOf(uid) }
                            .filter { !(hunt.isFriend && it == hunt.creatorUid) },
                    )
                } else {
                    spot
                }
            }

            val completedCount = updatedSpots.count { it.spotCompleted }.toLong()
            val allDone = completedCount >= hunt.spotCount
            val stopPoints = stopAward(targetSpot.points, hunt.mode == "DAILY")
            val bonus = if (hunt.isHome) com.gullyhunt.play.HomeRules.completionBonus else PlayRules.completionBonus
            val pointsAwarded = if (!hunt.scored) 0L else stopPoints + if (allDone) bonus else 0L

            val write = db.collection("hunts").document(hunt.id)
                .update(
                    mapOf(
                        "spots" to updatedSpots.map { it.toMap() },
                        "completedSpots" to completedCount,
                        "totalPointsEarned" to hunt.totalPointsEarned + pointsAwarded,
                        "status" to if (allDone) "COMPLETED" else "ACTIVE",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            // Offline: the write is queued on the phone and syncs by itself.
            withTimeoutOrNull(8_000L) { write.await(); true }

            Result.success(pointsAwarded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Google Maps Platform terms: latitude/longitude from Google Places may be kept at most
     * 30 days (the place ID may be kept). Clears coordinates of Google-sourced stops in this
     * player's hunts older than that. Returns how many hunts were cleaned.
     */
    suspend fun scrubExpiredGoogleCoordinates(hunts: List<Hunt>, nowMillis: Long = System.currentTimeMillis()): Int {
        val uid = auth.currentUser?.uid ?: return 0
        val cutoff = nowMillis - GooglePlacesConfig.maxCoordinateDays * 86_400_000L
        var cleaned = 0
        for (hunt in hunts) {
            val created = hunt.createdAt?.toDate()?.time ?: continue
            if (created > cutoff || uid !in hunt.memberUids || hunt.id.isBlank()) continue
            val needs = hunt.spots.any { it.sourceId.startsWith("google:") && (it.latitude != 0.0 || it.longitude != 0.0) }
            if (!needs) continue
            val spots = hunt.spots.map {
                if (it.sourceId.startsWith("google:")) it.copy(latitude = 0.0, longitude = 0.0) else it
            }
            try {
                db.collection("hunts").document(hunt.id)
                    .update(mapOf("spots" to spots.map { it.toMap() }, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
                cleaned++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, "hunts/${hunt.id}")
            }
        }
        return cleaned
    }

    suspend fun deleteHunt(huntId: String): Result<Unit> {
        val path = "hunts/$huntId"
        return try {
            requireUserId()
            db.collection("hunts").document(huntId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        observedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == observedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
