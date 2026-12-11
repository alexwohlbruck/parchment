package app.parchment.components.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.lib.friends.LocationRequest
import app.parchment.lib.friends.RequestAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The web's useLocationRequest: asks a friend's phone for a fresh fix while their page is open. Once on open, again
 * on pull to refresh or a tap of the status, and every 45 s in live mode until 5 min pass without an interaction or the
 * app goes to the background.
 */
class FriendLocationRequest(
    private val scope: CoroutineScope,
    private val lastFixAt: () -> Long?,
    private val send: suspend (reason: String) -> RequestAnswer,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var pending by mutableStateOf<RequestAnswer?>(null)
        private set

    /** Nothing came back in time, or no route reaches them. */
    var missed by mutableStateOf(false)
        private set

    /** The first answer came back, so an empty page can say the location isn't available. */
    var answered by mutableStateOf(false)
        private set

    private var lastInteraction = clock()
    private var live: Job? = null
    private var expiry: Job? = null

    fun isUpdating(now: Long) = LocationRequest.isUpdating(pending, lastFixAt(), now)

    fun open() {
        lastInteraction = clock()
        if (LocationRequest.shouldRequest(lastFixAt(), clock())) scope.launch { request("open") }
        startLive()
    }

    fun interact() {
        lastInteraction = clock()
        startLive()
    }

    fun stop() {
        live?.cancel()
        live = null
    }

    /** Debug fixture: a request in flight, for the screenshots. */
    fun showPending(answer: RequestAnswer) {
        answered = true
        pending = answer
    }

    private suspend fun request(reason: String) {
        val answer = try {
            send(reason)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        answered = true
        answer ?: return
        if (answer.status == "unavailable") missed = true
        if (!LocationRequest.isWaiting(answer.status)) return
        missed = false
        pending = answer
        expiry?.cancel()
        expiry = scope.launch {
            delay(((answer.expiresMs ?: clock()) - clock()).coerceAtLeast(0))
            val requested = answer.requestedMs
            if (requested != null && (lastFixAt() ?: 0L) < requested) missed = true
            pending = null
        }
    }

    private fun startLive() {
        if (live?.isActive == true) return
        live = scope.launch {
            while (isActive) {
                delay(LocationRequest.LIVE_INTERVAL_MS)
                if (!LocationRequest.isLiveActive(lastInteraction, clock())) break
                request("live")
            }
        }
    }
}

/** Opens on first composition, stops in the background and asks again on return. */
@Composable
fun rememberFriendLocationRequest(
    handle: String,
    enabled: Boolean,
    lastFixAt: () -> Long?,
    send: suspend (reason: String) -> RequestAnswer,
): FriendLocationRequest? {
    val scope = rememberCoroutineScope()
    val fix by rememberUpdatedState(lastFixAt)
    val request = remember(handle, enabled) { if (enabled) FriendLocationRequest(scope, { fix() }, send) else null }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(request, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> request?.open()
                Lifecycle.Event.ON_STOP -> request?.stop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            request?.stop()
        }
    }
    return request
}
