package app.parchment.wear.stores.guidance

import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.outdoors.TrailWalk
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.routeLanePlans
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.Announcer
import app.parchment.lib.guidance.CadenceInput
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.GpsCadence
import app.parchment.lib.guidance.GuidanceEngine
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.SoundMode
import app.parchment.lib.guidance.announcementText
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.hasArrived
import app.parchment.lib.guidance.isSpoken
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.stepText
import app.parchment.lib.guidance.summarizeProgress
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.i18n.Translate
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchProgress
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.lib.watch.WatchStep
import app.parchment.lib.watch.routeGeometry
import app.parchment.lib.watch.thinLine
import app.parchment.lib.watch.watchCue
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import app.parchment.types.TimelineSegment
import app.parchment.wear.lib.guidance.BackToRoute
import app.parchment.wear.lib.guidance.BatteryLevel
import app.parchment.wear.lib.guidance.LocalTick
import app.parchment.wear.lib.guidance.backToRoute
import app.parchment.wear.lib.guidance.batteryLevel
import app.parchment.wear.lib.guidance.effectiveVoice
import app.parchment.wear.lib.guidance.localGuidanceState
import app.parchment.wear.lib.guidance.minFixIntervalMs
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the session needs from the watch: Android services in the app, fakes in tests. */
interface GuideDevice {
    /** Fixes every [intervalMs]; [settle] waits for an accurate first fix, as at the start of a trip. */
    fun startLocation(intervalMs: Long, settle: Boolean, onFix: (Fix) -> Unit)
    fun stopLocation()
    fun speak(text: String)
    fun stopSpeech()
    fun tap(cue: WatchCue)
    /** The leg from [from] to [to] in [mode]; null with no route, [IOException] with no connection. */
    suspend fun reroute(from: Coordinates, heading: Double?, to: Coordinates, mode: String): List<NavSegmentInput>?

    /** `/transit/departures` within 50 m of [at] from [fromMs]; throws with no connection. */
    suspend fun departures(at: Coordinates, fromMs: Double): List<NearbyDeparture>
}

/**
 * A trip to guide: the leg's segments, from the watch's own plan or a route the phone handed over. [segments] are the
 * plan's own, which transit stages need; a handed-over route has none.
 */
data class GuideTrip(
    val inputs: List<NavSegmentInput>,
    val destinationName: String?,
    val planId: String?,
    val startedAt: Long,
    val segments: List<TimelineSegment> = emptyList(),
    /** Backtrack's way back (31n): never rerouted by the server, never handed to the phone. */
    val retrace: Boolean = false,
    /** Heights along the trip, for the trip page's profile (31n). */
    val profile: RouteElevation? = null,
    /** Metres along the route already travelled, when picking a trip up part-way, so a route that doubles back matches ahead. */
    val startAlong: Double? = null,
)

/**
 * 31k: turn-by-turn run on the watch itself, a subset of the phone's `GuidanceStore` over the same engine. It publishes
 * 31c's [WatchGuidanceState], so the guidance screens render it as they render the phone's.
 */
