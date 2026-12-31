package app.parchment.stores.guidance

import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.directions.HeadingSources
import app.parchment.lib.directions.travellerHeading
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.Announcer
import app.parchment.lib.guidance.CadenceInput
import app.parchment.lib.guidance.CompassReading
import app.parchment.lib.guidance.CadenceRide
import app.parchment.lib.guidance.Cardinal
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.GpsCadence
import app.parchment.lib.guidance.GuidanceEngine
import app.parchment.lib.guidance.Handoff
import app.parchment.lib.guidance.JoinPlan
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PRECISE_INTERVAL_MS
import app.parchment.lib.guidance.PositionFix
import app.parchment.lib.guidance.ProgressSummary
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.RoadLabel
import app.parchment.lib.guidance.RouteSegment
import app.parchment.lib.guidance.SoundMode
import app.parchment.lib.guidance.TravelPose
import app.parchment.lib.guidance.TurnAroundWatch
import app.parchment.lib.guidance.AnnouncedRide
import app.parchment.lib.guidance.RideStop
import app.parchment.lib.guidance.TransitSegmentInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.isPressingTransitEvent
import app.parchment.lib.guidance.rideStops
import app.parchment.lib.guidance.stageEvent
import app.parchment.lib.guidance.transitAnnouncement
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.announcementText
import app.parchment.lib.guidance.unrepeated
import app.parchment.lib.guidance.DrivingSpeed
import app.parchment.lib.location.FixGate
import app.parchment.lib.location.moved
import app.parchment.lib.guidance.spokenRoadNumbers
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.cardinal
import app.parchment.lib.guidance.dueHandoff
import app.parchment.lib.guidance.handoffSegment
import app.parchment.lib.guidance.handoffTransition
import app.parchment.lib.guidance.hasArrived
import app.parchment.lib.guidance.isSpoken
import app.parchment.lib.guidance.isUrgent
import app.parchment.lib.guidance.joinPlan
import app.parchment.lib.guidance.legDestination
import app.parchment.lib.guidance.legSegments
import app.parchment.lib.guidance.navSegmentInput
import app.parchment.lib.guidance.navigationSpeechRate
import app.parchment.lib.guidance.nextNavigableLeg
import app.parchment.lib.guidance.puckOrigin
import app.parchment.lib.guidance.roadLabel
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.slowDuration
import app.parchment.lib.guidance.smoothedBearingAt
import app.parchment.lib.guidance.speechDelivery
import app.parchment.lib.guidance.speechDuration
import app.parchment.lib.guidance.speechWindow
import app.parchment.lib.guidance.spliceReroute
import app.parchment.lib.guidance.localReroutePatch
import app.parchment.lib.guidance.matchToRoute
import app.parchment.lib.guidance.REROUTE_LEAD_SECONDS
import app.parchment.lib.guidance.localRerouteRequest
import app.parchment.types.StreetsPackage
import app.parchment.lib.guidance.summarizeTrip
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.geo.countryName
import app.parchment.lib.guidance.LaneWatch
import app.parchment.lib.guidance.RoadGlyph
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.destinationSide
import app.parchment.lib.guidance.endsAtHome
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.guidance.StationSwitch
import app.parchment.lib.guidance.switchStation
import app.parchment.lib.guidance.instructions.RichSource
import app.parchment.lib.guidance.instructions.speechFor
import app.parchment.lib.i18n.Translate
import app.parchment.lib.preferences.forMode
import app.parchment.lib.preferences.runPaceFactor
import app.parchment.services.guidance.TransitGuidanceService
import app.parchment.lib.guidance.canReroute
import app.parchment.services.speech.SpeechOptions
import app.parchment.stores.preferences.NavigationPreferencesStore
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

enum class GuidanceStatus(val id: String) { Navigating("navigating"), Rerouting("rerouting"), Arrived("arrived"), Away("away") }

data class TurnAroundCue(val heading: Cardinal, val road: String?)

data class GuidanceProgress(val puck: PuckState, val summary: ProgressSummary, val turnAround: TurnAroundCue?)

/** How a session ended, by End or by itself, so the app can show what End shows: the destination or the trip. */
data class GuidanceEnded(val arrived: Boolean, val destination: JsonObject?, val trip: TripOption?)

data class GuidanceState(
    val trip: TripOption? = null,
    val legIndex: Int = 0,
    val route: NavRoute? = null,
    val segments: List<TimelineSegment> = emptyList(),
    val status: GuidanceStatus = GuidanceStatus.Navigating,
    val progress: GuidanceProgress? = null,
    val handoff: Handoff? = null,
    /** The system turned location off mid-route. */
    val locationOff: Boolean = false,
    /** The foreground service couldn't start, so guidance stops with the app. */
    val backgroundUnavailable: Boolean = false,
    /** Battery Saver turns GPS off with the screen. Shown once per session. */
    val batterySaverNotice: Boolean = false,
    val completedLegs: Map<String, Int> = emptyMap(),
    /** Where the rider is on a transit ride: to the stop, waiting, aboard or past the plan (`transit`). */
    val transit: TransitStage? = null,
    /** Lanes for each step whose approach has tagged or painted arrows. */
    val lanePlans: Map<Int, LanePlan> = emptyMap(),
    /** Premium's richer banner, steps and speech, read once when the leg starts. */
    val richGuidance: Boolean = false,
    /** The rest of the leg after a stop added mid-trip, followed once the stop is reached. */
    val continuation: List<TimelineSegment>? = null,
    /** Free roam, following the path ahead as [route]. */
    val roam: Roam? = null,
    /** The leg began as a roam in this mode, which arriving offers to go back to. */
    val keepGoing: FreeMode? = null,
    /** Segments travelled before a reshape dropped them from [segments], for the live timeline. */
    val passedSegments: List<TimelineSegment> = emptyList(),
) {
    val isActive: Boolean get() = route != null || roam != null
    val signalLost: Boolean get() = progress?.puck?.estimated == true
    val destination: JsonObject? get() = segments.lastOrNull()?.end
    val destinationLabel: String? get() = legDestination(segments)
    val nextLeg: Int? get() = if (continuation != null) legIndex else trip?.let { nextNavigableLeg(it, legIndex) }
    val travelMode: String get() = route?.let { r -> travelModeAt(r, progress?.puck?.s ?: 0.0) } ?: roam?.mode?.id ?: "driving"
}

