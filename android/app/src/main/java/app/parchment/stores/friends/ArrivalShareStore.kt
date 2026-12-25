package app.parchment.stores.friends

import app.parchment.lib.identity.Handle
import app.parchment.lib.watch.SharedArrival
import app.parchment.lib.watch.WatchArrival
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchReply
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Share arrival (31o), sent by the phone for a trip on either device: the chosen friends get the user's location with
 * where they're headed and when they'll arrive, then *arrived*. Friends the user wasn't already sharing with are shared
 * with only for the trip: *arrived* stays up for 10 minutes, and a cancelled trip stops at once.
 */
class ArrivalShareStore(
    private val sharing: LocationSharingStore,
    private val friends: FriendsStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _trip = MutableStateFlow<WatchArrival?>(null)
    val trip: StateFlow<WatchArrival?> = _trip.asStateFlow()

    private var temporary = emptySet<String>()

    init {
        sharing.broadcaster.arrival = ::arrival
    }

    fun arrival(handle: String): SharedArrival? {
        val trip = _trip.value ?: return null
        if (trip.state == WatchArrival.State.cancelled || trip.handles.none { Handle.same(it, handle) }) return null
        return SharedArrival(trip.destination, trip.arrivesAt, trip.state == WatchArrival.State.arrived)
    }

    /** A request from the watch, or the phone's own guidance moving on. */
    suspend fun apply(request: WatchArrival): WatchReply {
        if (request.isStale(clock())) return WatchReply(false, WatchError.failed)
        val current = _trip.value
        when (request.state) {
            WatchArrival.State.onTheWay -> {
                _trip.value = request
                if (current?.state != WatchArrival.State.onTheWay) {
                    if (!shareWithChosen(request, request.arrivesAt + GRACE_MS)) return WatchReply(false, WatchError.failed)
                } else {
                    sharing.send(request.handles)
                }
            }
            WatchArrival.State.arrived -> when (current?.state) {
                WatchArrival.State.onTheWay -> {
                    _trip.value = current.copy(state = WatchArrival.State.arrived, arrivesAt = request.arrivesAt)
                    sharing.send(request.handles)
                    endTemporaryShares(afterMs = ARRIVED_FOR_MS)
                }
                null -> {
                    _trip.value = request
                    if (!shareWithChosen(request, clock() + ARRIVED_FOR_MS)) return WatchReply(false, WatchError.failed)
                    temporary = emptySet()
                }
                else -> Unit
            }
            WatchArrival.State.cancelled -> if (current?.state == WatchArrival.State.onTheWay) {
                _trip.value = null
                sharing.send(request.handles)
                endTemporaryShares(afterMs = null)
            }
        }
        return WatchReply(true)
    }

    /** The phone's guidance: a moved arrival time, arrival, or the end of the trip. */
    suspend fun guidanceUpdated(arrivesAt: Long, arrived: Boolean, active: Boolean) {
        _trip.value?.next(arrivesAt, arrived, active, clock())?.let { apply(it) }
    }

    private suspend fun shareWithChosen(request: WatchArrival, expiresAtMs: Long): Boolean {
        var shared = false
        for (handle in request.handles) {
            val friend = friends.friends.value.firstOrNull { Handle.same(it.friendHandle, handle) } ?: continue
            if (sharing.config(handle) != null) {
                shared = true
            } else if (sharing.share(friend, expiresAtMs)) {
                temporary = temporary + Handle.canonical(handle)
                shared = true
            }
        }
        sharing.send(request.handles)
        return shared
    }

    /** Shares started for the trip end now, or are cut down to end after [afterMs]. */
    private suspend fun endTemporaryShares(afterMs: Long?) {
        val ending = temporary
        temporary = emptySet()
        for (handle in ending) {
            val friend = friends.friends.value.firstOrNull { Handle.same(it.friendHandle, handle) }
            if (afterMs != null && friend != null) sharing.share(friend, clock() + afterMs) else sharing.stop(handle)
        }
    }

    private companion object {
        const val GRACE_MS = 30 * 60_000L
        const val ARRIVED_FOR_MS = 10 * 60_000L
    }
}
