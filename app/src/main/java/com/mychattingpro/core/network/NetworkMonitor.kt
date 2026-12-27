package com.mychattingpro.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

enum class ActiveNetworkTransport {
    NONE, WIFI, CELLULAR, ETHERNET, OTHER
}

class NetworkMonitor(context: Context) {

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val generationCounter = AtomicLong(0L)
    @Volatile
    private var lastActiveNetworkHandle: Long? = runCatching { cm.activeNetwork?.networkHandle }.getOrNull()
    @Volatile
    private var lastTransport: ActiveNetworkTransport = detectActiveTransport()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    /**
     * Increments whenever the underlying active network changes (e.g. Wi-Fi <-> Mobile Data,
     * reconnect after drop, or transport handoff) even if [isOnline] stayed true throughout.
     */
    private val _networkGeneration = MutableStateFlow(0L)
    val networkGeneration: StateFlow<Long> = _networkGeneration.asStateFlow()

    private val _activeTransport = MutableStateFlow(lastTransport)
    val activeTransport: StateFlow<ActiveNetworkTransport> = _activeTransport.asStateFlow()

    private val _isMeteredOrConstrained = MutableStateFlow(checkIsConstrained())
    val isMeteredOrConstrained: StateFlow<Boolean> = _isMeteredOrConstrained.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshNetworkState(triggerGeneration = true)
        }

        override fun onLost(network: Network) {
            refreshNetworkState(triggerGeneration = true)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val active = runCatching { cm.activeNetwork }.getOrNull()
            val isActive = active == null || active == network
            if (isActive) {
                val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val transport = transportFromCapabilities(networkCapabilities)
                val handle = runCatching { network.networkHandle }.getOrNull()
                val handoffOccurred = (handle != null && lastActiveNetworkHandle != null && handle != lastActiveNetworkHandle) ||
                    (transport != ActiveNetworkTransport.NONE && lastTransport != ActiveNetworkTransport.NONE && transport != lastTransport)

                lastActiveNetworkHandle = handle ?: lastActiveNetworkHandle
                lastTransport = transport
                _activeTransport.value = transport
                _isOnline.value = hasInternet
                _isMeteredOrConstrained.value = isCapabilitiesConstrained(networkCapabilities, transport)
                if (handoffOccurred && hasInternet) {
                    _networkGeneration.value = generationCounter.incrementAndGet()
                }
            } else {
                refreshNetworkState(triggerGeneration = false)
            }
        }
    }

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        }
    }

    private fun refreshNetworkState(triggerGeneration: Boolean) {
        val online = checkCurrentConnectivity()
        val active = runCatching { cm.activeNetwork }.getOrNull()
        val handle = runCatching { active?.networkHandle }.getOrNull()
        val transport = detectActiveTransport()
        val constrained = checkIsConstrained()

        val wasOnline = _isOnline.value
        val changedHandleOrTransport = handle != lastActiveNetworkHandle || transport != lastTransport

        lastActiveNetworkHandle = handle
        lastTransport = transport

        _isOnline.value = online
        _activeTransport.value = transport
        _isMeteredOrConstrained.value = constrained

        if ((triggerGeneration && online && (changedHandleOrTransport || !wasOnline)) ||
            (online && !wasOnline)
        ) {
            _networkGeneration.value = generationCounter.incrementAndGet()
        }
    }

    private fun checkCurrentConnectivity(): Boolean {
        val active = runCatching { cm.activeNetwork }.getOrNull() ?: return false
        val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull() ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun detectActiveTransport(): ActiveNetworkTransport {
        val active = runCatching { cm.activeNetwork }.getOrNull() ?: return ActiveNetworkTransport.NONE
        val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull() ?: return ActiveNetworkTransport.NONE
        return transportFromCapabilities(caps)
    }

    private fun transportFromCapabilities(caps: NetworkCapabilities): ActiveNetworkTransport = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ActiveNetworkTransport.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ActiveNetworkTransport.CELLULAR
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ActiveNetworkTransport.ETHERNET
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> ActiveNetworkTransport.OTHER
        else -> ActiveNetworkTransport.NONE
    }

    private fun checkIsConstrained(): Boolean {
        val active = runCatching { cm.activeNetwork }.getOrNull() ?: return true
        val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull() ?: return true
        val transport = transportFromCapabilities(caps)
        return isCapabilitiesConstrained(caps, transport)
    }

    private fun isCapabilitiesConstrained(
        caps: NetworkCapabilities,
        transport: ActiveNetworkTransport
    ): Boolean {
        if (transport == ActiveNetworkTransport.CELLULAR) return true
        val notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        if (!notMetered) return true
        val downKbps = runCatching { caps.linkDownstreamBandwidthKbps }.getOrDefault(0)
        val upKbps = runCatching { caps.linkUpstreamBandwidthKbps }.getOrDefault(0)
        return (downKbps in 1..2000) || (upKbps in 1..800)
    }
}