class WatchGuidanceSession(
    private val scope: CoroutineScope,
    private val device: GuideDevice,
    private val t: Translate,
    private val metric: () -> Boolean,
    private val clock: (Long) -> String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Local(
        val state: WatchGuidanceState,
        val voice: VoiceMode,
        val lowBattery: Boolean,
        val backToRoute: BackToRoute?,
        val route: WatchRouteSteps,
        val tookOver: Boolean,
        /** A ride's times are the timetable's: no live departures answered. */
        val scheduled: Boolean = false,
        val profile: RouteElevation? = null,
        /** Metres along the trip so far. */
        val along: Double = 0.0,
        val retrace: Boolean = false,
        /** The step being travelled; the next maneuver is the one after it. */
        val stepIndex: Int = 0,
        /** The route and where the dot is on it, for the map's camera. */
        val nav: NavRoute? = null,
        val puck: PuckState? = null,
    )

    private val _state = MutableStateFlow<Local?>(null)
    val state: StateFlow<Local?> = _state.asStateFlow()

    private var trip: GuideTrip? = null
    private var route: NavRoute? = null
    private var bar: LiveProgress? = null
    private var lanePlans: Map<Int, LanePlan> = emptyMap()
    private var engine: GuidanceEngine? = null
    private var announcer: Announcer? = null
    private val cadence = GpsCadence()
    private var intervalMs = 0L
    private var ticker: Job? = null
    private var endTimer: Job? = null
    private var chosenVoice = VoiceMode.taps
    private var mutedFrom: VoiceMode? = null
    private var battery = BatteryLevel.Normal
    private var attempting = false
    private val rerouting get() = attempting && !offline
    private var offline = false
    private var lastRerouteAt = 0L
    private var arrived = false
    private var cue: WatchCue? = null
    private var cueCount = 0
    private var tookOver = false
    private var shared: WatchRouteSteps? = null
    private val transit = WatchTransitStages(scope, device, now)

    private val nowSec get() = now() / 1000.0

    val isActive: Boolean get() = trip != null
    val isRetrace: Boolean get() = trip?.retrace == true
    /** A walk mostly on paths and tracks, set when the trip starts, for Backtrack to record. */
    var isTrailWalk = false
        private set
    val mode: String get() = route?.segments?.firstOrNull()?.mode ?: "walking"

    val voice: VoiceMode get() = effectiveVoice(chosenVoice, battery)

    fun start(next: GuideTrip, voice: VoiceMode, tookOver: Boolean = false) {
        stopSession()
        trip = next
        chosenVoice = voice
        this.tookOver = tookOver
        arrived = false
        follow(next.inputs)
        next.startAlong?.let { engine?.relocate(it, nowSec) }
        isTrailWalk = route?.let(TrailWalk::matches) ?: false
        route?.let { transit.start(it, next.segments) }
        intervalMs = 0
        applyInterval(settle = true)
        ticker = scope.launch {
            while (true) {
                tick()
                delay(TICK_MS)
            }
        }
    }

    fun setVoice(next: VoiceMode) {
        chosenVoice = next
        mutedFrom = null
        if (next != VoiceMode.all) device.stopSpeech()
        publish()
    }

    /** Mute on the trip page: silent for this trip, and back to what it was. */
    fun toggleMute() {
        if (chosenVoice == VoiceMode.off) setVoice(mutedFrom ?: VoiceMode.taps)
        else {
            val was = chosenVoice
            setVoice(VoiceMode.off)
            mutedFrom = was
        }
    }

    fun setBattery(percent: Int?) {
        val level = batteryLevel(percent)
        if (level == battery) return
        battery = level
        if (voice != VoiceMode.all) device.stopSpeech()
        applyInterval(settle = false)
        publish()
    }

    val batteryLevel: BatteryLevel get() = battery

    /** End on the watch, the ongoing activity or the phone's banner. */
    fun end() = stop()

    /** Stops without a word, as when guidance moves to the phone. */
    fun stop() {
        stopSession()
        _state.value = null
    }

    fun progress(): WatchProgress? {
        if (route == null) return null
        val puck = engine?.sample(nowSec)
        return WatchProgress(0, puck?.stepIndex ?: 0, puck?.s ?: 0.0)
    }

    /** What to keep so the trip can pick up again after the app is stopped. */
    fun saved(): SavedTrip? {
        val trip = trip ?: return null
        val route = shared ?: return null
        val along = engine?.sample(nowSec)?.s
        return SavedTrip(route, trip.destinationName, trip.planId, trip.startedAt, chosenVoice, now(), trip.retrace, trip.profile, along)
    }

    /** What the phone needs to take this trip over without asking the server. */
    fun handoff(): WatchCommand.Handoff? {
        val trip = trip ?: return null
        val route = shared ?: return null
        return WatchCommand.Handoff(route, trip.planId, progress() ?: WatchProgress(), voice == VoiceMode.off, voice, trip.startedAt)
    }

    private fun stopSession() {
        ticker?.cancel()
        ticker = null
        endTimer?.cancel()
        endTimer = null
        device.stopLocation()
        device.stopSpeech()
        transit.stop()
        trip = null
        route = null
        bar = null
        lanePlans = emptyMap()
        engine = null
        announcer = null
        shared = null
        cue = null
        attempting = false
        offline = false
        mutedFrom = null
    }

    private fun follow(inputs: List<NavSegmentInput>) {
        val built = buildNavRoute(inputs)
        route = built
        bar = liveProgress(built.segments)
        lanePlans = routeLanePlans(built)
        trip = trip?.copy(inputs = inputs)
        engine?.setRoute(built) ?: run { engine = GuidanceEngine(built) }
        announcer?.setRoute(built) ?: run { announcer = Announcer(built, inputs.lastOrNull()?.geometry?.lastOrNull()) }
        cadence.reset()
        transit.place(built)
        shared = sharedRoute(built, inputs)
        if (!arrived) announcer?.start()?.let { announce(it) }
    }

    private fun sharedRoute(built: NavRoute, inputs: List<NavSegmentInput>): WatchRouteSteps {
        val id = "watch-${trip?.planId ?: trip?.startedAt}-${cueCount++}"
        val steps = built.steps.map { WatchStep(it.kind.id, stepText(it.instruction, t), it.instruction.distance, it.instruction.exitNumber) }
        val line = thinLine(built.points.map { listOf(it.lng, it.lat) })
        val base = WatchRouteSteps(id, steps, line, trip?.planId)
        return base.copy(geometry = routeGeometry(inputs, { base.copy(geometry = it).let(WatchCodec::steps) }))
    }

    private fun applyInterval(settle: Boolean) {
        val route = route ?: return
        val puck = engine?.sample(nowSec)
        val mode = puck?.let { travelModeAt(route, it.s) } ?: route.segments.firstOrNull()?.mode ?: "walking"
        val next = maxOf(cadence.interval.toLong(), minFixIntervalMs(mode, battery))
        if (next == intervalMs && !settle) return
        intervalMs = next
        engine?.setFixInterval(next.toDouble())
        device.startLocation(next, settle) { fix -> engine?.pushFix(fix, nowSec) }
    }

    private fun tick() {
        val route = route ?: return
        val engine = engine ?: return
        if (arrived) return
        val puck = engine.sample(nowSec)
        if (puck == null) return publish()
        val summary = summarizeProgress(route, puck, trip?.inputs.orEmpty().map { it.duration ?: 0.0 })
        cadence.update(CadenceInput(nowSec, puck.snapped && !rerouting, travelModeAt(route, puck.s), puck.speed, summary.distanceToNext, null))
        applyInterval(settle = false)
        transit.track(puck)?.let(::announce)
        if (puck.snapped) {
            offline = false
            if (!transit.holdsTurns) announcer?.update(puck)?.forEach(::announce)
        }
        if (hasArrived(route, puck, engine.diagnostics.lastFix, nowSec)) return arrive(puck)
        if (!puck.snapped && trip?.retrace == true) offline = true
        if (!puck.snapped && !attempting && !transit.holdsTurns && trip?.retrace != true) scope.launch { reroute(route, puck) }
        publish(puck)
    }

    private fun arrive(puck: PuckState) {
        arrived = true
        device.stopLocation()
        publish(puck)
        endTimer = scope.launch {
            delay(ARRIVED_END_MS)
            stop()
        }
    }

    private suspend fun reroute(from: NavRoute, puck: PuckState) {
        if (now() - lastRerouteAt < REROUTE_MIN_INTERVAL_MS) return
        val inputs = trip?.inputs ?: return
        val index = segmentAt(from, puck.s)?.index ?: 0
        val segment = inputs.getOrNull(index) ?: return
        val destination = segment.geometry.lastOrNull() ?: return
        val fix = engine?.diagnostics?.lastFix ?: return
        attempting = true
        if (!offline) announce(Announcement.Reroute)
        publish(puck)
        try {
            val fresh = device.reroute(fix.position, fix.heading, destination, segment.mode)
            offline = false
            if (fresh != null && route === from) {
                device.stopSpeech()
                transit.rerouted(index, fresh)
                follow(fresh + inputs.drop(index + 1))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            offline = true
        } finally {
            attempting = false
            lastRerouteAt = now()
            publish()
        }
    }

    private fun announce(announcement: Announcement) {
        val id = "${now()}-${cueCount++}"
        cue = watchCue(announcement, id)
        val sound = voice
        if (sound == VoiceMode.off) return
        cue?.let(device::tap)
        if (sound == VoiceMode.all && isSpoken(SoundMode.All, announcement)) device.speak(announcementText(announcement, metric(), t))
    }

    private fun publish(puck: PuckState? = engine?.sample(nowSec)) {
        val route = route ?: return
        val trip = trip ?: return
        val summary = puck?.let { summarizeProgress(route, it, trip.inputs.map { input -> input.duration ?: 0.0 }) }
        val state = localGuidanceState(
            LocalTick(route, puck, summary, trip.destinationName, voice, rerouting, arrived, cue, metric(), now(), transit.stage, transit.ride, bar, lanePlans),
            t, clock,
        )
        val back = if (offline && puck != null && !puck.snapped) engine?.diagnostics?.lastFix?.let { backToRoute(route, it.position, puck.s) } else null
        _state.value = Local(
            state, voice, battery != BatteryLevel.Normal, back, shared ?: return, tookOver, transit.stage != null && transit.live == false,
            trip.profile, puck?.s ?: 0.0, trip.retrace, puck?.stepIndex ?: 0, route, puck,
        )
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val REROUTE_MIN_INTERVAL_MS = 10_000L
        const val ARRIVED_END_MS = 8_000L
    }
}
