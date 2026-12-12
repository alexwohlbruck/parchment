package app.parchment.wear.stores.guidance

import app.parchment.lib.guidance.AnnouncedRide
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RideStop
import app.parchment.lib.guidance.TransitSegmentInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.TransitStopInput
import app.parchment.lib.guidance.rideStops
import app.parchment.lib.guidance.stageEvent
import app.parchment.lib.guidance.transitAnnouncement
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.transitStage
import app.parchment.lib.transit.BOARD_REFRESH_MS
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.boardRuns
import app.parchment.lib.transit.bookedRun
import app.parchment.lib.transit.departurePool
import app.parchment.types.TimelineSegment
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 31k: the transit half of the watch's session, a subset of the phone's `TransitGuidance`. Stages come from the watch's
 * own fixes; while waiting or riding, the ride's departures are asked for every 30 s and move its times.
 */
class WatchTransitStages(private val scope: CoroutineScope, private val device: GuideDevice, private val now: () -> Long) {
    private var route: NavRoute? = null
    private var planned: List<TransitSegmentInput> = emptyList()
    private var legs: List<BoardLeg?> = emptyList()
    private var rides: List<List<RideStop>?> = emptyList()
    private var furthestS = 0.0
    private val spoken = mutableSetOf<String>()
    private var poller: Job? = null
    private var polling: Pair<Int, Boolean>? = null

    var inputs: List<TransitSegmentInput> = emptyList()
        private set

    var stage: TransitStage? = null
        private set

    /** Whether the ride's times are live: false once asked and only the timetable answered, null before. */
    var live: Boolean? = null
        private set

    val ride: TransitSegmentInput? get() = stage?.let { inputs.getOrNull(it.segmentIndex) }

    fun start(route: NavRoute, segments: List<TimelineSegment>) {
        stop()
        planned = segments.map(::transitSegmentInput)
        legs = segments.map { if (it.mode == "transit") BoardLeg.of(it) else null }
        inputs = planned
        furthestS = 0.0
        spoken.clear()
        place(route)
    }

    /** The route changed under the same segments, as after a walk was rerouted. */
    fun place(route: NavRoute) {
        this.route = route
        rides = if (route.segments.size == inputs.size) inputs.mapIndexed { i, ride -> if (ride.mode == "transit") rideStops(route, i, ride) else null } else emptyList()
    }

    /** Segment [index] was rerouted into [fresh], and the route now starts there. */
    fun rerouted(index: Int, fresh: List<NavSegmentInput>) {
        fun <T> splice(list: List<T>, filler: (NavSegmentInput) -> T) = fresh.map(filler) + list.drop(index + 1)
        planned = splice(planned) { TransitSegmentInput(mode = it.mode, geometry = it.geometry) }
        inputs = splice(inputs) { TransitSegmentInput(mode = it.mode, geometry = it.geometry) }
        legs = splice(legs) { null }
        furthestS = 0.0
        spoken.clear()
        stop()
    }

    fun stop() {
        poller?.cancel()
        poller = null
        polling = null
        stage = null
        live = null
    }

    /** The stage at [puck], and its prompt the first time each stage's event comes up. */
    fun track(puck: PuckState): Announcement.Transit? {
        val route = route ?: return null
        if (rides.none { it != null }) return null
        if (puck.snapped) furthestS = max(furthestS, puck.s)
        val nowMs = now().toDouble()
        val next = transitStage(route, inputs, rides, puck.copy(s = max(puck.s, furthestS)), nowMs)
        stage = next
        poll(next)
        val event = next?.let(::stageEvent) ?: return null
        if (!spoken.add("${next.segmentIndex}:${event.id}")) return null
        val ride = inputs.getOrNull(next.segmentIndex)
        return transitAnnouncement(next, event, ride?.let { AnnouncedRide(it.lineName, it.headsign, it.directionLabel) }, nowMs)
    }

    /** Waiting, aboard or past the plan, turn prompts and rerouting stand back. */
    val holdsTurns: Boolean get() = stage.let { it != null && it !is TransitStage.ToStop }

    private fun poll(stage: TransitStage?) {
        val key = when (stage) {
            is TransitStage.Boarding -> stage.segmentIndex to false
            is TransitStage.Riding -> stage.segmentIndex to true
            else -> null
        }
        if (key == polling) return
        poller?.cancel()
        polling = key
        live = null
        key ?: return
        poller = scope.launch {
            while (true) {
                refresh(key.first, key.second)
                delay(BOARD_REFRESH_MS)
            }
        }
    }

    private suspend fun refresh(index: Int, riding: Boolean) {
        val ride = planned.getOrNull(index) ?: return
        val leg = legs.getOrNull(index) ?: return
        val stop = if (riding) ride.arrivalStop else ride.departureStop
        val at = stop?.location ?: leg.stop.takeUnless { riding } ?: return
        val timetabled = (if (riding) stop?.arrivalMs ?: ride.endMs else stop?.departureMs ?: ride.startMs) ?: return
        val run = try {
            val rows = device.departures(at, minOf(timetabled, now().toDouble()) - LOOK_BACK_MS)
            bookedRun(boardRuns(departurePool(rows, leg), leg, 0.0), ride.tripId, timetabled)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        live = run?.realTime == true
        val shift = run?.takeIf { it.realTime }?.let { it.ms - (it.scheduledMs ?: timetabled) } ?: 0.0
        retime(index, if (riding) ride.copy(endMs = ride.endMs?.plus(shift), arrivalStop = ride.arrivalStop?.later(shift, arrivalOnly = true)) else ride.later(shift))
    }

    private fun retime(index: Int, ride: TransitSegmentInput) {
        val route = route ?: return
        inputs = inputs.toMutableList().also { it[index] = ride }
        if (rides.getOrNull(index) != null) rides = rides.toMutableList().also { it[index] = rideStops(route, index, ride) }
    }

    private fun TransitSegmentInput.later(ms: Double) = copy(
        startMs = startMs?.plus(ms),
        endMs = endMs?.plus(ms),
        departureStop = departureStop?.later(ms),
        arrivalStop = arrivalStop?.later(ms),
        intermediateStops = intermediateStops.map { it.later(ms) },
    )

    private fun TransitStopInput.later(ms: Double, arrivalOnly: Boolean = false) =
        copy(arrivalMs = arrivalMs?.plus(ms), departureMs = if (arrivalOnly) departureMs else departureMs?.plus(ms))

    private companion object {
        const val LOOK_BACK_MS = 10 * 60_000.0
    }
}
