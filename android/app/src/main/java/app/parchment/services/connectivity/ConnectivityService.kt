package app.parchment.services.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.parchment.lib.api.Reachability
import app.parchment.lib.connectivity.DefaultNetwork
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** `offline`: no usable network. `reconnecting`: a network, but the server isn't answering. */
enum class ConnectivityStatus { Online, Offline, Reconnecting }

/**
 * The web's lib/connectivity.ts: the one connectivity signal. The platform says whether a validated
 * network exists; requests to the selected server say whether it answers. While it doesn't, a probe
 * retries on a bounded backoff until any response arrives. Nothing else reads the platform's network APIs.
 */
class ConnectivityService(
    private val scope: CoroutineScope,
    private val probe: suspend () -> Boolean,
    pathAvailable: Boolean = true,
    private val log: (String) -> Unit = {},
    private val onFreshNetwork: () -> Unit = {},
) : Reachability {
    private val lock = Any()
    private var path = pathAvailable
    private var serverReachable = true
    private var probeJob: Job? = null
    private var probeAttempts = 0
    private val reconnectedListeners = CopyOnWriteArrayList<() -> Unit>()

    private val _status = MutableStateFlow(statusOf(path, serverReachable))
    val status: StateFlow<ConnectivityStatus> = _status.asStateFlow()

    override val isOffline: Boolean get() = _status.value != ConnectivityStatus.Online
    override val pathAvailable: Boolean get() = synchronized(lock) { path }

    /** Runs [listener] on each change from offline to online. Returns the handle that stops it. */
    fun onReconnected(listener: () -> Unit): () -> Unit {
        reconnectedListeners += listener
        return { reconnectedListeners -= listener }
    }

    /** From the platform's network callback. A network appearing says nothing about the server, so it checks. */
    fun setPathAvailable(available: Boolean) {
        synchronized(lock) {
            path = available
            if (!available) stopProbing()
        }
        publish()
        if (available) checkNow() else scheduleProbe()
    }

    override fun reportReachable() {
        synchronized(lock) {
            stopProbing()
            serverReachable = true
            path = true
        }
        publish()
    }

    override fun reportUnreachable() {
        synchronized(lock) {
            if (!serverReachable) return
            serverReachable = false
        }
        publish()
        scheduleProbe()
    }

    /** Probes now rather than on the backoff, when anything suggests the network is back. */
    fun checkNow() {
        if (!isOffline) return
        scope.launch {
            if (runProbe()) {
                reportReachable()
            } else {
                synchronized(lock) { stopProbing() }
                scheduleProbe()
            }
        }
    }

    private fun scheduleProbe() {
        synchronized(lock) {
            if (probeJob != null) return
            val wait = probeDelayMs(probeAttempts)
            probeJob = scope.launch {
                delay(wait)
                synchronized(lock) { probeJob = null }
                if (synchronized(lock) { path && serverReachable }) return@launch
                if (runProbe()) {
                    reportReachable()
                } else {
                    synchronized(lock) { probeAttempts += 1 }
                    scheduleProbe()
                }
            }
        }
    }

    private fun stopProbing() {
        probeJob?.cancel()
        probeJob = null
        probeAttempts = 0
    }

    private suspend fun runProbe(): Boolean = try {
        probe()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private fun publish() {
        val next = synchronized(lock) { statusOf(path, serverReachable) }
        val previous = _status.value
        if (next != previous) log("${previous.name.lowercase()} → ${next.name.lowercase()}")
        _status.value = next
        if (previous != ConnectivityStatus.Online && next == ConnectivityStatus.Online) {
            reconnectedListeners.forEach { it() }
        }
    }

    var unregister: () -> Unit = {}
        private set

    /** Applies a default-network change; a fresh network drops the old one's connections and checks the server at once. */
    fun networkChanged(change: DefaultNetwork.Change) {
        if (change.fresh) onFreshNetwork()
        if (change.fresh || change.usable != pathAvailable) setPathAvailable(change.usable)
    }

    /** Follows the default network, as validated, unblocked internet or nothing. App-lifetime; [unregister] undoes it. */
    fun register(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = DefaultNetwork<Network>()
        setPathAvailable(manager.getNetworkCapabilities(manager.activeNetwork).isUsable())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(net: Network, capabilities: NetworkCapabilities) {
                val usable = capabilities.isUsable()
                scope.launch { networkChanged(network.capabilities(net, usable)) }
            }

            override fun onBlockedStatusChanged(net: Network, blocked: Boolean) {
                scope.launch { networkChanged(network.blocked(net, blocked)) }
            }

            override fun onLost(net: Network) {
                scope.launch { network.lost(net)?.let(::networkChanged) }
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        unregister = { manager.unregisterNetworkCallback(callback) }
    }

    companion object {
        const val PROBE_TIMEOUT_MS = 5_000L
        private const val PROBE_MIN_MS = 5_000L
        private const val PROBE_MAX_MS = 30_000L

        fun probeDelayMs(attempt: Int): Long = min(PROBE_MAX_MS, PROBE_MIN_MS shl min(attempt, 16))

        fun statusOf(pathAvailable: Boolean, serverReachable: Boolean) = when {
            !pathAvailable -> ConnectivityStatus.Offline
            !serverReachable -> ConnectivityStatus.Reconnecting
            else -> ConnectivityStatus.Online
        }

        private fun NetworkCapabilities?.isUsable() = this != null &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