/** What the store needs from the device; Android services in the app, fakes in tests. */
interface GuidanceDevice {
    val isForeground: Boolean
    val metric: Boolean
    val locale: String
    fun startLocation(intervalMs: Long, onFix: (Fix) -> Unit, onAvailability: (Boolean) -> Unit)
    fun stopLocation()
    fun startMotion(background: Boolean, driving: Boolean, onSample: (app.parchment.lib.guidance.MotionSample) -> Unit)
    fun stopMotion()
    fun speak(text: String, options: SpeechOptions)
    fun stopSpeech()
    fun releaseSpeech()
    fun haptic()
    /** Starts the foreground service; false when the system refuses it. */
    fun startBackground(): Boolean
    fun stopBackground()
    val gpsOffWithScreen: Boolean
    fun compass(): CompassReading
    suspend fun reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String, preferences: JsonObject?): JsonObject?
    /** The driving graph around [geometry] (`POST /offline/corridor`), or null without one. */
    suspend fun corridor(geometry: List<Coordinates>): StreetsPackage? = null
    fun saveSnapshot(snapshot: GuidanceSnapshot?)
    /** The device's last position before guidance asked for any. */
    fun lastKnownFix(): Fix? = null

    /** Keeps the processor running with the screen off, so motion and the guidance tick go on without fixes. */
    fun keepAwake(awake: Boolean) = Unit
}

private const val PROGRESS_INTERVAL_MS = 250L
private const val KNOWN_FIX_MAX_AGE_S = 120.0
private const val BACKGROUND_INTERVAL_MS = 1_000L
private const val REROUTE_MIN_INTERVAL_MS = 10_000L
private const val CORRIDOR_CHECK_MS = 30_000L
/** Maximum distance from a fresh route before a reply is too stale to show. */
private const val SERVER_ROUTE_REACH_METRES = 60.0
private const val START_BEARING_WINDOW = 20.0
private const val AUTO_END_MS = 8_000L
/** A native constant: how long arrived guidance waits for Continue before it ends. */
private const val LEG_END_WAIT_MS = 15 * 60_000L
private const val LOCATION_OFF_END_MS = 30 * 60_000L
private const val WALKING_BACKGROUND_INTERVAL_MS = 2_000L

/**
 * The web's `guidance.store` for route trips, at app scope so it runs with no view: the engine, progress every 250 ms
 * (1 s in the background), announcements, rerouting, handoffs and arrival; free roam in [roaming], transit stages in [transit].
 */
