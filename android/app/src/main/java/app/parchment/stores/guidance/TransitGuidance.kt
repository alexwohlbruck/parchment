package app.parchment.stores.guidance

import app.parchment.lib.directions.applyDepartureChange
import app.parchment.lib.directions.cascade
import app.parchment.lib.directions.moveBoarding
import app.parchment.lib.guidance.AlightSignals
import app.parchment.lib.guidance.AlightWatch
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.Approach
import app.parchment.lib.guidance.BoardedRun
import app.parchment.lib.guidance.DEFAULT_STRIDE
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.GuidanceEngine
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PlannedTrip
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RankedCandidate
import app.parchment.lib.guidance.RecoveryPlan
import app.parchment.lib.guidance.RideEstimate
import app.parchment.lib.guidance.RideEstimator
import app.parchment.lib.guidance.RideObservation
import app.parchment.lib.guidance.RideStop
import app.parchment.lib.guidance.SegmentPosition
import app.parchment.lib.guidance.StationGuideTarget
import app.parchment.lib.guidance.StationProgress
import app.parchment.lib.guidance.StationSensors
import app.parchment.lib.guidance.TransitSegmentInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.VEHICLE_ACCURACY
import app.parchment.lib.guidance.RideVehicleStop
import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.guidance.RideTick
import app.parchment.lib.guidance.RideTraceRecorder
import app.parchment.lib.guidance.aboardSegment
import app.parchment.lib.guidance.adoptItinerary
import app.parchment.lib.guidance.advanceProgress
import app.parchment.lib.guidance.boardedRun
import app.parchment.lib.guidance.earliestItinerary
import app.parchment.lib.guidance.estimatedPuck
import app.parchment.lib.guidance.estimatedStage
import app.parchment.lib.guidance.offLineNear
import app.parchment.lib.guidance.rideFix
import app.parchment.lib.guidance.rideStart
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.sensedReading
import app.parchment.lib.guidance.startProgress
import app.parchment.lib.guidance.stationGuideTarget
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.transitStage
import app.parchment.lib.guidance.updateProgress
import app.parchment.lib.guidance.withRide
import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationGuidanceWriter
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.routeTypeValue
import app.parchment.services.guidance.TransitGuidanceService
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.parchment.lib.guidance.VehicleCandidate
import app.parchment.lib.guidance.EarlyExit
import app.parchment.lib.guidance.RunChoice
import app.parchment.lib.guidance.retargetedRide
import app.parchment.lib.guidance.endedAt
import app.parchment.lib.guidance.alightEarly
import kotlinx.serialization.json.JsonObject

/** What the guidance store lends transit guidance. */
interface TransitHost {
    val engine: GuidanceEngine?
    val state: GuidanceState
    val inputs: List<TransitSegmentInput>
    val rides: List<List<RideStop>?>
    var furthestS: Double
    val runPace: Double?
    fun announce(announcement: Announcement, s: Double)

    /** Follows [segments] from now on in place of the leg's current ones. */
    fun replace(segments: List<TimelineSegment>)
    fun forgetSpoken(predicate: (String) -> Boolean)
    fun keepAwake(awake: Boolean) = Unit
}

/** Debug builds: stages the plan and answers for the server, so a transit state can be reached at will. */
interface TransitScenario {
    val service: TransitGuidanceService?
    fun stage(segments: List<TimelineSegment>, nowMs: Double): List<TimelineSegment>
}

data class StationGuide(val target: StationGuideTarget, val progress: StationProgress)

/** Lines that can run where no fix reaches; a ride on one keeps the processor awake from boarding, before fixes stop. */
private val UNDERGROUND_LINES = setOf("subway", "rail", "tram")

private class RideRun(val segment: Int, val run: VehicleCandidate, val known: Set<String>)

/** Where the vehicle awaited on ride [segmentIndex] stands relative to the stop. */
data class BoardingApproach(val segmentIndex: Int, val approach: Approach)

data class VehicleQuestion(val segmentIndex: Int, val options: List<RankedCandidate>, val routeType: String?)

sealed interface RecoveryView {
    data object Pending : RecoveryView

    data class Retimed(val line: String, val departureMs: Double, val arrivalMs: Double, val delayMs: Double, val better: RecoveryPlan<PlannedTrip>?) : RecoveryView

    data class Choose(val options: List<RecoveryPlan<PlannedTrip>>) : RecoveryView
}

/** A clearly earlier transit plan, from segment [from] of the leg on. */
data class OfferedItinerary(val trip: PlannedTrip, val from: Int, val gainMs: Double, val lines: List<String>)

