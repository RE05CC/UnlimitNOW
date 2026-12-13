package com.opencloudgaming.opennow

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal fun NetworkCapabilities?.networkKind(): AndroidNetworkKind = when {
    this == null -> AndroidNetworkKind.None
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> AndroidNetworkKind.Wifi
    hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> AndroidNetworkKind.Cellular
    hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> AndroidNetworkKind.Ethernet
    else -> AndroidNetworkKind.Other
}

internal data class StreamRoute(
    val kind: AndroidNetworkKind = AndroidNetworkKind.Unknown,
    val validated: Boolean? = null,
    val metered: Boolean? = null,
) {
    // Unknown is the fallback on devices where observation is unavailable.
    val waitBeforeRetry get() = kind == AndroidNetworkKind.None || validated == false
    val useWifiLock get() = kind == AndroidNetworkKind.Wifi ||
        (kind == AndroidNetworkKind.Unknown && validated == null)
}

/** Main-thread only. Old default networks can be lost after the replacement is available. */
internal class StreamRouteTracker<T : Any> {
    private var current: T? = null
    private val state = MutableStateFlow(StreamRoute())
    val route: StreamRoute get() = state.value

    fun available(network: T, initial: StreamRoute = StreamRoute(validated = false)): Boolean {
        if (network == current) return false
        current = network
        state.value = initial
        return true
    }

    fun capabilities(network: T, value: StreamRoute): Boolean {
        if (network != current || value == route) return false
        state.value = value
        return true
    }

    fun lost(network: T): Boolean {
        if (network != current) return false
        offline()
        return true
    }

    fun offline() {
        current = null
        state.value = StreamRoute(AndroidNetworkKind.None, validated = false)
    }

    fun reset() {
        current = null
        state.value = StreamRoute()
    }

    // Validation can be missing on a working network with a filtered
    // connectivity probe. Never let Android validation block retries forever.
    suspend fun awaitReady(timeoutMs: Long): Boolean =
        !route.waitBeforeRetry || withTimeoutOrNull(timeoutMs) {
            state.first { !it.waitBeforeRetry }
        } != null
}

/** Observe only the system default. Never request, bind, ping or select an interface. */
internal class StreamRouteMonitor(
    context: Context,
    private val changed: (StreamRoute) -> Unit,
) {
    private val service = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val tracker = StreamRouteTracker<Network>()
    val waitingForNetwork get() = tracker.route.waitBeforeRetry

    fun start() {
        if (callback != null) return
        val manager = service ?: return changed(StreamRoute())
        val observer = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post {
                    if (callback !== this) return@post
                    // API 26+ guarantees a subsequent capabilities callback.
                    // On older Android versions query only once off this callback.
                    val initial = if (Build.VERSION.SDK_INT < 26) {
                        runCatching { manager.getNetworkCapabilities(network)?.route() }.getOrNull()
                            ?: StreamRoute()
                    } else StreamRoute(validated = false)
                    if (tracker.available(network, initial)) changed(tracker.route)
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val next = capabilities.route()
                main.post {
                    if (callback === this && tracker.capabilities(network, next)) changed(tracker.route)
                }
            }

            override fun onLost(network: Network) {
                main.post {
                    if (callback === this && tracker.lost(network)) changed(tracker.route)
                }
            }
        }
        callback = observer
        runCatching {
            manager.registerDefaultNetworkCallback(observer)
            val network = manager.activeNetwork
            if (network == null) tracker.offline()
            else tracker.available(network, manager.getNetworkCapabilities(network)?.route() ?: StreamRoute())
        }.onFailure {
            stop()
        }
        changed(tracker.route)
    }

    suspend fun awaitReady() = tracker.awaitReady(10_000L)

    fun stop() {
        val previous = callback
        callback = null
        if (previous != null) runCatching { service?.unregisterNetworkCallback(previous) }
        tracker.reset()
    }

    private fun NetworkCapabilities.route() = StreamRoute(
        kind = networkKind(),
        validated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        metered = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
    )
}
