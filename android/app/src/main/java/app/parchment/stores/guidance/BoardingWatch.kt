package app.parchment.stores.guidance

import app.parchment.lib.guidance.Approach
import app.parchment.lib.guidance.BoardingPath
import app.parchment.lib.guidance.CLOSING_WINDOW_MS
import app.parchment.lib.guidance.CandidateSet
import app.parchment.lib.guidance.ClosingSample
import app.parchment.lib.guidance.EarlyExit
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RETIME_MS
import app.parchment.lib.guidance.RideObserver
import app.parchment.lib.guidance.RideSample
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.VehicleCandidate
import app.parchment.lib.guidance.VehicleVerdict
import app.parchment.lib.guidance.approachOf
import app.parchment.lib.guidance.closingSpeed
import app.parchment.lib.guidance.earlierRun
import app.parchment.lib.guidance.hasLeft
import app.parchment.lib.guidance.liveDepartureMs
import app.parchment.lib.guidance.liveRun
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.guidance.rankCandidates
import app.parchment.lib.guidance.retimedRun
import app.parchment.lib.guidance.rideStops
import app.parchment.lib.guidance.ridePace
import app.parchment.lib.guidance.secondsToStop
import app.parchment.lib.guidance.vehicleVerdict
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

private const val REFRESH_MS = 30_000L

/** Waiting at the stop, or soon after a run seems gone, the vehicle's whereabouts are what the rider is watching. */
private const val CLOSE_REFRESH_MS = 15_000L

/** Long enough into the ride that an unanswered question has nothing left to settle. */
private const val GIVE_UP_AFTER_MS = 15 * 60_000.0

/** Time in hand, beyond the walk to the stop, before an earlier run is worth switching to. */
private const val CATCH_MARGIN_MS = 60_000.0

/** One ride being watched: what the ride itself has shown, and the runs it could be. */
private class Watch(
    val segmentIndex: Int,
    val generation: Int,
    var plannedTripId: String?,
    val alightStop: String?,
    val observer: RideObserver,
) {
    /** The rider picked this run, so a sooner one isn't swapped in for it. */
    var chosen = false
    var set: CandidateSet? = null
    var fetchedAt = 0L
    var fetching = false
    var done = false
    var ridingSinceMs: Double? = null

    /** The booked run seen gone past the stop, and when. */
    var left: Pair<String, Double>? = null

    /** The booked run's recent distances from the stop, to tell how fast it is coming. */
    var track = listOf<Pair<String, ClosingSample>>()
}

/**
 * The web's `useVehicleSwitch`: works out which run the rider boarded from `GET /transit/boarding-candidates`, retargets
 * the ride to it, keeps the wait timed by where the booked vehicle is, and asks when it can't tell.
 */
internal class BoardingWatch(private val guidance: TransitGuidance) {
    private val host get() = guidance.host
    private var current: Watch? = null
    private var retargeting = false
    private var queued: VehicleCandidate? = null

    fun clear() {
        current = null
        queued = null
    }

    private fun watchFor(segmentIndex: Int): Watch? {
        val route = host.state.route ?: return null
        val input = host.inputs.getOrNull(segmentIndex)?.takeIf { it.mode == "transit" } ?: return null
        val stops = rideStops(route, segmentIndex, input)
        return Watch(segmentIndex, guidance.generation, input.tripId, stops.lastOrNull()?.key, RideObserver(stops))
    }

