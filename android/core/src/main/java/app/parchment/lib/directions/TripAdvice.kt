package app.parchment.lib.directions

import app.parchment.lib.transit.APPROACH_MARGIN_SEC
import app.parchment.lib.transit.Reach
import app.parchment.lib.transit.departureReachability
import app.parchment.lib.transit.parseInstant
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/directions/trip-advice.ts: when to leave for a transit trip, read off its departure profile.
// Times are epoch milliseconds, as the web reckons them.

const val DEFAULT_BUFFER_MINUTES = 2.0
const val RUN_PACE_FACTOR = 1.8
const val TIGHT_TRANSFER_SEC = 120.0
private const val LEAVE_LEAD_MIN = 5.0
private const val COSTLY_MISS_COST_MIN = 8.0
private const val QUIET_MISS_COST_MIN = 4.0
private const val SAME_ARRIVAL_SEC = 60.0
private const val FUTURE_PLAN_MIN = 20.0
private const val CROSSOVER_MARGIN_SEC = 60.0
private const val RUN_MATCH_SEC = 60.0
private const val STEADY_HEADWAY_SPREAD_SEC = 90.0
private const val HEADWAY_SAMPLE = 3

data class AdviceRun(
    val leaveBy: Double,
    val departAt: Double,
    val arriveAt: Double,
    val live: Boolean = false,
    val minTransferSlackSec: Double? = null,
    val tightestTransferAt: String? = null,
)

data class DepartureProfile(val runs: List<AdviceRun>, val plannedRunIndex: Int = 0, val validUntil: Double)

/** The walk to the first stop against the run it has to meet; [spareMs] goes negative when the walk is too long. */
data class Race(val departAtMs: Double, val walkMs: Double, val spareMs: Double, val bufferMs: Double, val runFactor: Double?)

data class NextRun(val departAtMs: Double, val laterMin: Int)

enum class AdviceKind(val key: String) { Leave("leave"), Hurry("hurry"), Run("run"), By("by"), Frequent("frequent"), Missed("missed"), Gone("gone") }

sealed interface AdviceState {
    val kind: AdviceKind
    val race: Race? get() = null

    data class Leave(val nextLaterMin: Int, override val race: Race) : AdviceState { override val kind get() = AdviceKind.Leave }
    data class Hurry(override val race: Race, val next: NextRun?) : AdviceState { override val kind get() = AdviceKind.Hurry }

    /** Too late at a walk, but a jog makes it. */
    data class Run(override val race: Race, val next: NextRun?) : AdviceState { override val kind get() = AdviceKind.Run }
    data class By(val leaveByMs: Double, val future: Boolean) : AdviceState { override val kind get() = AdviceKind.By }
    data class Frequent(val everyMin: Int) : AdviceState { override val kind get() = AdviceKind.Frequent }

    /** [left]: the planned run has gone; otherwise it is still coming but out of reach. */
    data class Missed(val departAtMs: Double, val left: Boolean) : AdviceState { override val kind get() = AdviceKind.Missed }
    data object Gone : AdviceState { override val kind get() = AdviceKind.Gone }
}

data class TightChange(val minutes: Int, val stop: String? = null)

data class TripAdvice(val state: AdviceState?, val tight: TightChange?, val live: Boolean)

/** The planned run as the rider sees it now: its live departure and the walk still ahead. */
data class AdviceBoarding(val departAtMs: Double, val walkSec: Double)

data class AdviceOptions(
    val transitBufferMinutes: Double = DEFAULT_BUFFER_MINUTES,
    val future: Boolean = false,
    val boardsAtMs: Double? = null,
    val runFactor: Double? = null,
    val boarding: AdviceBoarding? = null,
)

