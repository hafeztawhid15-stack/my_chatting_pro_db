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
    private const val SINGLE_FIX_TIMEOUT_MS = 4_500L
    private const val GEOCODER_TIMEOUT_MS = 2_000L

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

        val addressLabel = withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
            resolveAddressLabel(appContext, chosenLocation.latitude, chosenLocation.longitude)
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
            val enabledProviders = buildList {
                if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
                if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
            }
            if (enabledProviders.isEmpty()) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signals = mutableListOf<android.os.CancellationSignal>()
                val remaining = java.util.concurrent.atomic.AtomicInteger(enabledProviders.size)
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                cont.invokeOnCancellation {
                    signals.forEach { runCatching { it.cancel() } }
                }
                for (provider in enabledProviders) {
                    val signal = android.os.CancellationSignal()
                    signals.add(signal)
                    val started = runCatching {
                        lm.getCurrentLocation(
                            provider,
                            signal,
                            ContextCompat.getMainExecutor(appContext)
                        ) { loc ->
                            if (loc != null && settled.compareAndSet(false, true)) {
                                signals.forEach { if (it !== signal) runCatching { it.cancel() } }
                                if (cont.isActive) cont.resume(loc)
                            } else if (remaining.decrementAndGet() <= 0 && settled.compareAndSet(false, true)) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    }.isSuccess
                    if (!started && remaining.decrementAndGet() <= 0 && settled.compareAndSet(false, true)) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            } else {
                val listeners = mutableListOf<LocationListener>()
                val settled = java.util.concurrent.atomic.AtomicBoolean(false)
                val cleanup = {
                    listeners.forEach { runCatching { lm.removeUpdates(it) } }
                }
                cont.invokeOnCancellation { cleanup() }
                var startedCount = 0
                for (provider in enabledProviders) {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            if (settled.compareAndSet(false, true)) {
                                cleanup()
                                if (cont.isActive) cont.resume(location)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    }
                    listeners.add(listener)
                    val started = runCatching {
                        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    }.isSuccess
                    if (started) startedCount++
                }
                if (startedCount == 0 && settled.compareAndSet(false, true) && cont.isActive) {
                    cont.resume(null)
                }
            }
        }

    private fun formatAddress(addr: Address): String? {
        return listOfNotNull(
            addr.featureName?.takeIf { it.isNotBlank() && !it.matches(Regex("^\\d+$")) },
            addr.subLocality?.takeIf { it.isNotBlank() },
            addr.locality?.takeIf { it.isNotBlank() },
            addr.subAdminArea?.takeIf { it.isNotBlank() && it != addr.locality },
            addr.adminArea?.takeIf { it.isNotBlank() },
            addr.countryName?.takeIf { it.isNotBlank() }
        ).distinct().take(4).joinToString(", ").ifBlank {
            addr.getAddressLine(0)?.trim()?.take(160)
        }
    }

    private suspend fun resolveAddressLabel(context: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                val started = runCatching {
                    val geocoder = Geocoder(context, Locale.getDefault())
                    geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            val label = addresses.firstOrNull()?.let(::formatAddress)
                            if (cont.isActive) cont.resume(label)
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }.isSuccess
                if (!started && cont.isActive) cont.resume(null)
            }
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val geocoder = Geocoder(context, Locale.getDefault())
                    @Suppress("DEPRECATION")
                    val list: List<Address> = geocoder.getFromLocation(lat, lon, 1).orEmpty()
                    list.firstOrNull()?.let(::formatAddress)
                }.getOrNull()
            }
        }
    }
}