    fun tick(stage: TransitStage?, puck: PuckState, nowMs: Double) {
        if (stage == null || stage is TransitStage.MissedStop || host.state.route == null) return
        val existing = current
        if (existing == null || existing.segmentIndex != stage.segmentIndex || existing.generation != guidance.generation) {
            guidance.update { it.copy(question = null) }
            current = watchFor(stage.segmentIndex)
        }
        val watched = current ?: return
        val riding = stage is TransitStage.Riding
        if (riding) {
            if (watched.ridingSinceMs == null) watched.ridingSinceMs = nowMs
            followVehicle(watched)
        }
        if (watched.done) return
        val estimate = guidance.state.value.rideEstimate
        val estimated = estimate != null && !estimate.fresh
        val fixMs = host.engine?.diagnostics?.lastFix?.let { it.t * 1000 }
        if ((puck.snapped || riding) && !estimated) watched.observer.update(RideSample(puck.s, puck.speed, puck.snapped, puck.position, nowMs, fixMs))

        val due = guidance.now() - watched.fetchedAt > refreshMs(stage)
        if (due && !watched.fetching) refresh(watched)

        val boardedAt = watched.observer.boardedAtMs ?: watched.ridingSinceMs
        val set = watched.set
        if (!riding || set == null || boardedAt == null) return
        if (nowMs - boardedAt > GIVE_UP_AFTER_MS) return settle(watched, null)
        val alightStop = watched.alightStop?.takeIf { it in set.known }
        val verdict = vehicleVerdict(rankCandidates(set, watched.observer.evidence(watched.ridingSinceMs), watched.plannedTripId, nowMs), alightStop)
        val best = when (verdict) {
            VehicleVerdict.Unknown -> return
            is VehicleVerdict.Settled -> return settle(watched, verdict.candidate)
            is VehicleVerdict.Guess -> verdict.candidate
            is VehicleVerdict.Ask -> verdict.options.first().candidate
        }
        if (host.inputs.getOrNull(watched.segmentIndex)?.tripId != best.tripId) retarget(watched, best)
        if (verdict !is VehicleVerdict.Ask) {
            guidance.update { it.copy(question = null) }
            return
        }
        val asked = guidance.state.value.question
        val next = VehicleQuestion(watched.segmentIndex, verdict.options, best.routeType ?: host.inputs.getOrNull(watched.segmentIndex)?.routeType)
        if (asked?.options?.map { it.candidate.tripId } != next.options.map { it.candidate.tripId }) guidance.update { it.copy(question = next) }
        if (asked == null) guidance.askWhichVehicle(watched.segmentIndex)
    }

    private fun refreshMs(stage: TransitStage) = if (stage is TransitStage.Wait || stage is TransitStage.MissedVehicle) CLOSE_REFRESH_MS else REFRESH_MS

    private fun refresh(watched: Watch) {
        val service = guidance.service ?: return
        val segment = host.state.segments.getOrNull(watched.segmentIndex) ?: return
        watched.fetching = true
        watched.fetchedAt = guidance.now()
        guidance.scope.launch {
            try {
                val set = service.boardingCandidates(segment, readyAt(watched, guidance.nowMs)) ?: return@launch
                if (current !== watched) return@launch
                watched.set = set
                if (host.state.transit !is TransitStage.Riding) retime(watched, set)
            } finally {
                watched.fetching = false
            }
        }
    }

    /** Before boarding, the soonest run the rider can still make is the one to wait for: an earlier one, else the booked run as the feed times it. */
    private fun retime(watched: Watch, set: CandidateSet) {
        val input = host.inputs.getOrNull(watched.segmentIndex) ?: return
        val nowMs = guidance.nowMs
        val ready = readyAt(watched, nowMs)
        val earlier = if (ready != null && !watched.chosen) earlierRun(input, set, ready, watched.alightStop) else null
        if (earlier != null) {
            watched.plannedTripId = earlier.tripId
            return retarget(watched, earlier)
        }
        val booked = set.candidates.firstOrNull { it.tripId == input.tripId }
        val approach = booked?.let { approachTo(watched.segmentIndex, it, nowMs) }
        if (booked != null && approach != null) retimeFromPosition(watched, booked, approach, set.known, nowMs)
        val gone = booked != null && watched.left?.first == booked.tripId
        guidance.update { it.copy(approach = approach?.let { a -> BoardingApproach(watched.segmentIndex, a.copy(passed = a.passed || gone)) }) }
        if (booked != null && approach != null) return
        val run = liveRun(input, set, nowMs) ?: return
        guidance.scope.launch { guidance.retimeRide(watched.segmentIndex, run, set.known) }
    }

    private fun approachTo(segmentIndex: Int, run: VehicleCandidate, nowMs: Double): Approach? {
        val position = run.position ?: return null
        return boardingPath(segmentIndex)?.let { approachOf(it, position, nowMs) }
    }

