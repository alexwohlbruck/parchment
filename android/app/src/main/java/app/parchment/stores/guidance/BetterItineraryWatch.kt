package app.parchment.stores.guidance

import app.parchment.lib.guidance.ITINERARY_CHECK_MS
import app.parchment.lib.guidance.PlannedTrip
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.chooseItinerary
import app.parchment.lib.guidance.isTransitOnly
import app.parchment.lib.guidance.segmentAt
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DISMISSED_FOR_MS = 10 * 60_000L

/**
 * The web's `useBetterItinerary`: replans a transit-only remainder from the rider every 2 minutes while off board, and
 * offers a clearly earlier plan. The offer's countdown runs where it is shown, so it waits for the app.
 */
internal class BetterItineraryWatch(private val guidance: TransitGuidance) {
    private val host get() = guidance.host
    private var checker: Job? = null
    private var dismissedUntil = 0L
    private var checking = false

    fun restart(active: Boolean) {
        checker?.cancel()
        checker = null
        guidance.update { it.copy(itinerary = null) }
        if (active) checker = guidance.scope.launch {
            while (true) {
                delay(ITINERARY_CHECK_MS.toLong())
                check()
            }
        }
    }

    /** Looks for an earlier plan now. */
    suspend fun check() {
        val service = guidance.service ?: return
        val state = host.state
        val route = state.route ?: return
        val puck = state.progress?.puck ?: return
        val end = state.segments.lastOrNull()?.geometry?.lastOrNull() ?: return
        if (checking || guidance.state.value.itinerary != null || state.status != GuidanceStatus.Navigating) return
        if (guidance.now() < dismissedUntil || state.transit.isBusy) return
        val from = segmentAt(route, puck.s)?.index ?: 0
        val remaining = host.inputs.drop(from)
        if (!isTransitOnly(remaining)) return
        checking = true
        try {
            val nowMs = guidance.nowMs
            val candidates = quietly { service.transitItineraries(puck.position, end, Instant.ofEpochMilli(nowMs.toLong())) } ?: return
            if (host.state.route !== route) return
            val best = chooseItinerary(remaining, candidates.map(::PlannedTrip), nowMs) ?: return
            guidance.update { it.copy(itinerary = OfferedItinerary(best.itinerary, from, best.gainMs, best.lines)) }
        } finally {
            checking = false
        }
    }

    fun dismiss() {
        dismissedUntil = guidance.now() + DISMISSED_FOR_MS
        guidance.update { it.copy(itinerary = null) }
    }

    fun accept() {
        val taken = guidance.state.value.itinerary ?: return
        guidance.update { it.copy(itinerary = null) }
        guidance.takeItinerary(taken.from, taken.trip.trip)
    }
}

/** On board, or with its own recovery card up. */
private val TransitStage?.isBusy get() = this is TransitStage.Riding || this is TransitStage.MissedStop || this is TransitStage.MissedVehicle
