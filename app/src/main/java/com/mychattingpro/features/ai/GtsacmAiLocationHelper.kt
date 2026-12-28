package com.mychattingpro.features.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class AiDeviceLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val addressLabel: String? = null
)

/**
 * Lightweight, zero-dependency device location helper for GTSACM AI.
 * - Uses only Android's built-in LocationManager & Geocoder (no Play Services or Maps API key needed).
 * - Never requests background location; only runs when the user sends a Maps/location query with permission granted.
 * - Returns quickly (uses fresh cached location or waits at most ~2.5s for a single fix) so AI replies never hang.
 */
object GtsacmAiLocationHelper {
    private const val FRESH_MAX_AGE_MS = 5 * 60 * 1000L
    private const val SINGLE_FIX_TIMEOUT_MS = 1_200L

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getBestLocationOrNull(context: Context): AiDeviceLocation? {
        if (!hasLocationPermission(context)) return null
        val appContext = context.applicationContext
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val cached = getBestLastKnownLocation(lm)
        val now = System.currentTimeMillis()
        val chosenLocation = if (cached != null && now - cached.time in 0..FRESH_MAX_AGE_MS) {
            cached
        } else {
            val fresh = withTimeoutOrNull(SINGLE_FIX_TIMEOUT_MS) {
                requestSingleFix(appContext, lm)
            }
            fresh ?: cached
        } ?: return null

        val addressLabel = withTimeoutOrNull(900L) {
            withContext(Dispatchers.IO) {
                resolveAddressLabel(appContext, chosenLocation.latitude, chosenLocation.longitude)
            }
        }

        return AiDeviceLocation(
            latitude = chosenLocation.latitude,
            longitude = chosenLocation.longitude,
            accuracyMeters = if (chosenLocation.hasAccuracy()) chosenLocation.accuracy else null,
            addressLabel = addressLabel
        )
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(lm: LocationManager): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null) {
                best = loc
                continue
            }
            val timeDelta = loc.time - best.time
            val isSignificantlyNewer = timeDelta > 2 * 60 * 1000L
            val isSignificantlyOlder = timeDelta < -2 * 60 * 1000L
            val isMoreAccurate = loc.hasAccuracy() && (!best.hasAccuracy() || loc.accuracy < best.accuracy)
            if (isSignificantlyNewer || (!isSignificantlyOlder && isMoreAccurate)) {
                best = loc
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(appContext: Context, lm: LocationManager): Location? =
        suspendCancellableCoroutine { cont ->
            val enabledProvider = when {
                runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.GPS_PROVIDER
                else -> null
            }
            if (enabledProvider == null) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancellation = android.os.CancellationSignal()
                cont.invokeOnCancellation { cancellation.cancel() }
                val started = runCatching {
                    lm.getCurrentLocation(
                        enabledProvider,
                        cancellation,
                        ContextCompat.getMainExecutor(appContext)
                    ) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.isSuccess
                if (!started && cont.isActive) {
                    cont.resume(null)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { lm.removeUpdates(this) }
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cont.invokeOnCancellation {
                    runCatching { lm.removeUpdates(listener) }
                }
                val started = runCatching {
                    lm.requestSingleUpdate(enabledProvider, listener, Looper.getMainLooper())
                }.isSuccess
                if (!started && cont.isActive) {
                    cont.resume(null)
                }
            }
        }

    private fun resolveAddressLabel(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val list: List<Address> = geocoder.getFromLocation(lat, lon, 1).orEmpty()
            val addr = list.firstOrNull() ?: return@runCatching null
            listOfNotNull(
                addr.featureName?.takeIf { it.isNotBlank() && !it.matches(Regex("^\\d+$")) },
                addr.subLocality?.takeIf { it.isNotBlank() },
                addr.locality?.takeIf { it.isNotBlank() },
                addr.subAdminArea?.takeIf { it.isNotBlank() && it != addr.locality },
                addr.adminArea?.takeIf { it.isNotBlank() },
                addr.countryName?.takeIf { it.isNotBlank() }
            ).distinct().take(4).joinToString(", ").ifBlank {
                addr.getAddressLine(0)?.trim()?.take(160)
            }
        }.getOrNull()
    }
}
