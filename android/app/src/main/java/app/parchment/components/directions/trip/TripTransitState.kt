package app.parchment.components.directions.trip

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.directions.AdviceBoarding
import app.parchment.lib.directions.AdviceOptions
import app.parchment.lib.directions.AdvicePrefs
import app.parchment.lib.directions.TripAdvice
import app.parchment.lib.directions.adviceReach
import app.parchment.lib.directions.applyDepartureChange
import app.parchment.lib.directions.boardsAt
import app.parchment.lib.directions.departureProfile
import app.parchment.lib.directions.isFuturePlan
import app.parchment.lib.directions.movingDuration
import app.parchment.lib.directions.tripAdvice
import app.parchment.lib.directions.walksToFirstStop
import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.AccessWalk
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.BOARD_FETCH_COUNT
import app.parchment.lib.transit.BOARD_PAST_WINDOW_MS
import app.parchment.lib.transit.BoardChip
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.BoardRun
import app.parchment.lib.transit.RUN_MAX_ACCURACY_M
import app.parchment.lib.transit.Reach
import app.parchment.lib.transit.bestCatchableRun
import app.parchment.lib.transit.boardChip
import app.parchment.lib.transit.boardLegIndices
import app.parchment.lib.transit.boardRuns
import app.parchment.lib.transit.boardWindow
import app.parchment.lib.transit.boardingFloorMs
import app.parchment.lib.transit.boardingIndex
import app.parchment.lib.transit.boardingPoint
import app.parchment.lib.transit.departurePool
import app.parchment.lib.transit.departureReachability
import app.parchment.lib.transit.isCurrentDeparture
import app.parchment.lib.transit.legAlertQuery
import app.parchment.lib.transit.legAlerts
import app.parchment.lib.transit.legRouteAlertQuery
import app.parchment.lib.transit.mayNotRun
import app.parchment.lib.transit.remainingAccessWalkSec
import app.parchment.lib.transit.runAlert
import app.parchment.lib.transit.seemsAboard
import app.parchment.lib.transit.splitFeedId
import app.parchment.lib.transit.withRouteDetours
import app.parchment.lib.transit.parseInstant
import app.parchment.services.transit.TransitDeparturesService
import app.parchment.stores.transit.TransitAlertsStore
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A position fix: where, and how sure. */
data class Fix(val point: Coordinates, val accuracyM: Double?)

/** Where the boarded run's times come from: a tracked vehicle, the timetable, or a timetable the feed doubts. */
enum class Tracking { Live, Scheduled, MayNotRun }

/**
 * The trip page's live transit (`TripDetail.vue`): each ride's departure board and alerts, moving the trip onto another
 * run, and the automatic move off a missed one. Hands [onChange] a changed copy of the trip rather than editing it.
 */
