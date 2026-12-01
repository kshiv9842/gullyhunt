package com.gullyhunt.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class ExplorerLocation(
    val latitude: Double,
    val longitude: Double,
    val localityName: String,
    val fromGps: Boolean,
    /** GPS accuracy radius in meters; null when unknown (e.g. a debug preset). */
    val accuracyMeters: Double? = null,
    /** From reverse geocoding; used for area leaderboards and feed (never exact location). */
    val district: String = "",
    val state: String = "",
    /** The fix came from a fake-GPS (mock location) app: places can't be checked in. */
    val isMock: Boolean = false,
) {
    val isKnown: Boolean get() = latitude.isFinite() && longitude.isFinite()

    companion object {
        /** No fix yet. The engine refuses to build a hunt from this (reason NO_LOCATION). */
        val UNKNOWN = ExplorerLocation(Double.NaN, Double.NaN, "", fromGps = false)
    }
}

object LocationHelper {
    private const val TAG = "LocationHelper"

    /**
     * Debug builds only (desk testing without walking). Release builds must play at the
     * player's real GPS location: hunts in another city would skip every safety check.
     */
    val debugPresetLocalities: List<ExplorerLocation>
        get() = if (BuildConfig.DEBUG) presets else emptyList()

    private val presets = listOf(
        ExplorerLocation(28.6506, 77.2303, "Chandni Chowk, Old Delhi", false, district = "Central Delhi", state = "Delhi"),
        ExplorerLocation(26.9239, 75.8267, "Johari Bazaar, Jaipur", false, district = "Jaipur", state = "Rajasthan"),
        ExplorerLocation(13.0338, 80.2687, "Mylapore, Chennai", false, district = "Chennai", state = "Tamil Nadu"),
        ExplorerLocation(18.5089, 73.6815, "Paud Village, Pune", false, district = "Pune", state = "Maharashtra"),
        ExplorerLocation(25.3109, 83.0104, "Dashashwamedh Mohalla, Varanasi", false, district = "Varanasi", state = "Uttar Pradesh")
    )

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(context: Context): ExplorerLocation? {
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val cts = CancellationTokenSource()
            val location = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
                ?: client.lastLocation.await()

            if (location != null) {
                val place = reverseGeocode(context, location.latitude, location.longitude)
                ExplorerLocation(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    localityName = place.label,
                    district = place.district,
                    state = place.state,
                    isMock = isMockFix(location),
                    fromGps = true,
                    accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else null,
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read GPS location: ${e.message}")
            null
        }
    }

    /** Live GPS fixes while a hunt screen is open (for the garam-thanda meter and geofence). */
    @SuppressLint("MissingPermission")
    fun locationUpdates(context: Context, intervalMs: Long = 4_000L): Flow<Location> = callbackFlow {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it) }
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            close(e)
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    /** Android's own "this came from a mock-location app" flag. */
    fun isMockFix(location: Location): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) location.isMock
        else @Suppress("DEPRECATION") location.isFromMockProvider

    private data class Place(val label: String, val district: String = "", val state: String = "")

    private suspend fun reverseGeocode(
        context: Context,
        lat: Double,
        lng: Double
    ): Place = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) {
                return@withContext Place(formatCoordinatesLabel(lat, lng))
            }
            val geocoder = Geocoder(context, Locale.getDefault())
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lng, 1) { addresses ->
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }

            if (address != null) {
                val sub = address.subLocality ?: address.thoroughfare
                val city = address.locality ?: address.subAdminArea ?: address.adminArea
                val parts = listOfNotNull(sub, city).filter { it.isNotBlank() }
                Place(
                    label = if (parts.isNotEmpty()) parts.joinToString(", ") else formatCoordinatesLabel(lat, lng),
                    district = (address.subAdminArea ?: address.locality).orEmpty(),
                    state = address.adminArea.orEmpty(),
                )
            } else {
                Place(formatCoordinatesLabel(lat, lng))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Geocoder failed: ${e.message}")
            Place(formatCoordinatesLabel(lat, lng))
        }
    }

    private fun formatCoordinatesLabel(lat: Double, lng: Double): String {
        return String.format(Locale.US, "Locality (%.3f, %.3f)", lat, lng)
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
        val earthRadiusMeters = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (earthRadiusMeters * c).roundToInt()
    }
}