class GuidanceStore(
    private val scope: CoroutineScope,
    private val device: GuidanceDevice,
    private val preferences: NavigationPreferencesStore,
    private val t: Translate,
    transitService: TransitGuidanceService? = null,
    private val premium: () -> Boolean = { false },
    private val home: () -> Coordinates? = { null },
    private val now: () -> Long = System::currentTimeMillis,
    rememberFreeMode: (FreeMode) -> Unit = {},
    private val tripStarted: (TripOption, List<TimelineSegment>) -> Unit = { _, _ -> },
    corridorWorker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _state = MutableStateFlow(GuidanceState())
    val state: StateFlow<GuidanceState> = _state.asStateFlow()

    private val _silentPrompts = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Prompts the voice would have spoken while it's muted, for a screen reader to announce instead. */
    val silentPrompts: SharedFlow<String> = _silentPrompts.asSharedFlow()

    private val _ended = MutableSharedFlow<GuidanceEnded>(extraBufferCapacity = 1)
    val ended: SharedFlow<GuidanceEnded> = _ended.asSharedFlow()

    private val _routeOffer = MutableStateFlow<RouteOfferEvent?>(null)

    /** The faster-route offer on show, so every screen guiding this session offers it and takes the answer from any. */
    val routeOffer: StateFlow<RouteOfferEvent?> = _routeOffer.asStateFlow()

    fun publishOffer(offer: RouteOfferEvent?) {
        _routeOffer.value = offer
    }

    private var engine: GuidanceEngine? = null
    private var announcer: Announcer? = null
    private var turnAroundWatch: TurnAroundWatch? = null
    private val cadence = GpsCadence()
    var fixIntervalMs = PRECISE_INTERVAL_MS.toLong()
        private set
    private var ticker: Job? = null
    private var endTimer: Job? = null
    private var locationOffTimer: Job? = null
    private var lastRerouteAt = 0L
    private var joined = false
    private var lastJoinFixAt: Double? = null
    private var settledHandoffs = mutableSetOf<Int>()
    private var slowSec = 0.0
    private var startedAt = 0L
    private var batterySaverShown = false
    private var mutedFrom: SoundMode? = null
    private var transitInputs: List<TransitSegmentInput> = emptyList()
    private var rides: List<List<RideStop>?> = emptyList()
    private var furthestS = 0.0
    private val spokenTransit = mutableSetOf<String>()
    private var laneWatch: LaneWatch? = null
    private var headingHome = false
    private var arrivalSide: RoadSide? = null
    private var lastFix: Fix? = null
    private val fixGate = FixGate()
    private val drivingSpeed = DrivingSpeed()
    private val _measuredSpeed = MutableStateFlow<Double?>(null)
    val measuredSpeed: StateFlow<Double?> = _measuredSpeed.asStateFlow()
    private val corridor = TripCorridor(scope, device::corridor, corridorWorker)
    private var corridorCheckedAt = 0L

    val transit = TransitGuidance(scope, transitService, object : TransitHost {
        override val engine get() = this@GuidanceStore.engine
        override val state get() = _state.value
        override val inputs get() = transitInputs
        override val rides get() = this@GuidanceStore.rides
        override var furthestS
            get() = this@GuidanceStore.furthestS
            set(value) { this@GuidanceStore.furthestS = value }
        override val runPace get() = runPaceFactor(preferences.routing.value)
        override fun announce(announcement: Announcement, s: Double) = this@GuidanceStore.announce(announcement, s)
        override fun replace(segments: List<TimelineSegment>) = reshape(segments)
        override fun forgetSpoken(predicate: (String) -> Boolean) {
            spokenTransit.removeAll(predicate)
        }
        override fun keepAwake(awake: Boolean) = device.keepAwake(awake)
    }, t, now)

    val roaming = RoamSession(scope, object : RoamHost {
        override val state get() = _state.value
        override val engine get() = this@GuidanceStore.engine
        override val lastFix get() = this@GuidanceStore.lastFix
        override fun update(transform: (GuidanceState) -> GuidanceState) = _state.update(transform)
        override fun follow(line: NavRoute) = followHorizon(line)
        override fun announce(announcement: Announcement, s: Double) = this@GuidanceStore.announce(announcement, s)
        override suspend fun reroute(from: RoamOrigin, destination: Coordinates, mode: FreeMode) =
            device.reroute(from.position, from.heading, from.speed, destination, mode.id, preferences.routing.value.forMode(mode.id))
        override fun guide(trip: TripOption, mode: FreeMode) {
            start(trip, 0)
            _state.update { it.copy(keepGoing = mode) }
            lastFix?.let { engine?.pushFix(it, nowSec) }
        }
    }, now, rememberFreeMode)

    private val nowSec get() = now() / 1000.0

    /** The engine's puck now, for drawing a frame; null while nothing is guided. */
    fun samplePuck(): PuckState? = engine?.sample(nowSec)

    /** The latest usable fix, for its course. */
    fun lastFix(): Fix? = engine?.diagnostics?.lastFix

    fun legToStart(trip: TripOption): Int? = nextNavigableLeg(trip, _state.value.completedLegs[trip.id] ?: -1)

    /** Guides [leg] of [trip], or [segments] when resuming it as last replanned; call only from a visible Start tap. */
    fun start(trip: TripOption, leg: Int, segments: List<TimelineSegment>? = null) {
        if (_state.value.isActive) stopSession()
        fixGate.reset()
        startedAt = now()
        lastFix = recentKnownFix()
        drivingSpeed.reset()
        lastFix?.let { drivingSpeed.gps(it, nowSec) }
        _measuredSpeed.value = drivingSpeed.value(nowSec)
        val background = device.startBackground()
        _state.update {
            it.copy(
                trip = trip, legIndex = leg, backgroundUnavailable = !background, batterySaverNotice = false, locationOff = false, richGuidance = premium(),
                continuation = null, roam = null, keepGoing = null, passedSegments = emptyList(),
            )
        }
        batterySaverShown = false
        val guided = segments ?: legSegments(trip, leg)
        tripStarted(trip, guided)
        follow(transit.staged(guided))
        startSensors()
        startTicker()
        saveSnapshot()
    }

    /** Guidance with no destination along whatever road is ahead; call only from a visible tap. */
    fun startRoam(mode: FreeMode) {
        if (_state.value.isActive) stopSession()
        fixGate.reset()
        startedAt = now()
        lastFix = recentKnownFix()
        drivingSpeed.reset()
        lastFix?.let { drivingSpeed.gps(it, nowSec) }
        _measuredSpeed.value = drivingSpeed.value(nowSec)
        val background = device.startBackground()
        batterySaverShown = false
        _state.update { GuidanceState(completedLegs = it.completedLegs, backgroundUnavailable = !background, roam = Roam(mode, now())) }
        fixIntervalMs = PRECISE_INTERVAL_MS.toLong()
        startSensors()
        startTicker()
        roaming.begin(mode)
    }

    /** The car's speedometer, which carries the puck through a tunnel at the car's real speed. */
    fun carSpeed(speed: Double, ageSec: Double = 0.0) {
        if (!_state.value.isActive || _state.value.travelMode != "driving") return
        val time = nowSec
        val at = time - ageSec
        if (drivingSpeed.vehicle(at, speed, time)) engine?.pushCarSpeed(at, speed)
    }

    /** The system's last fix, when recent enough to place the puck before the first fresh one arrives. */
    private fun recentKnownFix(): Fix? = device.lastKnownFix()?.takeIf { nowSec - it.t <= KNOWN_FIX_MAX_AGE_S }

    private fun startTicker() {
        ticker = scope.launch {
            while (true) {
                _measuredSpeed.value = drivingSpeed.value(nowSec)
                refreshProgress()
                delay(if (device.isForeground) PROGRESS_INTERVAL_MS else BACKGROUND_INTERVAL_MS)
            }
        }
    }

    private fun followHorizon(line: NavRoute) {
        val current = engine
        if (current != null) current.setRoute(line)
        else engine = GuidanceEngine(line).also { created ->
            created.setFixInterval(fixIntervalMs.toDouble())
            lastFix?.let { created.pushFix(it, nowSec) }
        }
        _state.update { it.copy(route = line) }
    }

    /** End, Done or the notification's End: stops and reports where to go next. */
    fun end() {
        val s = _state.value
        if (s.isActive) end(arrived = s.status == GuidanceStatus.Arrived && s.nextLeg == null)
    }

    /** Stops without reporting an end, for a caller that goes somewhere itself. */
    fun stop() {
        stopSession()
        _state.update { GuidanceState(completedLegs = it.completedLegs) }
    }

    private fun stopSession() {
        _routeOffer.value = null
        ticker?.cancel()
        ticker = null
        endTimer?.cancel()
        endTimer = null
        locationOffTimer?.cancel()
        locationOffTimer = null
        device.stopLocation()
        device.stopMotion()
        device.keepAwake(false)
        device.releaseSpeech()
        device.stopBackground()
        device.saveSnapshot(null)
        corridor.clear()
        transit.stop()
        engine = null
        lastFix = null
        drivingSpeed.reset()
        _measuredSpeed.value = null
        laneWatch = null
        announcer = null
        turnAroundWatch = null
        mutedFrom = null
    }

    /** Arrived at a leg with another to go: guides the next one. */
    fun startNextLeg() {
        val s = _state.value
        s.continuation?.let { rest ->
            endTimer?.cancel()
            _state.update { it.copy(continuation = null) }
            follow(rest)
            return saveSnapshot()
        }
        val trip = s.trip ?: return
        val leg = s.nextLeg ?: return
        start(trip, leg)
    }

    fun settleHandoff() {
        _state.value.handoff?.let { settledHandoffs += it.from }
        _state.update { it.copy(handoff = null) }
    }

    /** The service couldn't go to the foreground after all, so guidance runs only while the app is open. */
    fun backgroundRefused() = _state.update { it.copy(backgroundUnavailable = true) }

    fun dismissBatterySaverNotice() = _state.update { it.copy(batterySaverNotice = false) }

    fun cycleSound() {
        val mode = _state.value.travelMode
        preferences.updateGuidance { it.cycleSoundMode(mode) }
        device.stopSpeech()
    }

    /** The notification's Mute / Unmute: this mode's sound between Silent and what it was. */
    fun toggleMute() {
        val mode = _state.value.travelMode
        val current = preferences.guidance.value.soundMode(mode)
        val next = if (current == SoundMode.Silent) mutedFrom ?: SoundMode.All else SoundMode.Silent
        if (current != SoundMode.Silent) mutedFrom = current
        preferences.updateGuidance { it.withSoundMode(mode, next) }
        device.stopSpeech()
    }

    val isMuted: Boolean get() = preferences.guidance.value.soundMode(_state.value.travelMode) == SoundMode.Silent

    /** Called when the app comes back to the front: the fix rate and sensors go back to what drawing needs. */
    fun foregrounded() {
        if (!_state.value.isActive) return
        startSensors()
        refreshProgress()
    }

    fun backgrounded() {
        if (!_state.value.isActive) return
        startSensors()
        if (device.gpsOffWithScreen && !batterySaverShown) {
            batterySaverShown = true
            _state.update { it.copy(batterySaverNotice = true) }
        }
    }

    private fun startSensors() {
        applyInterval(fixIntervalMs)
        device.startMotion(background = !device.isForeground, driving = _state.value.travelMode == "driving") { sample ->
            engine?.pushMotion(sample)
            transit.pushMotion(sample)
        }
    }

    /** The gate knows how cars move; a ride's estimate and a walk's own filter want even the rough fixes it turns away. */
    private fun plausible(fix: Fix): Boolean {
        if (_state.value.travelMode == "driving") {
            if (engine?.frozenFix(fix, nowSec) == true) return false
            return fixGate.push(fix).moved
        }
        fixGate.reset()
        return true
    }

    private fun applyInterval(ms: Long) {
        fixIntervalMs = ms
        engine?.setFixInterval(ms.toDouble())
        val walkingInBackground = !device.isForeground && _state.value.travelMode == "walking"
        val interval = if (walkingInBackground) maxOf(ms, WALKING_BACKGROUND_INTERVAL_MS) else ms
        device.startLocation(interval, onFix = { fix ->
            if (!plausible(fix)) return@startLocation
            if (_state.value.locationOff && nowSec - fix.t in -0.25..4.0) locationAvailability(true)
            lastFix = fix
            if (_state.value.travelMode == "driving") {
                drivingSpeed.gps(fix, nowSec)
                _measuredSpeed.value = drivingSpeed.value(nowSec)
            }
            val current = engine ?: return@startLocation
            val wasOff = current.isOffRoute
            current.pushFix(fix, nowSec)
            // The phone may be asleep while Auto is visible. Do not wait for
            // its next background UI tick to verify or react to a departure.
            if (_state.value.roam == null && _state.value.travelMode == "driving" &&
                (current.isOffRoute != wasOff || (current.needsRouteConfirmation && fixIntervalMs > PRECISE_INTERVAL_MS))) {
                scope.launch { if (engine === current) refreshProgress() }
            }
        }, onAvailability = ::locationAvailability)
    }

    private fun locationAvailability(available: Boolean) {
        locationOffTimer?.cancel()
        locationOffTimer = null
        _state.update { it.copy(locationOff = !available) }
        if (available) {
            joined = false
            lastJoinFixAt = null
        } else {
            locationOffTimer = scope.launch {
                delay(LOCATION_OFF_END_MS)
                end(arrived = false)
            }
        }
    }

    private fun follow(parts: List<TimelineSegment>) {
        device.stopSpeech()
        val route = buildNavRoute(parts.map(::navSegmentInput))
        engine = GuidanceEngine(route).also { created -> lastFix?.let { created.pushFix(it, nowSec) } }
        val lanes = LaneWatch(route).also { laneWatch = it }
        _state.update {
            it.copy(route = route, segments = parts, progress = null, status = GuidanceStatus.Navigating, handoff = null, transit = null, lanePlans = lanes.plans)
        }
        placeRides(route, parts)
        furthestS = 0.0
        spokenTransit.clear()
        transit.reset()
        lastRerouteAt = 0
        joined = false
        lastJoinFixAt = null
        settledHandoffs = mutableSetOf()
        slowSec = 0.0
        turnAroundWatch = TurnAroundWatch()
        cadence.reset()
        fixIntervalMs = PRECISE_INTERVAL_MS.toLong()
        val end = parts.lastOrNull()?.geometry?.lastOrNull()
        headingHome = endsAtHome(end, home())
        arrivalSide = destinationSide(route, end)
        val regionName = if (_state.value.richGuidance) { code: String -> countryName(code, device.locale) } else null
        warned.clear()
        announcer = Announcer(route, end, speechSeconds = { announcement, available ->
            val text = speechText(announcement)
            val moving = (_state.value.progress?.puck?.speed ?: 0.0) > 0.5
            val rate = navigationSpeechRate(text, preferences.speech.value.rate, available.takeIf { preferences.guidance.value.adaptiveSpeech && moving })
            speechDuration(text, rate)
        }, regionName = regionName)
        announcer?.start()?.let { announce(it, 0.0) }
        corridor.clear()
        corridor.follow(route, 0.0)
        corridorCheckedAt = now()
    }

    private fun refreshProgress() {
        if (_state.value.roam != null) return roaming.refresh()
        val route = _state.value.route ?: return
        val engine = engine ?: return
        if (_state.value.status == GuidanceStatus.Arrived) return
        val puck = engine.sample(nowSec) ?: return
        val durations = _state.value.segments.map { it.duration }
        val summary = summarizeTrip(route, puck, transitInputs, durations, now().toDouble())
        if (puck.estimated && travelModeAt(route, puck.s) == "driving") {
            // The estimate is for display only. It cannot confirm a turn, a leg change or a departure.
            _state.update { it.copy(progress = GuidanceProgress(puck, summary, null)) }
            updateCadence(route, puck, summary.distanceToNext)
            return
        }
        if (!joined) checkJoin()
        val status = _state.value.status
        val turnAround = if (puck.snapped && status != GuidanceStatus.Away) updateTurnAround(route, puck) else null
        _state.update { it.copy(progress = GuidanceProgress(puck, summary, turnAround)) }
        updateCadence(route, puck, summary.distanceToNext)
        if (status == GuidanceStatus.Away || _state.value.locationOff) return
        if (puck.snapped) updateHandoff(route, puck)
        if (rides.any { it != null }) updateTransit(route, puck)
        if (now() - corridorCheckedAt > CORRIDOR_CHECK_MS) {
            corridorCheckedAt = now()
            corridor.follow(route, puck.s)
        }
        if (puck.snapped && !transit.mutesTurns(_state.value.transit)) announcer?.update(puck)?.forEach { announce(it, puck.s) }
        if (hasArrived(route, puck, engine.diagnostics.lastFix, nowSec)) arrive()
        else if (!puck.snapped && !transit.holdsReroute(_state.value.transit)) scope.launch {
            if (_state.value.route === route && engine.isOffRoute) reroute(automatic = true)
        }
    }

    private fun updateTurnAround(route: NavRoute, puck: PuckState): TurnAroundCue? {
        val watch = turnAroundWatch ?: return null
        val fix = engine?.diagnostics?.lastFix
        val compass = device.compass()
        val heading = travellerHeading(HeadingSources(fix?.heading, fix?.speed, compass.heading, compass.accuracy))
        val routeBearing = smoothedBearingAt(route, puck.s, START_BEARING_WINDOW)
        val raised = watch.update(TravelPose(travelModeAt(route, puck.s), fix?.speed, heading, routeBearing, puck.s, nowSec))
        if (!watch.active) return null
        val road = roadLabel(route, puck.s)
        val cue = TurnAroundCue(cardinal(routeBearing), (road as? RoadLabel.Named)?.name)
        if (raised) announce(Announcement.TurnAround(cue.heading, cue.road), puck.s)
        return cue
    }

    private fun updateCadence(route: NavRoute, puck: PuckState, distanceToManeuver: Double?) {
        val interval = cadence.update(
            CadenceInput(
                t = nowSec,
                tracking = puck.snapped && !puck.estimated && engine?.needsRouteConfirmation != true && _state.value.status == GuidanceStatus.Navigating,
                mode = travelModeAt(route, puck.s),
                speed = puck.speed,
                distanceToManeuver = distanceToManeuver,
                ride = (_state.value.transit as? TransitStage.Riding)?.let { CadenceRide(it.stopsLeft, it.remaining) },
            ),
        ).toLong()
        if (interval != fixIntervalMs) applyInterval(interval)
    }

    private fun checkJoin() {
        val fix = engine?.diagnostics?.lastFix ?: return
        if (fix.t == lastJoinFixAt) return
        lastJoinFixAt = fix.t
        val segments = _state.value.segments.map { RouteSegment(it.mode, it.geometry) }
        when (val plan = joinPlan(segments, PositionFix(fix.position, fix.accuracy))) {
            is JoinPlan.Away -> _state.update { it.copy(status = GuidanceStatus.Away) }
            is JoinPlan.Join -> {
                settleJoined()
                scope.launch { reroute(plan.segmentIndex, fix) }
            }
            JoinPlan.OnRoute -> settleJoined()
        }
    }

    private fun settleJoined() {
        joined = true
        if (_state.value.status == GuidanceStatus.Away) _state.update { it.copy(status = GuidanceStatus.Navigating) }
    }

    private fun updateHandoff(route: NavRoute, puck: PuckState) {
        slowSec = slowDuration(slowSec, puck.speed, PROGRESS_INTERVAL_MS / 1000.0)
        val segments = _state.value.segments.map(::handoffSegment)
        val transition = handoffTransition(_state.value.handoff, dueHandoff(route, puck.s, segments, slowSec), settledHandoffs)
        transition.settle?.let {
            settledHandoffs += it
            _state.update { s -> s.copy(handoff = null) }
        }
        transition.show?.let { shown ->
            _state.update { it.copy(handoff = shown) }
            announce(Announcement.Handoff(shown), puck.s)
        }
    }

    private fun placeRides(route: NavRoute, parts: List<TimelineSegment>) {
        transitInputs = parts.map(::transitSegmentInput)
        rides = transitInputs.mapIndexed { i, segment -> if (segment.mode == "transit") rideStops(route, i, segment) else null }
    }

    /** The web's `updateTransit`: the stage from the furthest point reached, and its prompt once per stage. */
    private fun updateTransit(route: NavRoute, puck: PuckState) {
        if (puck.snapped && engine?.holding != true) furthestS = maxOf(furthestS, puck.s)
        val nowMs = now().toDouble()
        val stage = transit.track(route, puck.copy(s = maxOf(puck.s, furthestS)), nowMs)
        _state.update { it.copy(transit = stage) }
        transit.settle(route, stage, puck, nowMs)
        val event = stage?.let(::stageEvent) ?: return
        if (!spokenTransit.add("${stage.segmentIndex}:${event.id}")) return
        val segment = transitInputs.getOrNull(stage.segmentIndex)
        announce(transitAnnouncement(stage, event, segment?.let { AnnouncedRide(it.lineName, it.headsign, it.directionLabel) }, nowMs), puck.s)
        if (isPressingTransitEvent(event) && device.isForeground) device.haptic()
    }

    private fun arrive() {
        val trip = _state.value.trip
        _state.update { s ->
            s.copy(status = GuidanceStatus.Arrived, completedLegs = if (trip != null && s.continuation == null) s.completedLegs + (trip.id to s.legIndex) else s.completedLegs)
        }
        val final = _state.value.nextLeg == null
        endTimer?.cancel()
        endTimer = scope.launch {
            delay(if (final) AUTO_END_MS else LEG_END_WAIT_MS)
            end(arrived = final)
        }
    }

    private fun end(arrived: Boolean) {
        val s = _state.value
        _ended.tryEmit(GuidanceEnded(arrived, s.destination, s.trip))
        stop()
    }

    private suspend fun reroute(joinSegment: Int? = null, from: Fix? = null, automatic: Boolean = false) {
        val route = _state.value.route ?: return
        val puck = engine?.sample(nowSec) ?: return
        if (_state.value.status != GuidanceStatus.Navigating) return
        if (now() - lastRerouteAt < REROUTE_MIN_INTERVAL_MS) return
        val index = joinSegment ?: segmentAt(route, puck.s)?.index ?: 0
        val segment = _state.value.segments.getOrNull(index) ?: return
        val destination = segment.geometry.lastOrNull() ?: return
        if (!canReroute(segment.mode)) return
        val missedTurn = automatic && segment.mode == "driving"
        val needsFix = (automatic || joinSegment != null) && segment.mode == "driving"
        if (needsFix && puck.estimated) return
        lastRerouteAt = now()
        device.stopSpeech()
        _state.update { it.copy(status = GuidanceStatus.Rerouting) }
        announce(Announcement.Reroute, puck.s)
        try {
            val patch = if (joinSegment == null) localReroute(route, index, segment, puck, destination) else null
            if (_state.value.route !== route || _state.value.status != GuidanceStatus.Rerouting) return
            if (needsFix && engine?.isLost(nowSec) != false) return
            if (missedTurn && engine?.isOffRoute != true) return
            val local = patch?.let { spliceReroute(_state.value.segments, index, it) }
                ?.takeIf { !missedTurn || stillOn(it.first(), projected = false) }
            if (local != null) {
                reshape(local)
                turnAroundWatch = TurnAroundWatch()
            }
            val shown = _state.value.route
            // On a missed turn the animated puck is still easing onto the
            // driver's street. Projecting it eight seconds along that partial
            // heading can start the replacement a block away on another road.
            val fix = from ?: if (missedTurn) lastFix() else null
            val origin = puckOrigin(puck)
            val fresh = device.reroute(
                position = fix?.position ?: origin.position,
                heading = if (fix != null) fix.heading else origin.heading,
                speed = if (fix != null) fix.speed else origin.speed,
                destination = destination,
                mode = segment.mode,
                preferences = preferences.routing.value.forMode(segment.mode),
            ) ?: return
            val expected = if (local != null) GuidanceStatus.Navigating else GuidanceStatus.Rerouting
            if (_state.value.route !== shown || _state.value.status != expected) return
            if (needsFix && engine?.isLost(nowSec) != false) return
            if (missedTurn && local == null && engine?.isOffRoute != true) return
            val next = spliceReroute(_state.value.segments, if (local != null) 0 else index, fresh)
            if ((local != null || missedTurn) && !stillOn(next.first(), projected = fix == null)) return
            reshape(next, keepSpeech = local != null)
            turnAroundWatch = TurnAroundWatch()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep guiding on the old or local route; the next off-route check retries.
        } finally {
            _state.update {
                if (it.route === route && it.status == GuidanceStatus.Rerouting) it.copy(status = GuidanceStatus.Navigating) else it
            }
        }
    }

    /** A reply may already be behind the driver, even without a local corridor. */
    private fun stillOn(segment: TimelineSegment, projected: Boolean): Boolean {
        val fix = engine?.diagnostics?.lastFix ?: return true
        val offset = matchToRoute(buildNavRoute(listOf(navSegmentInput(segment))), fix.position)?.offset ?: return false
        val lead = if (projected) REROUTE_LEAD_SECONDS * (fix.speed ?: 0.0) else 0.0
        return offset <= SERVER_ROUTE_REACH_METRES + lead
    }

    /** A driving reroute from the trip's corridor, at once and with no connection (14i). */
    private suspend fun localReroute(route: NavRoute, index: Int, segment: TimelineSegment, puck: PuckState, destination: Coordinates): JsonObject? {
        if (segment.mode != "driving") return null
        val navSegment = route.segments.getOrNull(index) ?: return null
        val fix = engine?.diagnostics?.lastFix
        val request = localRerouteRequest(
            route = route,
            segment = navSegment,
            plannedSeconds = navSegment.movingSec ?: segment.duration,
            fromS = puck.s,
            position = fix?.position ?: puck.position,
            heading = fix?.heading ?: puck.bearing,
            speed = fix?.speed ?: puck.speed,
            destination = destination,
        )
        val local = corridor.reroute(request) ?: return null
        return localReroutePatch(local, request, segment, t)
    }

    /** Plans the rest of the segment again from here, as after the driver changes what the route avoids. */
    fun replan() {
        lastRerouteAt = 0
        scope.launch { reroute() }
    }

    /** Takes a faster way to finish segment [index] (`POST /directions/alternatives`). */
    fun takeAlternative(index: Int, segment: JsonObject) {
        if (_state.value.segments.getOrNull(index) == null) return
        reshape(spliceReroute(_state.value.segments, index, segment))
        turnAroundWatch = TurnAroundWatch()
    }

    val stops = GuidanceStops(object : StopsHost {
        override val state get() = _state.value
        override fun samplePuck() = this@GuidanceStore.samplePuck()
        override suspend fun reroute(from: Coordinates, heading: Double?, speed: Double?, to: Coordinates, mode: String) =
            device.reroute(from, heading, speed, to, mode, preferences.routing.value.forMode(mode))
        override fun replace(segments: List<TimelineSegment>, continuation: List<TimelineSegment>?) {
            _state.update { it.copy(continuation = continuation) }
            reshape(segments)
        }
    })

    /** Heads for another bike share station: the segments meeting at [boundary] are replanned around it. */
    suspend fun switchDock(boundary: Int, station: StationSwitch): Boolean {
        val route = _state.value.route ?: return false
        val puck = engine?.sample(nowSec) ?: return false
        val segments = _state.value.segments
        val before = segments.getOrNull(boundary) ?: return false
        val after = segments.getOrNull(boundary + 1) ?: return false
        val end = after.geometry.lastOrNull() ?: return false
        val origin = puckOrigin(puck)
        val routing = preferences.routing.value
        val (into, outOf) = try {
            coroutineScope {
                val into = async { device.reroute(origin.position, origin.heading, origin.speed, station.location, before.mode, routing.forMode(before.mode)) }
                val outOf = async { device.reroute(station.location, null, null, end, after.mode, routing.forMode(after.mode)) }
                into.await() to outOf.await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        if (into == null || outOf == null || _state.value.route !== route) return false
        reshape(segments.take(boundary) + switchStation(segments, boundary, into, outOf, station))
        announce(Announcement.DockSwitch(station.name), puck.s)
        return true
    }

    /** How many of the leg's first segments, behind the traveller's, [next] leaves out: they're travelled, not replaced. */
    private fun droppedBehind(next: List<TimelineSegment>): Int {
        val state = _state.value
        val current = state.route?.let { route -> engine?.sample(nowSec)?.let { segmentAt(route, it.s)?.index } } ?: 0
        val kept = next.mapTo(HashSet()) { it.id }
        return state.segments.take(current).takeWhile { it.id !in kept }.size
    }

    /** Swaps in a replanned leg mid-guidance, keeping the announcer's progress. */
    private fun reshape(next: List<TimelineSegment>, keepSpeech: Boolean = false) {
        if (!keepSpeech) device.stopSpeech()
        val passed = droppedBehind(next)
        val route = buildNavRoute(next.map(::navSegmentInput))
        val lanes = LaneWatch(route).also { laneWatch = it }
        // A distance on the old line can land past the end of a shorter
        // replacement, e.g. halfway into the walk after choosing parking.
        engine?.setRoute(route)
        placeRides(route, next)
        val progress = engine?.sample(nowSec)?.let { puck ->
            GuidanceProgress(puck, summarizeTrip(route, puck, transitInputs, next.map { it.duration }, now().toDouble()), null)
        }
        _state.update {
            val status = if (it.status == GuidanceStatus.Rerouting) GuidanceStatus.Navigating else it.status
            it.copy(route = route, segments = next, progress = progress, status = status, handoff = null,
                lanePlans = lanes.plans, passedSegments = it.passedSegments + it.segments.take(passed))
        }
        announcer?.setRoute(route)
        corridor.follow(route, 0.0)
        warned.clear()
        cadence.reset()
        applyInterval(PRECISE_INTERVAL_MS.toLong())
        settledHandoffs = mutableSetOf()
        saveSnapshot()
    }

    /** Reads the painted arrows before the next driving turn once its tiles are in (`useLaneGuidance`); [read] answers later. */
    fun lookForLanes(read: (Coordinates, (List<RoadGlyph>) -> Unit) -> Unit) {
        val watch = laneWatch ?: return
        val summary = _state.value.progress?.summary ?: return
        val next = summary.next ?: return
        val distance = summary.distanceToNext ?: return
        val at = watch.lookAt(next, distance, now()) ?: return
        read(at) { glyphs -> if (laneWatch === watch && watch.settle(next, at, glyphs)) _state.update { it.copy(lanePlans = watch.plans) } }
    }

    /** Every announcement as it's made, spoken or not; the watch taps the wrist for some (31c). */
    var onAnnounced: ((Announcement) -> Unit)? = null

    private fun announce(announcement: Announcement, s: Double) {
        val route = _state.value.route ?: return
        onAnnounced?.invoke(announcement)
        val prefs = preferences.guidance.value
        val sound = prefs.soundMode(travelModeAt(route, s))
        if (sound == SoundMode.Silent) {
            _silentPrompts.tryEmit(speechText(announcement))
            return
        }
        if (!isSpoken(sound, announcement)) return
        val text = maneuverSpeech(announcement) ?: return
        val urgent = isUrgent(announcement)
        val speech = preferences.speech.value
        val speed = _state.value.progress?.puck?.speed ?: 0.0
        val delivery = speechDelivery(text, speech.rate, speechWindow(announcement, route.steps, s, speed, prefs.adaptiveSpeech))
        device.speak(text, SpeechOptions(device.locale, speech.voice(device.locale), delivery.rate, urgent, delivery.maxAgeMs.toLong(), preferences.deviceVoices.value[device.locale]))
        if (urgent && device.isForeground) device.haptic()
    }

    /** The warning last spoken for each upcoming maneuver, so the prompt at it doesn't say it again. */
    private val warned = mutableMapOf<Int, String>()

    private fun maneuverSpeech(announcement: Announcement): String? {
        val text = speechText(announcement)
        if (announcement !is Announcement.Maneuver) return text
        if (announcement.phase != AnnouncementPhase.Now) {
            warned[announcement.step.index] = text
            return text
        }
        val own = if (announcement.then != null) speechText(announcement.copy(then = null)) else text
        return unrepeated(text, own, warned[announcement.step.index], announcement.step.instruction.maneuverKind(), t)
    }

    /** Rich words for premium travellers where the route has more to say; else the standard phrasing, with lanes. */
    private fun speechText(announcement: Announcement): String {
        val s = _state.value
        val route = s.route ?: return spokenRoadNumbers(announcementText(announcement, device.metric, t), device.locale)
        val puck = s.progress?.puck
        val source = RichSource(route, puck?.s ?: 0.0, puck?.speed ?: 0.0, s.lanePlans, headingHome, arrivalSide)
        return spokenRoadNumbers(speechFor(announcement, source, s.richGuidance, device.metric, t), device.locale)
    }

    /** Reads the painted arrows before the next driving turn once its tiles are in (`useLaneGuidance`). */
    private fun saveSnapshot() {
        val s = _state.value
        val trip = s.trip ?: return
        device.saveSnapshot(GuidanceSnapshot(trip, s.legIndex, s.segments, startedAt, s.destinationLabel))
    }
}

/** What a session leaves on disk so a relaunch after the process died can resume it, reroutes included. */
data class GuidanceSnapshot(val trip: TripOption, val legIndex: Int, val segments: List<TimelineSegment>, val startedAt: Long, val destinationLabel: String?)