@Stable
class TripTransitState(
    private val departures: TransitDeparturesService,
    private val alertsStore: TransitAlertsStore,
    private val location: () -> Fix?,
    private val onChange: (TripOption) -> Unit,
) {
    var boards by mutableStateOf<Map<Int, List<BoardRun>>>(emptyMap())
        private set
    var alerts by mutableStateOf<Map<Int, List<ServiceAlert>>>(emptyMap())
        private set
    var rebooking by mutableStateOf(false)
        private set
    var switchedNote by mutableStateOf<String?>(null)
        private set

    private var schedules: Map<Int, List<BoardRun>> = emptyMap()
    private var didAutoSelect = false
    private var pickedRunMs: Double? = null
    private var tripId: String? = null

    /** A new trip gets its own first-load pick and note. */
    fun reset(trip: TripOption) {
        if (trip.id == tripId) return
        tripId = trip.id
        didAutoSelect = false
        pickedRunMs = null
        switchedNote = null
        boards = emptyMap()
        schedules = emptyMap()
        alerts = emptyMap()
    }

    fun board(index: Int): List<BoardRun> = boards[index].orEmpty()

    /** Every ride's runs from a fixed past window and its alerts, then on first load the earliest catchable run. */
    suspend fun load(trip: TripOption, prefs: AdvicePrefs, now: Double) {
        val segments = trip.segments
        val requested = parseInstant(prefs.departureTime)?.toEpochMilli()?.toDouble() ?: now
        val loaded = coroutineScope {
            boardLegIndices(segments).map { index ->
                async {
                    val leg = BoardLeg.of(segments[index])
                    val stop = leg.stop ?: return@async null
                    val start = segments[index].startTime.toEpochMilli().toDouble()
                    val floor = boardingFloorMs(segments, index, trip.startTime.toEpochMilli().toDouble(), requested)
                    val from = minOf(floor, start, now) - BOARD_PAST_WINDOW_MS
                    val all = runCatching { departures.near(stop, BOARD_FETCH_COUNT, Instant.ofEpochMilli(from.toLong())) }.getOrNull() ?: return@async null
                    index to boardRuns(departurePool(all, leg), leg, from)
                }
            }.awaitAll().filterNotNull().toMap()
        }
        if (trip.id != tripId) return
        schedules = loaded
        boards = loaded.mapValues { (index, runs) -> boardWindow(runs, now, segments[index].startTime.toEpochMilli().toDouble()) }
        loadAlerts(trip)
        if (!didAutoSelect) {
            didAutoSelect = true
            val index = boardingIndex(segments) ?: return
            val best = best(trip, index, prefs, now) ?: return
            if (!isCurrentDeparture(segments[index], best.ms)) choose(trip, index, best.ms)
        }
    }

    private suspend fun loadAlerts(trip: TripOption) {
        val next = mutableMapOf<Int, List<ServiceAlert>>()
        trip.segments.forEachIndexed { index, segment ->
            if (segment.mode != "transit") return@forEachIndexed
            val query = legAlertQuery(segment) ?: return@forEachIndexed
            val runTrips = board(index).mapNotNull { run -> run.tripId?.let { splitFeedId(it).second } }
            val leg = alertsStore.alerts(query.copy(tripIds = (query.tripIds + runTrips).distinct()))
            val route = legRouteAlertQuery(segment)?.let { alertsStore.alerts(it) }.orEmpty()
            withRouteDetours(leg, route).takeIf { it.isNotEmpty() }?.let { next[index] = it }
        }
        alerts = next
    }

    /** Alerts about the ride itself, in effect now; a run's own alerts badge its chip instead. */
    fun legAlertsAt(index: Int, now: Instant): List<ServiceAlert> = legAlerts(alerts[index].orEmpty(), now)

    /** The approach walk still ahead for the trip's first ride; mid-trip only "departed" can be judged. */
    private fun remainingWalkSec(trip: TripOption, index: Int, now: Double): Double {
        val segments = trip.segments
        if (index == 0 || segments.take(index).any { it.mode == "transit" } || segments[index - 1].mode == "transit") return 0.0
        val prev = segments[index - 1]
        val fix = location()
        return remainingAccessWalkSec(
            AccessWalk(
                plannedSec = movingDuration(prev.duration, prev.waitSeconds),
                arrivalMs = prev.endTime.toEpochMilli() - (prev.waitSeconds ?: 0.0) * 1000,
                distanceM = prev.distance,
                stop = boardingPoint(segments[index]),
                position = fix?.point,
                accuracyM = fix?.accuracyM,
                ridden = prev.mode != "walking",
            ),
            now,
        )
    }

    private fun runFactor(trip: TripOption, prefs: AdvicePrefs): Double? {
        if (!walksToFirstStop(trip.segments)) return null
        if ((location()?.accuracyM ?: 0.0) > RUN_MAX_ACCURACY_M) return null
        return prefs.runPace
    }

    private fun reach(trip: TripOption, index: Int, run: BoardRun, prefs: AdvicePrefs, now: Double): Reach =
        departureReachability(run.ms, now, remainingWalkSec(trip, index, now), prefs.bufferMinutes * 60, runFactor(trip, prefs))

    /** The first ride as the board sees it, so the header and the board read the same numbers. */
    private fun boarding(trip: TripOption, now: Double): Pair<Int, AdviceBoarding>? {
        val segments = trip.segments
        val i = segments.indexOfFirst { it.mode == "transit" }.takeIf { it >= 1 && segments[it - 1].mode != "transit" } ?: return null
        val current = board(i).firstOrNull { isCurrentDeparture(segments[i], it.ms) } ?: return null
        return i to AdviceBoarding(current.ms, remainingWalkSec(trip, i, now))
    }

    fun advice(trip: TripOption, prefs: AdvicePrefs, now: Double): TripAdvice? = tripAdvice(
        departureProfile(trip.departureProfile), now,
        AdviceOptions(
            transitBufferMinutes = prefs.bufferMinutes,
            future = isFuturePlan(prefs.departureTime, now),
            boardsAtMs = boardsAt(trip.segments),
            runFactor = runFactor(trip, prefs),
            boarding = boarding(trip, now)?.second,
        ),
    )

    private fun doubtful(index: Int, run: BoardRun) = mayNotRun(run, schedules[index] ?: board(index))

    fun tracking(trip: TripOption, advice: TripAdvice?): Tracking? {
        advice ?: return null
        val segments = trip.segments
        val i = boardingIndex(segments)
        val current = i?.let { board(it).firstOrNull { run -> isCurrentDeparture(segments[it], run.ms) } }
        if (current?.realTime ?: advice.live) return Tracking.Live
        return if (i != null && current != null && doubtful(i, current)) Tracking.MayNotRun else Tracking.Scheduled
    }

    /** Each run's chip; the planned run reads what the advice says about it when that isn't comfortable. */
    fun chips(trip: TripOption, index: Int, prefs: AdvicePrefs, now: Double, adviceReach: Reach?, t: Translate, clock: (Instant) -> String): List<BoardChip> {
        val segment = trip.segments[index]
        val leg = BoardLeg.of(segment)
        val boardingAt = boarding(trip, now)?.first
        return board(index).map { run ->
            val planned = isCurrentDeparture(segment, run.ms)
            val fromAdvice = adviceReach.takeIf { planned && boardingAt == index && it != Reach.Ok }
            boardChip(run, leg, planned, fromAdvice ?: reach(trip, index, run, prefs, now), now, runAlert(alerts[index].orEmpty(), run.tripId), doubtful(index, run), t, clock)
        }
    }

    /** The first catchable run, moved to the latest one arriving with it. */
    private fun best(trip: TripOption, index: Int, prefs: AdvicePrefs, now: Double): BoardRun? =
        bestCatchableRun(board(index), departureProfile(trip.departureProfile)) { reach(trip, index, it, prefs, now) }

    /** The rider picked a run off the board; only its departure moves them off it. */
    suspend fun pick(trip: TripOption, index: Int, ms: Double) {
        pickedRunMs = ms
        switchedNote = null
        choose(trip, index, ms)
    }

    /**
     * Once the boarded run is missed (gone while a fix says the rider isn't aboard, or out of reach and not picked), the
     * next one. Without a fix a departed run is left alone: the rider may be on it.
     */
    suspend fun tick(trip: TripOption, prefs: AdvicePrefs, now: Double, start: Coordinates?, t: Translate, clock: (Instant) -> String) {
        if (!didAutoSelect || rebooking) return
        val index = boardingIndex(trip.segments) ?: return
        val segment = trip.segments[index]
        val current = board(index).firstOrNull { isCurrentDeparture(segment, it.ms) } ?: return
        val reach = advice(trip, prefs, now)?.let { adviceReach(it.state) } ?: reach(trip, index, current, prefs, now)
        val here = location()?.point
        val missed = when (reach) {
            Reach.Departed -> here != null && !seemsAboard(here, boardingPoint(segment), start)
            Reach.Unreachable -> current.ms != pickedRunMs
            else -> false
        }
        if (!missed) return
        val next = best(trip, index, prefs, now) ?: return
        if (!choose(trip, index, next.ms)) return
        fun at(ms: Double) = clock(Instant.ofEpochMilli(ms.toLong()))
        switchedNote = t(
            "directions.advice.switched.${if (reach == Reach.Departed) "missed" else "tooFar"}",
            mapOf("line" to (next.route?.shortName ?: segment.lineName.orEmpty()), "time" to at(next.ms), "from" to at(current.ms)),
        )
    }

    /** The next run of a ride's line at or after [minMs]: from the cached schedule when it reaches back that far. */
    private suspend fun nextDeparture(trip: TripOption, index: Int, minMs: Double): Double? {
        val schedule = schedules[index].orEmpty()
        val first = schedule.firstOrNull()
        if (first != null && first.ms <= minMs) schedule.firstOrNull { it.ms >= minMs && !it.cancelled }?.let { return it.ms }
        return departures.nextRun(BoardLeg.of(trip.segments[index]), minMs)
    }

    private suspend fun choose(trip: TripOption, index: Int, ms: Double): Boolean {
        if (rebooking) return false
        rebooking = true
        try {
            val moved = applyDepartureChange(trip, index, ms) { i, min -> nextDeparture(trip, i, min) } ?: return false
            onChange(moved)
            return true
        } finally {
            rebooking = false
        }
    }
}