private fun JsonObject.ms(key: String) = parseInstant((this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content)?.toEpochMilli()?.toDouble()
private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

/** The planner's `departureProfile`; null without runs. */
fun departureProfile(json: JsonElement?): DepartureProfile? {
    val obj = json as? JsonObject ?: return null
    val runs = (obj["runs"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { run ->
        AdviceRun(
            leaveBy = run.ms("leaveBy") ?: return@mapNotNull null,
            departAt = run.ms("departAt") ?: return@mapNotNull null,
            arriveAt = run.ms("arriveAt") ?: return@mapNotNull null,
            live = (run["live"] as? JsonPrimitive)?.booleanOrNull == true,
            minTransferSlackSec = run.num("minTransferSlackSec"),
            tightestTransferAt = (run["tightestTransferAt"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
        )
    }
    if (runs.isEmpty()) return null
    return DepartureProfile(runs, obj.num("plannedRunIndex")?.toInt() ?: 0, obj.ms("validUntil") ?: runs.last().leaveBy)
}

private fun minutes(ms: Double) = ms / 60_000

private fun withBoarding(runs: List<AdviceRun>, planned: Int, boarding: AdviceBoarding?): List<AdviceRun> {
    boarding ?: return runs
    return runs.toMutableList().also { it[planned] = it[planned].copy(departAt = boarding.departAtMs, leaveBy = boarding.departAtMs - boarding.walkSec * 1000) }
}

private fun plannedIndex(profile: DepartureProfile, boardsAtMs: Double?): Int {
    boardsAtMs?.let { at -> profile.runs.indexOfFirst { abs(it.departAt - at) <= RUN_MATCH_SEC * 1000 }.takeIf { it >= 0 }?.let { return it } }
    return profile.plannedRunIndex.coerceIn(0, profile.runs.lastIndex)
}

private fun lastSameArrival(runs: List<AdviceRun>, i: Int): Int {
    var j = i
    while (j + 1 < runs.size && runs[j + 1].arriveAt - runs[i].arriveAt <= SAME_ARRIVAL_SEC * 1000) j++
    return j
}

/** The latest run arriving with the one departing at [departMs], so the trip boards the train its advice is about. */
fun sameArrivalDepartAt(profile: DepartureProfile?, departMs: Double): Double? {
    val runs = profile?.runs ?: return null
    val i = runs.indexOfFirst { abs(it.departAt - departMs) <= RUN_MATCH_SEC * 1000 }.takeIf { it >= 0 } ?: return null
    return runs[lastSameArrival(runs, i)].departAt
}

private fun tightTransfer(run: AdviceRun): TightChange? {
    val slack = run.minTransferSlackSec?.takeIf { it < TIGHT_TRANSFER_SEC } ?: return null
    return TightChange(max(1, (slack / 60).roundToInt()), run.tightestTransferAt)
}

/** Changes with little time to make them, keyed by the ride they board: the platform wait left after the walk across. */
fun tightChanges(segments: List<TimelineSegment>, stopName: (TimelineSegment) -> String? = { null }): Map<Int, TightChange> {
    val tight = mutableMapOf<Int, TightChange>()
    var from = -1
    segments.forEachIndexed { i, segment ->
        if (segment.mode != "transit") return@forEachIndexed
        val between = if (from >= 0) segments.subList(from + 1, i) else emptyList()
        if (from >= 0 && between.all { it.mode == "walking" }) {
            val movingMs = between.sumOf { (it.duration - (it.waitSeconds ?: 0.0)) * 1000 }
            val slackMs = (segment.startTime.toEpochMilli() - segments[from].endTime.toEpochMilli()) - movingMs
            if (slackMs < TIGHT_TRANSFER_SEC * 1000) tight[i] = TightChange(max(1, (slackMs / 60_000).roundToInt()), stopName(segment)?.ifEmpty { null })
        }
        from = i
    }
    return tight
}

private fun missCost(runs: List<AdviceRun>, target: Int) =
    if (target + 1 < runs.size) minutes(runs[target + 1].arriveAt - runs[target].arriveAt) else Double.POSITIVE_INFINITY

private fun frequency(runs: List<AdviceRun>, target: Int): AdviceState? {
    val times = runs.subList(target, min(runs.size, target + HEADWAY_SAMPLE + 1)).map { it.departAt }
    val gaps = times.zipWithNext { a, b -> b - a }
    if (gaps.size < 2 || gaps.max() - gaps.min() > STEADY_HEADWAY_SPREAD_SEC * 1000) return null
    return AdviceState.Frequent(max(1, minutes(gaps.average()).roundToInt()))
}

private fun race(run: AdviceRun, now: Double, options: AdviceOptions) =
    Race(run.departAt, run.departAt - run.leaveBy, run.leaveBy - now, options.transitBufferMinutes * 60_000, options.runFactor)

private fun nextRun(runs: List<AdviceRun>, target: Int): NextRun? =
    if (target + 1 < runs.size) NextRun(runs[target + 1].departAt, max(1, missCost(runs, target).roundToInt())) else null

private fun jogOnly(run: AdviceRun, now: Double, runFactor: Double): Boolean {
    val lead = run.departAt - now
    if (run.leaveBy >= now || lead <= 0) return false
    return lead * runFactor >= run.departAt - run.leaveBy
}

private fun deadlineState(runs: List<AdviceRun>, target: Int, now: Double, options: AdviceOptions): AdviceState? {
    val run = runs[target]
    if (options.future) return AdviceState.By(run.leaveBy, true)
    val cost = missCost(runs, target)
    if (cost < QUIET_MISS_COST_MIN) return frequency(runs, target)
    val reach = departureReachability(run.departAt, now, (run.departAt - run.leaveBy) / 1000, options.transitBufferMinutes * 60)
    if (reach == Reach.Hurry) return AdviceState.Hurry(race(run, now, options), nextRun(runs, target))
    if (!cost.isFinite()) return null
    if (minutes(run.leaveBy - now) < LEAVE_LEAD_MIN && cost >= COSTLY_MISS_COST_MIN) return AdviceState.Leave(cost.roundToInt(), race(run, now, options))
    return AdviceState.By(run.leaveBy, false)
}

/** `tripAdvice`: the planned run, or the next still catchable, read against the latest run with the planned arrival. */
fun tripAdvice(profile: DepartureProfile?, now: Double, options: AdviceOptions = AdviceOptions()): TripAdvice? {
    profile ?: return null
    val planned = plannedIndex(profile, options.boardsAtMs)
    val runs = withBoarding(profile.runs, planned, options.boarding)
    val target = lastSameArrival(runs, planned)
    val jog = options.runFactor?.let { !options.future && jogOnly(runs[target], now, it) } ?: false
    if (jog && missCost(runs, target) >= COSTLY_MISS_COST_MIN) {
        return TripAdvice(AdviceState.Run(race(runs[target], now, options), nextRun(runs, target)), tightTransfer(runs[target]), runs[target].live)
    }
    val current = runs.indices.firstOrNull { it >= planned && runs[it].leaveBy >= now } ?: return TripAdvice(AdviceState.Gone, null, runs[planned].live)
    val run = runs[current]
    val state = when {
        current <= target -> deadlineState(runs, target, now, options)
        jog -> deadlineState(runs, lastSameArrival(runs, current), now, options)
        else -> AdviceState.Missed(run.departAt, runs[target].departAt <= now)
    }
    return TripAdvice(state, tightTransfer(run), run.live)
}

/** Walking to the stop: [toStopSec] of walk left against a departure at [departAtMs]. */
fun approachRace(departAtMs: Double, nowMs: Double, toStopSec: Double, runFactor: Double?): Race {
    val walkMs = max(0.0, toStopSec) * 1000
    return Race(departAtMs, walkMs, departAtMs - nowMs - walkMs, APPROACH_MARGIN_SEC * 1000, runFactor)
}

enum class RaceZoneKind { Calm, Leave, Hurry, Run, TooFar }

data class RaceZone(val kind: RaceZoneKind, val fromMs: Double, val toMs: Double)

/** What arriving at each point along the walk would mean, given [leadMs] until the train leaves. */
fun raceZones(race: Race, leadMs: Double): List<RaceZone> {
    val leaveFrom = max(0.0, leadMs - LEAVE_LEAD_MIN * 60_000)
    val hurryFrom = max(leaveFrom, leadMs - race.bufferMs)
    val runTo = race.runFactor?.let { leadMs * it } ?: leadMs
    return listOf(
        RaceZone(RaceZoneKind.Calm, 0.0, leaveFrom),
        RaceZone(RaceZoneKind.Leave, leaveFrom, hurryFrom),
        RaceZone(RaceZoneKind.Hurry, hurryFrom, leadMs),
        RaceZone(RaceZoneKind.Run, leadMs, runTo),
        RaceZone(RaceZoneKind.TooFar, runTo, Double.POSITIVE_INFINITY),
    ).filter { it.toMs > it.fromMs }
}

/** The zone the rider reaches the stop in. */
fun arrivalZone(race: Race, nowMs: Double): RaceZoneKind {
    val leadMs = max(0.0, race.departAtMs - nowMs)
    return raceZones(race, leadMs).firstOrNull { race.walkMs <= it.toMs }?.kind ?: RaceZoneKind.TooFar
}

/** The race's zones by spare time at the stop, late to early: positive is early, negative is late. */
fun spareZones(race: Race, nowMs: Double): List<RaceZone> {
    val leadMs = max(0.0, race.departAtMs - nowMs)
    return raceZones(race, leadMs).map { RaceZone(it.kind, leadMs - it.toMs, leadMs - it.fromMs) }.reversed()
}

/** A plan for more than 20 minutes ahead names its leave time rather than counting down. */
fun isFuturePlan(departureTime: String?, now: Double): Boolean {
    val at = parseInstant(departureTime) ?: return false
    return minutes(at.toEpochMilli() - now) > FUTURE_PLAN_MIN
}

data class Crossover(val mode: String, val iconMode: String, val atMs: Double)

/** When a constant-duration trip overtakes the rank-1 transit trip: the first leave time after which it arrives sooner. */
fun crossover(trips: List<TripOption>, now: Double): Crossover? {
    val best = trips.minByOrNull { it.rank } ?: return null
    val profile = departureProfile(best.departureProfile) ?: return null
    if (best.segments.none { it.mode == "transit" }) return null
    val runs = profile.runs
    val first = runs.indexOfFirst { it.leaveBy >= now }.takeIf { it >= 0 } ?: return null
    val margin = CROSSOVER_MARGIN_SEC * 1000
    var found: Crossover? = null
    for (alt in trips) {
        if (alt.segments.any { it.mode == "transit" }) continue
        val duration = alt.totalDuration * 1000
        if (now + duration + margin <= runs[first].arriveAt) continue
        for (i in (first + 1) until runs.size) {
            val at = runs[i - 1].leaveBy
            if (at > profile.validUntil || (found != null && at >= found.atMs)) break
            if (at + duration + margin <= runs[i].arriveAt) {
                val type = tripType(alt.segments.map { it.typeSegment() })
                found = Crossover(type.key, type.iconMode, at)
                break
            }
        }
    }
    return found
}

/** When the first of these trips' profiles runs out; past it, re-plan. */
fun profilesValidUntil(trips: List<TripOption>): Double? = trips.mapNotNull { departureProfile(it.departureProfile)?.validUntil }.minOrNull()

/** The trip reaches its first stop on foot, so running would get there sooner. */
fun walksToFirstStop(segments: List<TimelineSegment>): Boolean {
    val first = segments.indexOfFirst { it.mode == "transit" }
    return first > 0 && segments.subList(0, first).all { it.mode == "walking" }
}

fun boardsAt(segments: List<TimelineSegment>): Double? = segments.firstOrNull { it.mode == "transit" }?.startTime?.toEpochMilli()?.toDouble()

// useTripListAdvice: each result's advice, which to drop, and when a leave-now list re-plans.

const val ADVICE_TICK_MS = 10_000L
const val URGENT_REPLAN_MS = 20_000L
const val CALM_REPLAN_MS = 60_000L
const val MISSED_REPLAN_GAP_MS = 10_000L
private val URGENT_KINDS = setOf(AdviceKind.Hurry, AdviceKind.Run, AdviceKind.Leave, AdviceKind.Missed, AdviceKind.Gone)

/** What a list's advice reads from the search: the rider's buffer, a departure time when planned ahead, and a jog pace. */
data class AdvicePrefs(val bufferMinutes: Double = DEFAULT_BUFFER_MINUTES, val departureTime: String? = null, val runPace: Double? = null)

/** Each trip's advice, by trip id. */
fun listAdvice(trips: List<TripOption>, prefs: AdvicePrefs, now: Double): Map<String, TripAdvice> = trips.mapNotNull { trip ->
    tripAdvice(
        departureProfile(trip.departureProfile), now,
        AdviceOptions(
            transitBufferMinutes = prefs.bufferMinutes,
            future = isFuturePlan(prefs.departureTime, now),
            boardsAtMs = boardsAt(trip.segments),
            runFactor = prefs.runPace?.takeIf { walksToFirstStop(trip.segments) },
        ),
    )?.let { trip.id to it }
}.toMap()

/** Trips to drop at once: missed or gone, unless that would leave none. */
fun missedTrips(advice: Map<String, TripAdvice>, count: Int): Set<String> {
    val ids = advice.filterValues { it.state?.kind == AdviceKind.Missed || it.state?.kind == AdviceKind.Gone }.keys
    return if (ids.size == count) emptySet() else ids
}

/** How long a quiet re-plan waits: short while any row asks to act or the profiles have run out. */
fun replanIntervalMs(advice: Map<String, TripAdvice>, trips: List<TripOption>, now: Double): Long {
    val expired = profilesValidUntil(trips)?.let { now >= it } ?: false
    val urgent = expired || advice.values.any { it.state?.kind in URGENT_KINDS }
    return if (urgent) URGENT_REPLAN_MS else CALM_REPLAN_MS
}
