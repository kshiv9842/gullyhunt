package com.gullyhunt.app.data.model

import com.gullyhunt.play.AasPassKind
import com.gullyhunt.play.AasPassStage
import com.gullyhunt.play.HuntRoute
import androidx.annotation.Keep
import androidx.annotation.StringRes
import com.gullyhunt.app.R
import com.gullyhunt.engine.Difficulty
import com.gullyhunt.engine.SpotType
import com.gullyhunt.play.PlayRules
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class HuntMode(@param:StringRes val labelRes: Int) {
    SOLO(R.string.mode_solo),
    TEAM(R.string.mode_team),
    DAILY(R.string.mode_daily),
    /** Ghar Mode: everyday things inside your own home; no GPS, allowed at any hour. */
    HOME(R.string.mode_home),
    /** Made by a friend for this player: the creator picked the stops (from the engine's safe list). */
    FRIEND(R.string.mode_friend),
    SCHOOL(R.string.school_mode_title);

    companion object {
        fun safeFrom(raw: String): HuntMode =
            entries.firstOrNull { it.name == raw } ?: SOLO
    }
}

enum class PreferredLanguage(val code: String, val displayLabel: String) {
    BOTH("BOTH", "Hindi + English"),
    HI("HI", "हिन्दी (Hindi)"),
    EN("EN", "English");

    companion object {
        fun safeFrom(raw: String): PreferredLanguage =
            entries.firstOrNull { it.code == raw } ?: HI
    }
}

/** Stored as the stop's `category`. Mirrors the engine's SpotType, plus CHALLENGE. */
enum class SpotCategory(@param:StringRes val labelRes: Int) {
    TEMPLE(R.string.cat_temple),
    MOSQUE(R.string.cat_mosque),
    CHURCH(R.string.cat_church),
    GURUDWARA(R.string.cat_gurudwara),
    SCHOOL(R.string.cat_school),
    HAND_PUMP(R.string.cat_hand_pump),
    WELL(R.string.cat_well),
    POND(R.string.cat_pond),
    SHOP(R.string.cat_shop),
    PANCHAYAT_BHAWAN(R.string.cat_panchayat),
    TREE(R.string.cat_tree),
    STATUE(R.string.cat_statue),
    PLAYGROUND(R.string.cat_playground),
    WATER_TANK(R.string.cat_water_tank),
    BUS_STOP(R.string.cat_bus_stop),
    OTHER(R.string.cat_other),
    CHALLENGE(R.string.cat_challenge),
    /** Old AI-generated hunts only. */
    HERITAGE(R.string.cat_other);

    companion object {
        fun safeFrom(raw: String): SpotCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER

        fun of(type: SpotType?): SpotCategory =
            if (type == null) CHALLENGE else entries.firstOrNull { it.name == type.name } ?: OTHER
    }
}