data class TransitGuidanceState(
    val stationGuide: StationGuide? = null,
    val rideEstimate: RideEstimate? = null,
    val approach: BoardingApproach? = null,
    val question: VehicleQuestion? = null,
    val recovery: RecoveryView? = null,
    val rebooking: Boolean = false,
    val runs: RunChoices = RunChoices(),
    val itinerary: OfferedItinerary? = null,
)

/**
 * The transit half of the web's `guidance.store` and its `useVehicleSwitch`, `useMissedRecovery`, `useRunChoices` and
 * `useBetterItinerary`, at app scope so it keeps going in the background: the ride estimate and get-off watch, the
 * station steps, which run was boarded, recovery from a missed one, and earlier plans.
 */
class TransitGuidance(
    internal val scope: CoroutineScope,
    private val baseService: TransitGuidanceService?,
    internal val host: TransitHost,
    t: Translate,
    internal val now: () -> Long,
) {
    private val _state = MutableStateFlow(TransitGuidanceState())
    val state: StateFlow<TransitGuidanceState> = _state.asStateFlow()

    /** Debug builds: a stand-in for the plan and the server, to reach each state for screenshots. */
    var scenario: TransitScenario? = null

    internal val service get() = scenario?.service ?: baseService

    private val writer = StationGuidanceWriter(t)
    internal val boarding = BoardingWatch(this)
    internal val recovery = MissedRecoveryWatch(this)
    internal val runs = RunChoicesWatch(this)
    internal val itinerary = BetterItineraryWatch(this)

    /** Bumped whenever the plan is swapped for another, so per-ride watches start over. */
    internal var generation = 0
        private set

    private var ride: Pair<Int, RideEstimator>? = null
    private val alightWatch = AlightWatch()
    private var rideRun: RideRun? = null

    /** Debug builds: a recorder for each ride, so real rides can be replayed in tests. */
    var traces: (() -> RideTraceRecorder?)? = null
    private var trace: RideTraceRecorder? = null
    private var boarded = mutableSetOf<Int>()
    private var lastStage: TransitStage? = null
    private var finishedGuides = mutableSetOf<String>()
    private var stationStepsTo: Double? = null
    private var guided: Pair<List<TimelineSegment>, List<GuidanceSegment>>? = null

    internal val nowMs get() = now().toDouble()

    internal fun update(transform: (TransitGuidanceState) -> TransitGuidanceState) = _state.update(transform)

    /** The leg about to be guided, as the debug scenario stages it. */
    fun staged(segments: List<TimelineSegment>): List<TimelineSegment> = scenario?.stage(segments, nowMs) ?: segments

    /** A new leg or session: everything from the last one goes. */
    fun reset() {
        resetPlan()
        finishedGuides = mutableSetOf()
        itinerary.restart(host.state.isActive)
    }

    private fun resetPlan() {
        generation++
        leaveRide()
        boarded = mutableSetOf()
        lastStage = null
        stationStepsTo = null
        rideRun = null
        _state.value = TransitGuidanceState()
        boarding.clear()
        recovery.clear()
        runs.clear()
    }

    fun stop() {
        resetPlan()
        itinerary.restart(false)
    }

    /** The stage from the furthest point reached, the ride estimate standing in for the puck while aboard and out of sight. */
    fun track(route: NavRoute, progressed: PuckState, nowMs: Double): TransitStage? =
        trackRide(route, transitStage(route, host.inputs, host.rides, progressed, nowMs), progressed, nowMs)

    /** What follows a stage being placed: boarding, the station steps, and the watches over the ride. */
    fun settle(route: NavRoute, stage: TransitStage?, puck: PuckState, nowMs: Double) {
        val before = lastStage?.takeIf { it.segmentIndex == stage?.segmentIndex }
        lastStage = stage
        if (stage is TransitStage.Riding && puck.snapped && _state.value.rideEstimate?.fresh != false) board(stage.segmentIndex, before, nowMs)
        updateStationGuide(route, stage, puck)
        boarding.tick(stage, puck, nowMs)
        recovery.tick(stage, puck)
        runs.tick(stage, puck)
    }

    /** Turn prompts stand back aboard, waiting, or while station steps lead. */
    fun mutesTurns(stage: TransitStage?): Boolean = (stage != null && stage !is TransitStage.ToStop) || _state.value.stationGuide != null

    /** Off the line because the rider is aboard past their stop or inside a station, not lost: no reroute. */
    fun holdsReroute(stage: TransitStage?): Boolean = stage is TransitStage.MissedStop || _state.value.stationGuide != null

    private fun trackRide(route: NavRoute, stage: TransitStage?, puck: PuckState, nowMs: Double): TransitStage? {
        val engine = host.engine
        val diagnostics = engine?.diagnostics
        val fixAge = diagnostics?.lastFix?.let { nowMs - it.t * 1000 }
        val index = aboardSegment(stage, segmentAt(route, puck.s)?.index, fixAge)
        val stops = index?.let { host.rides.getOrNull(it) }
        if (index == null || stops.isNullOrEmpty() || stage == null) {
            leaveRide()
            return stage
        }
        val estimator = ride?.takeIf { it.first == index }?.second ?: run {
            val start = rideStart(stage, stops, puck.s, nowMs)
            val realtime = host.inputs.getOrNull(index)?.realTimeData == true
            trace = traces?.invoke()?.also { it.begin(stops, start, realtime) }
            RideEstimator(stops, start, realtime).also { ride = index to it }
        }
        val span = route.segments[index]
        val raw = diagnostics?.rawFix
        val fix = raw?.let { rideFix(route, span, it, 0.0) }
        val live = rideRun?.takeIf { it.segment == index }
        val calls = live?.run?.takeIf { it.realTime == true }?.calls?.associate { it.stop to it.timeMs }
        if (calls != null) estimator.retime(calls, live.known, nowMs)
        val seen = live?.run?.position
        val vehicle = seen?.takeIf { !it.estimated }?.let { rideFix(route, span, Fix(it.atMs / 1000, it.position, VEHICLE_ACCURACY, null, null), 0.0) }
        val vehicleStop = seen?.let { p -> p.stop?.let { stop -> p.status?.let { RideVehicleStop(p.atMs, stop, it) } } }
        val observation = RideObservation(nowMs, fix, diagnostics?.sensorStill, vehicle, vehicleStop)
        trace?.tick(RideTick(observation, calls, live?.known.orEmpty()))
        val estimate = estimator.update(observation)
        _state.update { it.copy(rideEstimate = estimate) }
        host.keepAwake(!estimate.fresh || getRouteTypeKey(routeTypeValue(host.inputs.getOrNull(index)?.routeType)) in UNDERGROUND_LINES)
        engine?.hold(if (estimate.fresh) null else estimate.shownS)
        val judged = estimatedStage(if (estimate.fresh) stage else transitStage(route, host.inputs, host.rides, estimatedPuck(puck, estimate), nowMs), estimate)
        val off = alightWatch.update(
            AlightSignals(
                nowMs = nowMs,
                alighting = judged is TransitStage.Riding && judged.alighting,
                offLine = offLineNear(fix, raw?.speed, stops.last().s, nowMs),
                walking = diagnostics?.cadence != null,
            ),
        )
        if (!off) return judged
        alight(index)
        return transitStage(route, host.inputs, host.rides, puck.copy(s = host.furthestS), nowMs)
    }

    /** The rider is off ride [index] ("I got off", or sensed): guidance moves on to what follows it. */
    fun alight(index: Int) {
        val next = host.state.route?.segments?.getOrNull(index + 1) ?: return
        if (host.inputs.getOrNull(index)?.mode != "transit") return
        host.furthestS = max(host.furthestS, next.startDistance)
        leaveRide()
        host.engine?.relocate(host.furthestS, nowMs / 1000)
    }

    /** The feed's latest on the run being ridden on [segment]: where it is and its times at the [known] stops. */
    internal fun observeRideVehicle(segment: Int, run: VehicleCandidate, known: List<String>) {
        rideRun = RideRun(segment, run, known.toSet())
    }

    /** A motion sample, kept in the ride's trace while one is recorded. */
    fun pushMotion(sample: MotionSample) {
        trace?.motion(sample)
    }

    internal fun leaveRide() {
        alightWatch.reset()
        trace?.end()
        trace = null
        if (ride == null) return
        ride = null
        host.keepAwake(false)
        _state.update { it.copy(rideEstimate = null) }
        host.engine?.hold(null)
    }

    private fun guidedSegments(): List<GuidanceSegment> {
        val segments = host.state.segments
        guided?.takeIf { it.first === segments }?.let { return it.second }
        return segments.map(GuidanceSegment::of).also { guided = segments to it }
    }

    private fun updateStationGuide(route: NavRoute, stage: TransitStage?, puck: PuckState) {
        val span = segmentAt(route, puck.s)
        val target = stationGuideTarget(guidedSegments(), stage, span?.let { SegmentPosition(it.index, puck.s - it.startDistance) })
        val shown = _state.value.stationGuide
        if (target == null || target.key in finishedGuides) {
            if (shown != null) _state.update { it.copy(stationGuide = null) }
            return
        }
        val current = shown?.takeIf { it.target.key == target.key }?.progress
        if (current == null) stationStepsTo = null
        showStationStep(target, updateProgress(current ?: startProgress(target, nowMs), target, stationReading()), puck.s)
    }

    /** What the pedometer and barometer have sensed since the last reading. */
    private fun stationReading() = run {
        val t = nowMs / 1000
        val from = stationStepsTo ?: t
        stationStepsTo = t
        val engine = host.engine
        val sensors = engine?.diagnostics?.let { StationSensors(it.motionAt, it.sensorStill, it.stride, it.pressure) }
        sensedReading(sensors, t, nowMs, { engine?.stepsBetween(from, t) ?: 0 }, DEFAULT_STRIDE)
    }

    private fun showStationStep(target: StationGuideTarget, progress: StationProgress, s: Double) {
        val shown = _state.value.stationGuide
        if (shown?.target?.key != target.key || shown.progress.step != progress.step) {
            host.announce(Announcement.StationStep(writer.stepText(target.walk.steps, progress.step, target.spot)), s)
        }
        _state.update { it.copy(stationGuide = StationGuide(target, progress)) }
    }

    /** The rider has done the station step shown. */
    fun nextStationStep() {
        val shown = _state.value.stationGuide ?: return
        val next = advanceProgress(shown.progress, shown.target, nowMs)
        if (next != null) showStationStep(shown.target, next, host.state.progress?.puck?.s ?: 0.0)
        else {
            finishedGuides += shown.target.key
            _state.update { it.copy(stationGuide = null) }
        }
    }

    /** Aboard ride [index]: caught before the plan has it leaving, or after it was given up as missed, it left now. */
    private fun board(index: Int, before: TransitStage?, nowMs: Double) {
        if (!boarded.add(index)) return
        val segments = host.state.segments
        val segment = segments.getOrNull(index) ?: return
        val run = boardedRun(segment.startTime.toEpochMilli().toDouble(), nowMs, before is TransitStage.MissedVehicle) ?: return
        val moved = moveBoarding(segments, index, nowMs).toMutableList()
        if (run == BoardedRun.Earlier) moved[index] = moved[index].withRide(transitSegmentInput(moved[index]).copy(tripId = null))
        host.forgetSpoken { it == "$index:missed-vehicle" }
        scope.launch { retimeAfter(index, moved) }
    }

    /** Re-times everything after ride [index] from when it now gets in, replanning when a connection is lost. */
    private suspend fun retimeAfter(index: Int, segments: List<TimelineSegment>) {
        val route = host.state.route
        val service = service
        if (service == null) return host.replace(segments)
        var broken = false
        val timed = cascade(segments, index) { i, minMs ->
            quietly { service.nextRun(segments[i], minMs) }.also { if (it == null && minMs > segments[i].startTime.toEpochMilli()) broken = true }
        }
        if (host.state.route !== route) return
        host.replace(timed)
        leaveRide()
        if (broken) replanAfter(index)
    }

    /** Replans the rest of the leg from where ride [index] gets off, keeping the ride itself. */
    private suspend fun replanAfter(index: Int) {
        val service = service ?: return
        val segments = host.state.segments
        val route = host.state.route
        val ridden = segments.getOrNull(index) ?: return
        val from = transitSegmentInput(ridden).arrivalStop?.location ?: ridden.geometry.lastOrNull() ?: return
        val end = segments.lastOrNull()?.geometry?.lastOrNull() ?: return
        if (index >= segments.lastIndex) return
        val plans = quietly { service.transitItineraries(from, end, ridden.endTime) }.orEmpty().map(::PlannedTrip)
        val fresh = earliestItinerary(host.inputs.drop(index + 1), plans) ?: return
        if (host.state.route !== route) return
        host.replace(segments.take(index + 1) + adoptItinerary(segments, index + 1, fresh.trip.segments))
    }

    /** Rides [run] on segment [index] in place of the planned run, re-timing what follows. */
    internal suspend fun retargetRide(index: Int, run: VehicleCandidate, known: List<String>) {
        val segment = host.state.segments.getOrNull(index) ?: return
        if (host.inputs.getOrNull(index)?.tripId == run.tripId) return
        rideRun(index, segment, run, known)
    }

    /** Moves the booked run on segment [index] to the times the feed now gives it. */
    internal suspend fun retimeRide(index: Int, run: VehicleCandidate, known: List<String>) {
        val segment = host.state.segments.getOrNull(index) ?: return
        if (host.inputs.getOrNull(index)?.tripId != run.tripId) return
        host.forgetSpoken { it == "$index:missed-vehicle" }
        rideRun(index, segment, run, known)
    }

    private suspend fun rideRun(index: Int, segment: TimelineSegment, run: VehicleCandidate, known: List<String>) {
        val ride = retargetedRide(transitSegmentInput(segment), run, known)
        val segments = host.state.segments.toMutableList().also { it[index] = segment.withRide(ride) }
        retimeAfter(index, segments)
    }

    /** Rides [run] on segment [index] only as far as [exit], then walks on along [walk]. */
    internal fun rideToExit(index: Int, run: VehicleCandidate, known: List<String>, exit: EarlyExit, walk: JsonObject): Boolean {
        val segments = host.state.segments
        val segment = segments.getOrNull(index) ?: return false
        val ride = endedAt(retargetedRide(transitSegmentInput(segment), run, known), exit.stop, exit.timeMs) ?: return false
        val leg = alightEarly(segments, index, segment.withRide(ride), walk) ?: return false
        resetPlan()
        host.replace(leg)
        host.forgetSpoken { true }
        return true
    }

    /** Moves a missed boarding onto the line's next run, or the run at [departureMs], re-timing the rest of the trip. */
    suspend fun catchNextRun(departureMs: Double? = null): Boolean {
        val stage = host.state.transit as? TransitStage.MissedVehicle ?: return false
        val trip = host.state.trip ?: return false
        val service = service ?: return false
        if (_state.value.rebooking) return false
        _state.update { it.copy(rebooking = true) }
        try {
            val segments = host.state.segments
            val index = stage.segmentIndex
            val next = departureMs ?: quietly { service.nextRun(segments[index], max(stage.departureMs + 60_000, nowMs)) } ?: return false
            val moved = applyDepartureChange(trip.copy(segments = segments), index, next) { i, minMs -> quietly { service.nextRun(segments[i], minMs) } } ?: return false
            val retimed = moved.segments.toMutableList()
            retimed[index] = retimed[index].withRide(transitSegmentInput(retimed[index]).copy(tripId = null))
            host.replace(retimed)
            host.forgetSpoken { it.startsWith("$index:") }
            return true
        } finally {
            _state.update { it.copy(rebooking = false) }
        }
    }

    /** Rides [trip] from segment [from] of the leg on. */
    fun takeItinerary(from: Int, trip: TripOption) {
        val segments = host.state.segments
        if (from !in segments.indices) return
        resetPlan()
        host.replace(segments.take(from) + adoptItinerary(segments, from, trip.segments))
        host.state.route?.segments?.getOrNull(from)?.let { host.furthestS = it.startDistance }
        host.forgetSpoken { true }
    }

    /** Rides [plan] from where the rider is now. */
    fun takeRecovery(plan: RecoveryPlan<PlannedTrip>) {
        val route = host.state.route ?: return
        val s = host.state.progress?.puck?.s ?: return
        takeItinerary(segmentAt(route, s)?.index ?: 0, plan.itinerary.trip)
    }

    /** Asks aloud which vehicle the rider boarded on segment [index]. */
    internal fun askWhichVehicle(index: Int) {
        val s = host.state.progress?.puck?.s ?: return
        host.announce(Announcement.VehicleQuestion(getRouteTypeKey(routeTypeValue(host.inputs.getOrNull(index)?.routeType))), s)
    }

    /** The rider's answer to the vehicle question; null is "none of these", which keeps the current guess. */
    fun answer(run: VehicleCandidate?) = boarding.answer(run)

    /** Lists the other runs, or hides them. */
    fun pickRuns(open: Boolean) = runs.setOpen(open)

    fun chooseRun(choice: RunChoice) = runs.choose(choice)

    /** Looks for a clearly earlier plan now rather than at the next 2-minute check. */
    suspend fun lookForEarlierPlan() = itinerary.check()

    fun acceptItinerary() = itinerary.accept()

    fun dismissItinerary() = itinerary.dismiss()
}

/** A server call whose failure leaves the plan as it is. */
internal suspend fun <T> quietly(call: suspend () -> T): T? = try {
    call()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
