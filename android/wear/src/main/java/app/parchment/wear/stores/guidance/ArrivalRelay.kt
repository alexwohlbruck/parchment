package app.parchment.wear.stores.guidance

import app.parchment.lib.watch.WatchArrival
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.wear.services.link.PhoneChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Share arrival (31o) from the watch: the phone does the sharing, so the watch only asks it, for a trip guided on either
 * device. With the phone out of reach the latest request waits for it, and is dropped once stale ([WatchArrival.isStale]).
 */
class ArrivalRelay(private val phone: PhoneChannel, private val clock: () -> Long = System::currentTimeMillis) {
    private val _trip = MutableStateFlow<WatchArrival?>(null)
    /** The trip as last asked of the phone. */
    val trip: StateFlow<WatchArrival?> = _trip.asStateFlow()

    private val _queued = MutableStateFlow(false)
    /** Waiting for the phone. */
    val queued: StateFlow<Boolean> = _queued.asStateFlow()

    private var pending: WatchArrival? = null

    suspend fun share(handles: List<String>, state: WatchGuidanceState) {
        val request = WatchArrival(handles, state.destinationName.orEmpty(), state.arrivesAt ?: clock(), sentAt = clock())
        _trip.value = request
        send(request)
    }

    /** The trip on screen moved on: a new arrival time, arrival, or the end. */
    suspend fun guidanceChanged(state: WatchGuidanceState?) {
        val trip = _trip.value ?: return
        val next = trip.next(state?.arrivesAt ?: trip.arrivesAt, state?.arrived == true, state?.active == true || state?.arrived == true, clock()) ?: return
        _trip.value = next
        send(next)
    }

    /** The phone came back. A send that failed while it was coming into reach is retried once. */
    suspend fun flush() {
        val request = pending ?: return
        if (request.isStale(clock())) {
            pending = null
            _queued.value = false
            return
        }
        send(request)
    }

    fun wipe() {
        _trip.value = null
        pending = null
        _queued.value = false
    }

    private suspend fun send(request: WatchArrival) {
        var sent = phone.send(WatchCommand.ShareArrival(request))?.ok == true
        if (!sent && phone.phone.value != null) sent = phone.send(WatchCommand.ShareArrival(request))?.ok == true
        pending = if (sent) null else request
        _queued.value = pending != null
    }
}