    private fun boardingPath(segmentIndex: Int): BoardingPath? {
        val route = host.state.route ?: return null
        val input = host.inputs.getOrNull(segmentIndex) ?: return null
        val stops = rideStops(route, segmentIndex, input)
        val board = stops.firstOrNull() ?: return null
        val alight = stops.last()
        return BoardingPath(route, board.s, alight.s, input.departureStop?.location ?: pointAt(route, board.s))
    }

    private fun closingOf(watched: Watch, tripId: String, approach: Approach): Double? {
        val kept = watched.track.filter { (id, f) -> id == tripId && approach.atMs - f.atMs <= CLOSING_WINDOW_MS && f.atMs < approach.atMs }
        watched.track = kept + (tripId to ClosingSample(approach.atMs, approach.meters))
        return closingSpeed(watched.track.map { it.second })
    }

    /** The booked run's departure from where its vehicle is, which outlasts a prediction the feed has let lapse. */
    private fun retimeFromPosition(watched: Watch, run: VehicleCandidate, approach: Approach, known: List<String>, nowMs: Double) {
        val input = host.inputs.getOrNull(watched.segmentIndex) ?: return
        val plannedMs = input.startMs ?: return
        val endMs = input.endMs ?: return
        val path = boardingPath(watched.segmentIndex) ?: return
        val pace = ridePace(path, plannedMs, endMs)
        val left = watched.left?.takeIf { it.first == run.tripId }
        val departureMs = left?.second ?: liveDepartureMs(approach, run.departureMs, pace, nowMs, closingOf(watched, run.tripId, approach))
        if (left == null && hasLeft(approach, run.departureMs, nowMs)) watched.left = run.tripId to departureMs
        if (abs(departureMs - plannedMs) < RETIME_MS) return
        guidance.scope.launch { guidance.retimeRide(watched.segmentIndex, retimedRun(run, departureMs), known) }
    }

    /** When the rider could be at the stop for this ride, or null while not headed for it. */
    private fun readyAt(watched: Watch, nowMs: Double): Double? {
        val stage = host.state.transit
        val route = host.state.route ?: return null
        val s = host.state.progress?.puck?.s ?: return null
        if (stage == null || stage.segmentIndex != watched.segmentIndex) return null
        if (stage !is TransitStage.ToStop && stage !is TransitStage.Wait) return null
        return nowMs + secondsToStop(route, stage, s) * 1000 + CATCH_MARGIN_MS
    }

    private fun retarget(watched: Watch, run: VehicleCandidate) {
        val set = watched.set ?: return
        if (retargeting) {
            queued = run
            return
        }
        retargeting = true
        guidance.scope.launch {
            try {
                guidance.retargetRide(watched.segmentIndex, run, set.known)
            } finally {
                retargeting = false
            }
            val next = queued
            queued = null
            if (next != null && current === watched) retarget(watched, next)
        }
    }

    private fun settle(watched: Watch, run: VehicleCandidate?) {
        watched.done = true
        guidance.update { it.copy(question = null) }
        if (run != null) retarget(watched, run)
    }

    /** Keeps the ride estimate told where the rider's own run is and when it is due, for as long as the feed has it. */
    private fun followVehicle(watched: Watch) {
        if (watched.done && guidance.now() - watched.fetchedAt > REFRESH_MS && !watched.fetching) refresh(watched)
        val tripId = host.inputs.getOrNull(watched.segmentIndex)?.tripId
        val set = watched.set ?: return
        set.candidates.firstOrNull { it.tripId == tripId }?.let { guidance.observeRideVehicle(watched.segmentIndex, it, set.known) }
    }

    /** The rider's own pick of run for ride [segmentIndex], before boarding, with [early] when it lets them off before the planned stop. */
    fun choose(segmentIndex: Int, run: VehicleCandidate, known: List<String>, early: Pair<EarlyExit, JsonObject>?) {
        current?.takeIf { it.segmentIndex == segmentIndex }?.let {
            it.plannedTripId = run.tripId
            it.chosen = true
        }
        if (early != null) guidance.rideToExit(segmentIndex, run, known, early.first, early.second)
        else guidance.scope.launch { guidance.retargetRide(segmentIndex, run, known) }
    }

    fun answer(run: VehicleCandidate?) {
        current?.let { settle(it, run) }
    }
}
