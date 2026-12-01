package com.gullyhunt.app.data.repository

import android.content.Context
import android.util.Log
import com.gullyhunt.engine.LatLng
import com.gullyhunt.engine.Spot
import com.gullyhunt.engine.haversine
import com.gullyhunt.spots.AreaData
import com.gullyhunt.spots.MapplsConvert
import com.gullyhunt.spots.OsmConfig
import com.gullyhunt.spots.OsmConvert
import com.gullyhunt.spots.OsmQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Real spots and hazards around the player.
 *
 * Spots: Google Places (New) when GOOGLE_MAPS_API_KEY is set, OpenStreetMap, and Mappls
 * (debug builds with OAuth credentials). Hazards (highways, railways, water) only exist in OSM.
 *
 * All sources run in parallel. Public Overpass servers are often down, so OSM is time-boxed
 * ([OSM_BUDGET_MS]) and never blocks a hunt; hazards are cached on the phone for
 * [OsmConfig.hazardCacheDays] days because roads and rivers rarely change.
 */
class SpotRepository(
    context: Context,
    private val http: OkHttpClient = defaultClient(),
    private val mappls: MapplsClient = MapplsClient(http),
    private val google: GooglePlacesClient = GooglePlacesClient(context.applicationContext, http),
    /** Our server (its shared OSM cache answers before the public Overpass servers). */
    private val gatewayUrl: String = com.gullyhunt.app.BuildConfig.AI_GATEWAY_URL,
) {
    private class Cached(val center: LatLng, val at: Long, val data: AreaData, val radius: Int)

    @Volatile private var cache: Cached? = null
    /** Public Overpass servers are often down; after a failure skip them for a while. */
    @Volatile private var overpassDownUntil = 0L
    private val overpassDown: Boolean get() = System.currentTimeMillis() < overpassDownUntil
    private fun markOverpassDown() { overpassDownUntil = System.currentTimeMillis() + OVERPASS_COOLDOWN_MS }
    private val hazardDir = File(context.applicationContext.filesDir, "hazards")
    private val spotDir = File(context.applicationContext.filesDir, "osm_spots")

    /**
     * Places + hazards around `center`. `enoughSpots` = how many places make a good hunt (about
     * 2 × the stops): once Google / Mappls / saved OSM give that many, a slow public Overpass is
     * waited for only [OSM_SHORT_WAIT_MS] (it keeps running in the background and is saved for
     * next time). Hazards (safety) are always loaded: phone cache first, then Overpass.
     */
    suspend fun fetchArea(center: LatLng, radiusMeters: Int = OsmConfig.defaultRadiusMeters, enoughSpots: Int = 0): Result<AreaData> =
        withContext(Dispatchers.IO) {
            try {
                OsmQuery.validate(center, radiusMeters)
                cache?.let {
                    // Without hazard data, reuse only briefly (then try the hazards again), so a
                    // down Overpass doesn't make every screen hit the paid Places API again.
                    val maxAge = if (it.data.hazardsChecked) CACHE_MS else HAZARDLESS_CACHE_MS
                    val fresh = System.currentTimeMillis() - it.at < maxAge
                    if (fresh && it.radius >= radiusMeters && haversine(it.center, center) <= CACHE_REUSE_METERS) {
                        Log.i(TAG, "area: from memory")
                        return@withContext Result.success(it.data)
                    }
                }
                val started = System.currentTimeMillis()
                fun ms() = System.currentTimeMillis() - started
                coroutineScope {
                    val googleJob = async { if (google.enabled) google.fetchSpots(center) else emptyList() }
                    val mapplsJob = async { if (mappls.enabled) mappls.fetchSpots(center) else emptyList() }
                    val hazardsJob = async { loadHazards(center, radiusMeters + OsmConfig.hazardExtraMeters) }

                    // OSM places: saved for this area (≤ 7 days) = now (refreshed in the background);
                    // otherwise a live Overpass call that runs on its own scope, so a slow public
                    // server never holds the hunt longer than needed, and its answer is still saved.
                    val saved = savedSpots(center, radiusMeters)
                    if (saved != null && !overpassDown) refreshSpotsLater(center, radiusMeters)
                    val live = if (saved == null && !overpassDown) liveSpots(center, radiusMeters) else null

                    val google = googleJob.await()
                    val mapplsSpots = mapplsJob.await()
                    val googleMs = ms()
                    var osmElements = saved?.let { runCatchingIo { OsmConvert.parseElements(it) } }
                    if (live != null) {
                        val others = google.size + mapplsSpots.size
                        val wait = if (enoughSpots > 0 && others >= enoughSpots) OSM_SHORT_WAIT_MS else OSM_LONG_WAIT_MS
                        val json = withTimeoutOrNull((wait - ms()).coerceAtLeast(0L)) { live.await() }
                        if (json == null && !live.isCompleted) Log.i(TAG, "area: Overpass slow, continuing without it (saved when it answers)")
                        osmElements = (json ?: readSpots(center, radiusMeters))?.let { runCatchingIo { OsmConvert.parseElements(it) } }
                    } else if (saved == null) {
                        osmElements = readSpots(center, radiusMeters)?.let { runCatchingIo { OsmConvert.parseElements(it) } }
                    }
                    // Nothing at all and still early: one more Overpass try even in its cooldown.
                    if (osmElements == null && google.isEmpty() && mapplsSpots.isEmpty() && ms() < SECOND_TRY_BEFORE_MS) {
                        osmElements = withTimeoutOrNull(OSM_LONG_WAIT_MS - ms()) {
                            runCatchingIo { runOverpass(spotsQuery(center, radiusMeters)) }
                        }?.also { saveSpots(center, radiusMeters, it) }?.let { runCatchingIo { OsmConvert.parseElements(it) } }
                    }
                    val osmMs = ms()
                    val osmSpots: List<Spot> = OsmConvert.dedupe(osmElements.orEmpty().mapNotNull(OsmConvert::toSpot))
                    var spots = MapplsConvert.merge(osmSpots, mapplsSpots)
                    spots = MapplsConvert.merge(spots, google)
                    val hazardJson = hazardsJob.await()
                    val hazards = hazardJson?.let { runCatchingIo { OsmConvert.parseElements(it).flatMap(OsmConvert::toHazards) } }

                    if (spots.isEmpty() && osmElements == null) {
                        // Last good area nearby (same day) beats an empty screen.
                        cache?.takeIf { c ->
                            System.currentTimeMillis() - c.at < STALE_OK_MS && haversine(c.center, center) <= STALE_REUSE_METERS
                        }?.let { c ->
                            Log.w(TAG, "fetchArea: all sources failed, using the last area")
                            return@coroutineScope Result.success(c.data)
                        }
                        throw IOException("No spot source answered")
                    }
                    val area = AreaData(spots, hazards.orEmpty(), osmElements?.size ?: 0, hazardsChecked = hazards != null)
                    Log.i(
                        TAG,
                        "area: osm=${osmSpots.size} total=${spots.size} hazards=${hazards?.size ?: "none"} " +
                            "timing google+mappls=${googleMs}ms osm=${osmMs}ms all=${ms()}ms",
                    )
                    cache = Cached(center, System.currentTimeMillis(), area, radiusMeters)
                    Result.success(area)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "fetchArea failed: ${e.message}")
                Result.failure(e)
            }
        }

    /**
     * A live Overpass call for this area on the background scope (not cancelled with the hunt):
     * whatever it brings is saved on the phone for the next hunt. Null answer = failed.
     */
    private fun liveSpots(center: LatLng, radius: Int) = background.async {
        val json = withTimeoutOrNull(OSM_BUDGET_MS) { runCatchingIo { runOverpass(spotsQuery(center, radius)) } }
        if (json == null) markOverpassDown() else saveSpots(center, radius, json)
        json
    }

    /**
     * Warms only the free sources for this area (OSM places + hazards, saved on the phone), e.g.
     * when the app gets a GPS fix, so a hunt here later starts fast. Never calls paid Google
     * Places. At most one warm-up at a time.
     */
    fun warmFreeSources(center: LatLng, radius: Int = OsmConfig.defaultRadiusMeters) {
        if (warming || overpassDown) return
        warming = true
        background.launch {
            try {
                if (savedSpots(center, radius) == null) liveSpots(center, radius).await()
                loadHazards(center, radius + OsmConfig.hazardExtraMeters)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "warm-up failed: ${e.message}")
            } finally {
                warming = false
            }
        }
    }
    @Volatile private var warming = false

    /**
     * Well-known places around a town or neighbourhood (friend quiz). Wikipedia's "articles
     * near here" first (answers in about a second); the busy public Overpass servers only if
     * Wikipedia has too few. Both are saved on the phone for 7 days per ~1 km cell.
     */
    suspend fun fetchFamous(center: LatLng, area: String): Result<List<com.gullyhunt.play.FamousPlace>> = withContext(Dispatchers.IO) {
        runCatching {
            val cell = String.format(Locale.ROOT, "%.2f_%.2f", center.lat, center.lng)
            val wikiJson = cached("famous_wiki_v2_$cell.json") {
                withTimeoutOrNull(15_000L) { runCatchingIo { httpGet(com.gullyhunt.play.WikiFamous.url(center)) } }
            }
            val wiki = wikiJson?.let { runCatchingIo { com.gullyhunt.play.WikiFamous.fromJson(it, area) } }.orEmpty()
            if (wiki.size >= com.gullyhunt.play.FriendQuizRules.minQuestions) return@runCatching wiki
            val osmJson = cached("famous_v2_$cell.json") {
                withTimeoutOrNull(FAMOUS_BUDGET_MS) { runCatchingIo { runOverpass(com.gullyhunt.play.OsmFamous.query(center)) } }
            }
            val osm = osmJson?.let { runCatchingIo { com.gullyhunt.play.OsmFamous.fromElements(OsmConvert.parseElements(it)) } }.orEmpty()
            if (wiki.isEmpty() && osm.isEmpty() && wikiJson == null && osmJson == null) throw IOException("No famous places source answered")
            (wiki + osm).sortedByDescending { it.fame }.distinctBy { it.name.lowercase() }
        }
    }

    /**
     * The picked famous places with their Wikipedia introduction as [FamousPlace.facts], so the
     * AI writes riddles from real facts. Places without facts are returned unchanged (never fails).
     */
    suspend fun withFacts(places: List<com.gullyhunt.play.FamousPlace>): List<com.gullyhunt.play.FamousPlace> = withContext(Dispatchers.IO) {
        val ids = places.mapNotNull { com.gullyhunt.play.WikiFacts.pageId(it) }
        if (ids.isEmpty()) return@withContext places
        val json = withTimeoutOrNull(8_000L) { runCatchingIo { httpGet(com.gullyhunt.play.WikiFacts.url(ids)) } }
        val facts = json?.let { runCatchingIo { com.gullyhunt.play.WikiFacts.fromJson(it) } }.orEmpty()
        com.gullyhunt.play.WikiFacts.withFacts(places, facts)
    }

    /** A saved answer (≤ 7 days) or a fresh one, saved only when it isn't empty. */
    private suspend fun cached(name: String, fetch: suspend () -> String?): String? {
        val f = File(spotDir, name)
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < SPOT_FILE_MAX_AGE_MS) {
            runCatching { f.readText() }.getOrNull()?.let { return it }
        }
        val fresh = fetch()
        if (fresh != null && fresh.length > 50) runCatching { spotDir.mkdirs(); f.writeText(fresh) }
        return fresh ?: if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    private suspend fun httpGet(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", OsmConfig.userAgent).get().build()
        http.newCall(request).await().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            return res.body?.string() ?: throw IOException("empty body")
        }
    }

    /** OSM places for this ~1 km cell and radius (public map data; never Google's). */
    private fun spotsFile(center: LatLng, radius: Int) =
        File(spotDir, String.format(Locale.ROOT, "sp_%.2f_%.2f_%d.json", center.lat, center.lng, radius))

    private fun saveSpots(center: LatLng, radius: Int, json: String) {
        runCatching { spotDir.mkdirs(); spotsFile(center, radius).writeText(json) }
    }

    /** Saved places for this cell and radius if not older than [SPOT_FILE_MAX_AGE_MS]. */
    private fun savedSpots(center: LatLng, radius: Int): String? {
        val f = spotsFile(center, radius)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > SPOT_FILE_MAX_AGE_MS) return null
        return runCatching { f.readText() }.getOrNull()?.takeIf { it.length > 50 }
    }

    private val background = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    @Volatile private var refreshing = false

    /** Fetches this area again (at most one at a time) and saves it for the next hunt. */
    private fun refreshSpotsLater(center: LatLng, radius: Int) {
        val f = spotsFile(center, radius)
        // Fresh enough already (under a day): no need to ask the busy public server again.
        if (System.currentTimeMillis() - f.lastModified() < SPOT_REFRESH_AFTER_MS || refreshing) return
        refreshing = true
        background.launch {
            try {
                withTimeoutOrNull(OSM_BUDGET_MS) { runCatchingIo { runOverpass(spotsQuery(center, radius)) } }
                    ?.let { saveSpots(center, radius, it) }
            } finally {
                refreshing = false
            }
        }
    }

    private fun readSpots(center: LatLng, radius: Int): String? {
        val f = spotsFile(center, radius)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > SPOT_FILE_MAX_AGE_MS) return null
        Log.w(TAG, "Overpass unavailable: using places saved on the phone")
        return runCatching { f.readText() }.getOrNull()
    }

    /** Hazard JSON from the phone cache (same ~1 km cell, < 30 days old) or Overpass. */
    private suspend fun loadHazards(center: LatLng, radius: Int): String? {
        val key = String.format(Locale.ROOT, "hz_%.2f_%.2f.json", center.lat, center.lng)
        val file = File(hazardDir, key)
        val maxAge = OsmConfig.hazardCacheDays * 86_400_000L
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < maxAge) {
            return runCatching { file.readText() }.getOrNull()
        }
        val json = if (overpassDown) null else {
            withTimeoutOrNull(OSM_BUDGET_MS) { runCatchingIo { runOverpass(hazardsQuery(center, radius)) } }
                .also { if (it == null) markOverpassDown() }
        }
        if (json != null) {
            runCatching {
                hazardDir.mkdirs()
                file.writeText(json)
            }
            return json
        }
        // Server down: an older cached copy is still far better than nothing.
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    private class HttpStatus(val code: Int) : IOException("Overpass HTTP $code")

    /**
     * One query; on 429/5xx/network errors or a hang (> [OVERPASS_TRY_MS]) moves to the next
     * server. The server that answered last time is tried first (remembered on the phone): the
     * public servers' health changes by the hour, and one hanging server must not use up the
     * whole budget before a working one is tried.
     */
    private suspend fun runOverpass(query: String): String {
        viaServer(query)?.let { return it }
        var last: Exception? = null
        val first = goodEndpoint
        for (attempt in 0..OsmConfig.retries) {
            if (attempt > 0) delay(OsmConfig.retryDelayMs)
            val index = (first + attempt) % OsmConfig.endpoints.size
            val endpoint = OsmConfig.endpoints[index]
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", OsmConfig.userAgent)
                    .post(FormBody.Builder().add("data", query).build())
                    .build()
                val body = withTimeoutOrNull(OVERPASS_TRY_MS) {
                    http.newCall(request).await().use { res ->
                        if (!res.isSuccessful) throw HttpStatus(res.code)
                        res.body?.string() ?: throw IOException("Overpass: empty body")
                    }
                }
                if (body == null) { last = IOException("Overpass: no answer in ${OVERPASS_TRY_MS / 1000} s"); continue }
                if (index != goodEndpoint) { goodEndpoint = index; prefs.edit().putInt(KEY_GOOD_ENDPOINT, index).apply() }
                return body
            } catch (e: HttpStatus) {
                last = e
                if (e.code !in RETRY_STATUS) throw e
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: IOException("Overpass failed")
    }

    /**
     * Queries for the shared server cache: the centre snapped to a ~1 km grid and the radius
     * grown to cover the snap, so nearby players ask the very same query (one cached answer
     * for all of them). The engine still filters by the player's real position.
     */
    private fun snap(c: LatLng) = LatLng(
        String.format(Locale.ROOT, "%.2f", c.lat).toDouble(),
        String.format(Locale.ROOT, "%.2f", c.lng).toDouble(),
    )
    private fun spotsQuery(c: LatLng, radius: Int) =
        OsmQuery.spots(snap(c), (radius + SNAP_EXTRA_M).coerceAtMost(OsmConfig.maxRadiusMeters))
    private fun hazardsQuery(c: LatLng, radius: Int) =
        OsmQuery.hazards(snap(c), (radius + SNAP_EXTRA_M).coerceAtMost(OsmConfig.maxRadiusMeters))

    /** Our server's shared OSM cache first (null = it couldn't answer). */
    private suspend fun viaServer(query: String): String? {
        if (gatewayUrl.isBlank()) return null
        val headers = runCatching { com.gullyhunt.app.core.GatewayAuth.headers() }.getOrNull() ?: return null
        val body = org.json.JSONObject().put("query", query).toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(gatewayUrl.trimEnd('/') + "/overpass").post(body)
            .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return withTimeoutOrNull(SERVER_TRY_MS) {
            runCatchingIo {
                http.newCall(request).await().use { res ->
                    if (!res.isSuccessful) throw IOException("OSM cache HTTP ${res.code}")
                    res.body?.string()?.takeIf { it.startsWith("{") }
                }
            }
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences("gullyhunt_overpass", Context.MODE_PRIVATE)
    /** Index in [OsmConfig.endpoints] of the server that answered last. */
    @Volatile private var goodEndpoint = prefs.getInt(KEY_GOOD_ENDPOINT, 0).coerceIn(0, OsmConfig.endpoints.lastIndex)

    /** Null on any non-cancellation failure (one source failing must not fail the hunt). */
    private inline fun <T> runCatchingIo(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "source failed: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "SpotRepository"
        const val CACHE_MS = 6 * 60 * 60 * 1000L
        const val CACHE_REUSE_METERS = 500.0
        const val HAZARDLESS_CACHE_MS = 30 * 60_000L
        /** When every source fails: a same-day area within 2 km is still shown. */
        const val STALE_OK_MS = 24 * 60 * 60 * 1000L
        const val STALE_REUSE_METERS = 2_000.0
        /** Longest a hunt waits for OpenStreetMap. */
        const val OSM_BUDGET_MS = 25_000L
        /** One Overpass server may take this long before the next one is tried. */
        const val OVERPASS_TRY_MS = 12_000L
        /** Our server tries the public servers itself (with a shared cache): give it longer. */
        const val SERVER_TRY_MS = 20_000L
        /** Covers snapping the centre to the ~1 km grid (half a cell diagonal and some). */
        const val SNAP_EXTRA_M = 800
        private const val KEY_GOOD_ENDPOINT = "good_endpoint"
        /** Waiting for a live Overpass when other sources already gave enough places. */
        const val OSM_SHORT_WAIT_MS = 8_000L
        /** … and when they didn't (OSM is then the main source). */
        const val OSM_LONG_WAIT_MS = 20_000L
        /** A second Overpass try only this early in the build. */
        const val SECOND_TRY_BEFORE_MS = 15_000L
        /** Saved places younger than this are used without asking Overpass again. */
        const val SPOT_REFRESH_AFTER_MS = 24 * 60 * 60 * 1000L
        /** After Overpass fails, hunts skip it (using cached hazards) for this long. */
        const val OVERPASS_COOLDOWN_MS = 10 * 60_000L
        /** 406 too: overpass-api.de answers it when overloaded. */
        val RETRY_STATUS = setOf(406, 429, 500, 502, 503, 504)
        const val SPOT_FILE_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
        /** A town's sights take longer on a busy public server than a village's places. */
        const val FAMOUS_BUDGET_MS = 40_000L

        fun defaultClient() = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(OsmConfig.timeoutSeconds + 5L, TimeUnit.SECONDS)
            .callTimeout(OsmConfig.timeoutSeconds + 10L, TimeUnit.SECONDS)
            .build()
    }
}
