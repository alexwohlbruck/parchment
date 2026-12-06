package app.parchment.services.realtime

import app.parchment.lib.realtime.RealtimeFrame
import app.parchment.lib.realtime.backoffMs
import app.parchment.lib.realtime.buildWsUrl
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.connectivity.ConnectivityStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

enum class ConnectionState { Idle, Connecting, Open, Closed }

/** An open socket, as the service drives it. */
interface RealtimeSocket {
    fun send(text: String): Boolean
    fun close(code: Int, reason: String)
}

/** Socket events, on any thread; the service hops to its own scope. */
interface RealtimeListener {
    fun onOpen()
    fun onText(text: String)

    /** A close from either side, or a failure such as a missed pong. */
    fun onClosed()
}

fun interface RealtimeTransport {
    fun open(url: String, listener: RealtimeListener): RealtimeSocket
}

/**
 * The web's realtime.service.ts: one socket for the open account, authenticated by a single-use
 * ticket minted right before each open. Reconnects back off with jitter, wait while offline, and
 * restart at once when the network returns. The apps also suspend the socket 20 s into the
 * background and catch up with `realtime:reconnected` when they come back.
 *
 * Everything runs on [scope], which must be single-threaded (the main thread in the app).
 */
class RealtimeService(
    private val transport: RealtimeTransport,
    private val mintTicket: suspend (server: String) -> String,
    private val server: () -> String?,
    private val events: RealtimeEvents,
    private val connectivity: ConnectivityService,
    private val scope: CoroutineScope,
    private val random: () -> Double = Math::random,
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _state.asStateFlow()

    /** The live connection; a callback from any other one is stale and ignored. */
    private var current: Connection? = null
    private var desiredConnected = false
    private var opening = false
    private var generation = 0
    private var reconnectAttempts = 0
    private var reconnectJob: Job? = null
    private var haveConnectedBefore = false
    private var foreground = true
    private var suspended = false
    private var suspendJob: Job? = null

    init {
        connectivity.onReconnected { scope.launch { networkBack() } }
        scope.launch {
            connectivity.status.collect { if (it != ConnectivityStatus.Online) cancelReconnect() }
        }
    }

    /** Idempotent. Opens now in the foreground; in the background, when the app returns. */
    fun connect() {
        desiredConnected = true
        if (!foreground) suspended = true
        openSocket()
    }

    /** Until the next [connect]: at sign-out, on a 401, on a server switch and when the account closes. */
    fun disconnect() {
        desiredConnected = false
        generation += 1
        opening = false
        cancelReconnect()
        suspendJob?.cancel()
        suspended = false
        closeCurrent(NORMAL_CLOSURE, "client disconnect")
        reconnectAttempts = 0
        haveConnectedBefore = false
        setState(ConnectionState.Idle)
    }

    /** JSON text; a no-op unless open. */
    fun send(message: JsonObject) {
        if (_state.value != ConnectionState.Open) return
        current?.socket?.send(message.toString())
    }

    /** The app left the foreground: suspend after the grace period unless it comes back. */
    fun enterBackground() {
        foreground = false
        suspendJob?.cancel()
        suspendJob = scope.launch {
            delay(BACKGROUND_GRACE_MS)
            suspendNow()
        }
    }

    /** Back within the grace period nothing happened; after it, open now and catch up. */
    fun enterForeground() {
        foreground = true
        suspendJob?.cancel()
        suspendJob = null
        if (!suspended) return
        suspended = false
        cancelReconnect()
        reconnectAttempts = 0
        openSocket()
    }

    /** Closes with 1000 "background", keeping [desiredConnected] and [haveConnectedBefore]. */
    private fun suspendNow() {
        if (!desiredConnected) return
        suspended = true
        cancelReconnect()
        if (closeCurrent(NORMAL_CLOSURE, "background")) setState(ConnectionState.Closed)
        log("suspended in the background")
    }

    private fun networkBack() {
        if (!desiredConnected || suspended || current != null) return
        cancelReconnect()
        reconnectAttempts = 0
        openSocket()
    }

    private fun openSocket() {
        if (!desiredConnected || opening || suspended || current != null) return
        val server = server() ?: return
        val myGeneration = generation
        opening = true
        setState(ConnectionState.Connecting)
        scope.launch {
            val ticket = try {
                mintTicket(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("ticket mint failed: $e")
                if (myGeneration != generation) return@launch
                opening = false
                setState(ConnectionState.Closed)
                scheduleReconnect()
                return@launch
            }
            if (myGeneration != generation) return@launch
            opening = false
            if (suspended) {
                setState(ConnectionState.Closed)
                return@launch
            }
            val connection = Connection()
            current = connection
            connection.socket = transport.open(buildWsUrl(server, ticket), connection)
        }
    }

    /** Not while offline: [networkBack] opens the moment the network returns. */
    private fun scheduleReconnect() {
        if (!desiredConnected || reconnectJob != null || suspended || connectivity.isOffline) return
        val wait = backoffMs(reconnectAttempts, random())
        log("reconnect attempt $reconnectAttempts in ${wait}ms")
        reconnectAttempts += 1
        reconnectJob = scope.launch {
            delay(wait)
            reconnectJob = null
            openSocket()
        }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    /** True when there was a connection to close. */
    private fun closeCurrent(code: Int, reason: String): Boolean {
        val connection = current ?: return false
        current = null
        connection.socket?.close(code, reason)
        return true
    }

    private fun setState(state: ConnectionState) {
        if (_state.value != state) log("state ${state.name.lowercase()}")
        _state.value = state
    }

    private inner class Connection : RealtimeListener {
        var socket: RealtimeSocket? = null

        override fun onOpen() {
            scope.launch {
                if (current !== this@Connection) return@launch
                setState(ConnectionState.Open)
                reconnectAttempts = 0
                val isReconnect = haveConnectedBefore
                haveConnectedBefore = true
                if (isReconnect) events.dispatch(RealtimeEvents.RECONNECTED, JsonObject(emptyMap()))
            }
        }

        override fun onText(text: String) {
            scope.launch {
                if (current !== this@Connection) return@launch
                val frame = RealtimeFrame.parse(text) ?: return@launch
                log("frame ${frame.event}")
                events.dispatch(frame.event, frame.payload)
            }
        }

        /** A close in the background suspends: Android cuts a background app's network within seconds anyway. */
        override fun onClosed() {
            scope.launch {
                if (current !== this@Connection) return@launch
                current = null
                setState(ConnectionState.Closed)
                if (foreground) return@launch scheduleReconnect()
                suspended = true
                log("closed in the background; reopening in the foreground")
            }
        }
    }

    companion object {
        const val NORMAL_CLOSURE = 1000
        const val BACKGROUND_GRACE_MS = 20_000L
    }
}