/** Player-facing difficulty → engine difficulty. */
enum class HuntDifficulty(val engine: Difficulty, @param:StringRes val labelRes: Int, @param:StringRes val detailRes: Int) {
    EASY(Difficulty.EASY, R.string.difficulty_easy, R.string.difficulty_easy_detail),
    MEDIUM(Difficulty.MEDIUM, R.string.difficulty_medium, R.string.difficulty_medium_detail),
    HARD(Difficulty.HARD, R.string.difficulty_hard, R.string.difficulty_hard_detail),
    EXPAND(Difficulty.EXPAND, R.string.difficulty_expand, R.string.difficulty_expand_detail),
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val preferredLanguage: String = "HI",
    val ageVerified: Boolean = false,
    val role: String = "EXPLORER",
    val totalPoints: Long = 0L,
    val level: Long = 1L,
    val huntsCompleted: Long = 0L,
    val spotsVerified: Long = 0L,
    val dailyStreak: Long = 0L,
    val lastDailyDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val totalPoints: Long = 0L,
    val level: Long = 1L,
    val huntsCompleted: Long = 0L,
    val spotsVerified: Long = 0L,
    val badgeTitle: String = "Gully Rookie",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HuntSpot(
    val orderIndex: Long = 1L,
    val name: String = "",
    val category: String = "TEMPLE",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val riddleEn: String = "",
    val riddleHi: String = "",
    val hintEn: String = "",
    val hintHi: String = "",
    val safetyNote: String = "",
    val visualCue: String = "",
    val points: Long = 100L,
    val spotCompleted: Boolean = false,
    val hintUnlocked: Boolean = false,
    val verifiedByUid: String = "",
    val aiFeedback: String = "",
    /** "SPOT" (real place, geofenced) or "CHALLENGE" (location-free photo task). */
    val kind: String = "SPOT",
    /** Engine spot id ("osm:node/123") or challenge id; feeds visited/done lists. */
    val sourceId: String = "",
    /** What the photo model must see (spot type or challenge label). */
    val verifyLabel: String = "",
    /** Hints used: 0..3. Level 3 shows this spot on the map. */
    val hintLevel: Long = 0L,
    /**
     * Team members when this stop was checked in. Each of them earns the stop's full points
     * (via their own ledger). Empty for stops checked in before the ledger existed.
     */
    val teamUids: List<String> = emptyList(),
    /** Aas Pass route (play from home): "NAME" or "TYPE", the 4 choices and the right one. */
    val aasKind: String = "",
    val aasOptions: List<String> = emptyList(),
    val aasAnswer: String = "",
    val aasRiddleHi: String = "",
    val aasRiddleEn: String = "",
    val aasOptionKinds: List<String> = emptyList(),
    val aasShowShape: Boolean = false,
) {
    val isChallenge: Boolean get() = kind == "CHALLENGE"
    /** Stops of a hunt made without a location: Aas Pass only, nothing to visit. */
    val isQuizOnly: Boolean get() = kind == "QUIZ"
    val solvedFromHome: Boolean get() = spotCompleted && aiFeedback == AAS_PASS_DONE
    fun aasStage(): AasPassStage? =
        if (aasOptions.size < 2 || aasAnswer.isBlank()) null
        else AasPassStage(
            AasPassKind.entries.firstOrNull { it.name == aasKind } ?: AasPassKind.NAME, aasOptions, aasAnswer,
            aasRiddleHi, aasRiddleEn, aasOptionKinds, aasShowShape,
        )
    /** The answer: hidden from the player until the stop is checked in (or the map hint). */
    fun nameRevealed(): Boolean = spotCompleted || hintLevel >= 3L

    fun toMap(): Map<String, Any> = mapOf(
        "orderIndex" to orderIndex,
        "name" to name.take(80),
        "category" to category,
        "latitude" to latitude,
        "longitude" to longitude,
        "riddleEn" to riddleEn.take(400),
        "riddleHi" to riddleHi.take(400),
        "hintEn" to hintEn.take(250),
        "hintHi" to hintHi.take(250),
        "safetyNote" to safetyNote.take(200),
        "visualCue" to visualCue.take(200),
        "points" to points.coerceAtLeast(PlayRules.minStopPoints),
        "spotCompleted" to spotCompleted,
        "hintUnlocked" to hintUnlocked,
        "verifiedByUid" to verifiedByUid,
        "aiFeedback" to aiFeedback.take(300),
        "kind" to kind,
        "sourceId" to sourceId.take(80),
        "verifyLabel" to verifyLabel.take(60),
        "hintLevel" to hintLevel.coerceIn(0L, 3L),
        "teamUids" to teamUids.take(20),
        "aasKind" to aasKind.take(10),
        "aasOptions" to aasOptions.take(4).map { it.take(80) },
        "aasAnswer" to aasAnswer.take(80),
        "aasRiddleHi" to aasRiddleHi.take(400),
        "aasRiddleEn" to aasRiddleEn.take(400),
        "aasOptionKinds" to aasOptionKinds.take(4),
        "aasShowShape" to aasShowShape,
    )
}

/** Hunt version whose place stops are checked in by the server (firestore.rules: `v` ≥ 2). */
const val SERVER_CHECKIN_VERSION = 2L

/** `aiFeedback` of a stop solved from home (Aas Pass): no photo, no stamp. */
const val AAS_PASS_DONE = "aas_pass"

fun HuntSpot.withAasPass(stage: AasPassStage): HuntSpot = copy(
    aasKind = stage.kind.name, aasOptions = stage.options, aasAnswer = stage.answer,
    aasRiddleHi = stage.riddleHi, aasRiddleEn = stage.riddleEn,
    aasOptionKinds = stage.optionKinds, aasShowShape = stage.showShape,
)

@Keep
@IgnoreExtraProperties
data class Hunt(
    @DocumentId val id: String = "",
    val creatorUid: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val mode: String = "SOLO",
    val localityName: String = "",
    val joinCode: String = "",
    val openToJoin: Boolean = false,
    val status: String = "ACTIVE",
    val totalDistanceKm: Double = 2.5,
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
    val spotCount: Long = 4L,
    val completedSpots: Long = 0L,
    val totalPointsEarned: Long = 0L,
    val dailyDate: String = "",
    val schoolSubject: String = "",
    val spots: List<HuntSpot> = emptyList(),
    /** False for Ghar Mode rounds past the daily cap: played for fun, no points. */
    val scored: Boolean = true,
    /** FRIEND hunts: the creator's display name ("Shiv made this for you"). */
    val fromName: String = "",
    /** Each member's route: uid → "LOCATION" | "AAS_PASS". Chosen once; missing = Location. */
    val routes: Map<String, String> = emptyMap(),
    /** EASY…EXPAND for Solo/Team hunts (sets each place's points); "" for older hunts. */
    val difficulty: String = "",
    /** End of this hunt's game time; Firestore's TTL policy deletes the hunt after it. */
    val expiresAt: Timestamp? = null,
    /** 2 = place stops are checked in by our server (serverChecks); 1 = made by an older app. */
    val v: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val engineDifficulty: Difficulty? get() = Difficulty.entries.firstOrNull { it.name == difficulty }
    fun routeOf(uid: String): HuntRoute = HuntRoute.fromWire(routes[uid])
    fun hasRouteFor(uid: String): Boolean = uid in routes
    val isHome: Boolean get() = mode == "HOME"
    val isFriend: Boolean get() = mode == "FRIEND"

    fun toCreateMap(): Map<String, Any> = mapOf(
        "creatorUid" to creatorUid,
        "memberUids" to memberUids,
        "title" to title.take(100),
        "mode" to mode,
        "localityName" to localityName.take(100),
        "joinCode" to joinCode.take(12),
        "openToJoin" to openToJoin,
        "status" to status,
        "totalDistanceKm" to if (mode == "HOME") 0.0 else totalDistanceKm.coerceIn(0.5, 15.0),
        "startLat" to startLat.coerceIn(-90.0, 90.0),
        "startLng" to startLng.coerceIn(-180.0, 180.0),
        "spotCount" to spotCount.coerceIn(1L, 10L),
        "completedSpots" to completedSpots.coerceIn(0L, spotCount.coerceIn(1L, 10L)),
        "totalPointsEarned" to totalPointsEarned.coerceAtLeast(0L),
        "dailyDate" to dailyDate.take(20),
        "schoolSubject" to schoolSubject.take(80),
        "spots" to spots.map { it.toMap() },
        "scored" to scored,
        "fromName" to fromName.take(40),
        "routes" to routes,
        "difficulty" to difficulty,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
        // New hunts: place check-ins go through the server (owner, 2 Dec 2026).
        "v" to SERVER_CHECKIN_VERSION,
    ) + (expiresAt?.let { mapOf("expiresAt" to it) } ?: emptyMap())

    val expiresAtMillis: Long? get() = expiresAt?.toDate()?.time

    /** A real place on the Location route in this hunt is checked in by our server. */
    fun serverChecksPlaces(): Boolean = v >= SERVER_CHECKIN_VERSION

    /** Game time is over: read-only, can't be joined (owner, 30 Nov 2026). */
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        com.gullyhunt.app.core.HuntTtl.isExpired(expiresAtMillis, nowMillis)
}

data class PhotoVerificationResult(
    val verified: Boolean,
    val confidence: Int,
    val feedbackEn: String,
    val feedbackHi: String
)
