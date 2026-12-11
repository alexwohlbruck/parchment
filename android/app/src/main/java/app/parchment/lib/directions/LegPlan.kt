package app.parchment.lib.directions

import app.parchment.lib.time.isoString
import app.parchment.types.TripOption
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/directions/leg-plan.ts and the pure part of services/directions/leg-planner.ts: a trip with stops in
// between, planned a leg at a time once each leg's start is known. Fetching is the caller's.

enum class LegStatus { Waiting, Pending, Loading, Ready, Failed }

data class LegPlan(
    /** The inputs it was planned from; a leg whose inputs change is planned again. */
    val key: String,
    val status: LegStatus,
    val response: TripsResponse? = null,
    /** The rider's choice, else the recommended option. */
    val pickId: String? = null,
) {
    val pick: TripOption? get() = pickId?.let { id -> response?.trips?.firstOrNull { it.id == id } }

    companion object {
        fun idle(status: LegStatus) = LegPlan("", status)
    }
}

/** Neither set leaves now. */
data class LegTiming(val departAt: String? = null, val arriveBy: String? = null)

sealed interface LegStart {
    data class Timed(val timing: LegTiming) : LegStart
    data object Waiting : LegStart
    data object Pending : LegStart
}

data class TimingInputs(
    /** The trip's own departure, for the first leg; null leaves now. */
    val departureTime: String? = null,
    /** When the option taken on the leg before reaches this stop. */
    val previousArrival: Instant? = null,
    val previousPending: Boolean = false,
    /** The rider is at this stop and setting off now. */
    val leavingNow: Boolean = false,
)

fun legTiming(index: Int, constraints: List<WaypointTimeConstraint?>, inputs: TimingInputs): LegStart {
    val here = constraints.getOrNull(index)
    val next = constraints.getOrNull(index + 1)
    val arriveBy = next?.takeIf { it.mode == WaypointTimeMode.ArriveBy }?.time
    val timed = { departAt: String? -> LegStart.Timed(LegTiming(departAt, arriveBy)) }

    if (index == 0) return timed(inputs.departureTime)
    if (inputs.leavingNow) return timed(null)

    val leaveAfter = here?.takeIf { it.mode == WaypointTimeMode.DepartAfter }?.time?.let(Instant::parse)
    val ready = inputs.previousArrival?.plus(Duration.ofMinutes((here?.dwellTime ?: 0).toLong()))

    if (leaveAfter != null) return timed(isoString(maxOf(leaveAfter, ready ?: leaveAfter).toEpochMilli()))
    if ((here?.dwellTime ?: 0) > 0) {
        if (ready != null) return timed(isoString(ready.toEpochMilli()))
        return if (inputs.previousPending) LegStart.Pending else LegStart.Waiting
    }
    if (arriveBy != null) return timed(null)
    return LegStart.Waiting
}

/** The first leg of the active leg's stretch: chosen legs run into it unless the rider set off fresh. */
fun stretchStart(plans: List<LegPlan>, active: Int, leavingNow: List<Int>): Int {
    var start = active
    while (start > 0 && start !in leavingNow && plans.getOrNull(start - 1)?.pick != null) start--
    return start
}

/** Legs taken one after another, as one trip. */
fun stitchLegs(legs: List<TripOption>): TripOption {
    val first = legs.first()
    val last = legs.last()
    if (legs.size == 1) return first

    val costs = legs.mapNotNull { it.cost }
    val oneCurrency = costs.isNotEmpty() && costs.all { it.currency == costs[0].currency }
    val co2 = legs.sumOf { it.co2Emissions ?: 0.0 }
    return last.copy(
        id = legs.joinToString("+") { it.id },
        mode = first.mode,
        vehicleType = first.vehicleType,
        totalDuration = Math.round(Duration.between(first.startTime, last.endTime).toMillis() / 1000.0).toDouble(),
        totalDistance = legs.sumOf { it.totalDistance },
        segments = legs.flatMapIndexed { legIndex, leg ->
            leg.segments.map { it.copy(id = "leg-$legIndex-${it.id}", legIndex = legIndex) }
        },
        startTime = first.startTime,
        endTime = last.endTime,
        cost = if (oneCurrency) costs[0].copy(amount = costs.sumOf { it.amount }) else null,
        co2Emissions = co2.takeIf { it != 0.0 },
        departureProfile = first.departureProfile,
    )
}

/** The active leg's options, each carrying on from the legs chosen before it in the same stretch. */
fun stretchResponse(plans: List<LegPlan>, start: Int, active: Int): TripsResponse? {
    val own = plans.getOrNull(active)?.response ?: return null
    val before = plans.subList(start, active).mapNotNull { it.pick }
    val trips = own.trips.map { stitchLegs(before + it) }
    val legs = plans.subList(start, active + 1).mapNotNull { it.response }
    val waypoints = (listOfNotNull(legs.first().waypoints.firstOrNull()) + legs.mapNotNull { it.waypoints.getOrNull(1) })
        .mapIndexed { i, waypoint -> waypoint.copy(id = "wp-$i") }
    return own.copy(
        trips = trips,
        waypoints = waypoints,
        earliestStart = trips.minOfOrNull { it.startTime } ?: own.earliestStart,
        latestEnd = trips.maxOfOrNull { it.endTime } ?: own.latestEnd,
    )
}

/** The legs chosen so far from the start of the trip, as one trip. */
fun chosenJourney(plans: List<LegPlan>): TripOption? {
    val legs = plans.asSequence().map { it.pick }.takeWhile { it != null }.filterNotNull().toList()
    return if (legs.isEmpty()) null else stitchLegs(legs)
}

/** The option of a stitched trip that belongs to the leg it ends with. */
fun ownOptionId(stitchedId: String): String = stitchedId.substringAfterLast('+')

/** Every leg of a multi-stop trip, which one is listed, and the legs the rider set off on fresh. */
data class LegBoard(
    val plans: List<LegPlan> = emptyList(),
    val activeLeg: Int = 0,
    val leavingNow: List<Int> = emptyList(),
)

/** One leg to plan. [heldVehicle] is null on the first leg; later ones send JsonNull when nothing is held. */
data class LegRequest(val waypoints: List<Waypoint>, val timing: LegTiming, val heldVehicle: JsonElement?)

data class LegFetch(val index: Int, val key: String, val request: LegRequest)

/** A planning pass: the board to keep, the legs to fetch, and the legs whose fetch in flight is stale. */
data class LegPass(val board: LegBoard, val fetches: List<LegFetch>, val cancelled: Set<Int>)

fun legKey(pairKey: String, timing: LegTiming, heldVehicle: JsonElement?): String =
    JsonArray(
        listOf(
            JsonPrimitive(pairKey),
            JsonArray(listOf(JsonPrimitive(timing.departAt), JsonPrimitive(timing.arriveBy))),
            heldVehicle ?: JsonNull,
        ),
    ).toString()

/**
 * Brings every leg up to date with [waypoints] (the filled stops), queuing those whose inputs changed.
 * [pairKey] identifies a leg's inputs other than timing; [fresh] re-plans every timed leg.
 */
fun planLegs(
    board: LegBoard,
    waypoints: List<Waypoint>,
    departureTime: String?,
    pairKey: (List<Waypoint>) -> String,
    fresh: Boolean = false,
): LegPass {
    val count = (waypoints.size - 1).coerceAtLeast(0)
    val renumbered = board.plans.isNotEmpty() && board.plans.size != count
    val leavingNow = if (renumbered) emptyList() else board.leavingNow
    val plans = board.plans.take(count).toMutableList()
    val cancelled = (count until board.plans.size).toMutableSet()
    val fetches = mutableListOf<LegFetch>()
    val constraints = waypoints.map { it.timeConstraint }

    for (index in 0 until count) {
        val previous = plans.getOrNull(index - 1)
        val start = legTiming(
            index,
            constraints,
            TimingInputs(
                departureTime = departureTime,
                previousArrival = previous?.pick?.endTime,
                previousPending = previous?.status == LegStatus.Loading || previous?.status == LegStatus.Pending,
                leavingNow = index in leavingNow,
            ),
        )
        val timing = when (start) {
            is LegStart.Timed -> start.timing
            else -> {
                cancelled += index
                plans.setOrAdd(index, LegPlan.idle(if (start == LegStart.Pending) LegStatus.Pending else LegStatus.Waiting))
                continue
            }
        }
        val pair = waypoints.subList(index, index + 2)
        val heldVehicle = if (index == 0) null else previous?.pick?.vehicleInHand ?: JsonNull
        val key = legKey(pairKey(pair), timing, heldVehicle)
        if (!fresh && plans.getOrNull(index)?.key == key) continue

        cancelled += index
        plans.setOrAdd(index, LegPlan(key, LegStatus.Loading))
        fetches += LegFetch(index, key, LegRequest(pair, timing, heldVehicle))
    }
    return LegPass(LegBoard(plans, if (renumbered) 0 else board.activeLeg, leavingNow), fetches, cancelled)
}

private fun <T> MutableList<T>.setOrAdd(index: Int, value: T) {
    if (index < size) set(index, value) else add(value)
}

/** A leg's answer: ready on its recommended option, failed with none or on [response] null. Stale answers change nothing. */
fun legFetched(board: LegBoard, index: Int, key: String, response: TripsResponse?): LegBoard {
    if (board.plans.getOrNull(index)?.key != key) return board
    val recommended = response?.let { it.trips.firstOrNull { trip -> trip.isRecommended } ?: it.trips.firstOrNull() }
    val plan = if (recommended != null) LegPlan(key, LegStatus.Ready, response, recommended.id) else LegPlan(key, LegStatus.Failed)
    return board.copy(plans = board.plans.toMutableList().also { it[index] = plan })
}

/** What the trip list shows for the active leg. [signature] changes only when [response] would. */
data class ShownLeg(val active: Int, val loading: Boolean, val signature: String, val response: TripsResponse?, val selectedTripId: String?)

fun shownLeg(board: LegBoard): ShownLeg {
    val plans = board.plans
    val active = minOf(board.activeLeg, plans.size - 1).coerceAtLeast(0)
    val plan = plans.getOrNull(active)
    val loading = plan?.status == LegStatus.Loading || plan?.status == LegStatus.Pending
    if (plan?.status != LegStatus.Ready) return ShownLeg(active, loading, "", null, null)

    val start = stretchStart(plans, active, board.leavingNow)
    val signature = "$active|" + plans.subList(start, active + 1).joinToString(";") { "${it.key}#${it.pickId}" }
    val response = stretchResponse(plans, start, active)
    val selected = response?.trips?.firstOrNull { ownOptionId(it.id) == plan.pickId }?.id
    return ShownLeg(active, loading, signature, response, selected)
}

/** [advanced] when the rider moves on to choose the next leg; false means the whole journey should open. */
data class LegChoice(val pass: LegPass, val advanced: Boolean)

/** Takes a listed option for the active leg and re-plans the legs after it; null when the leg has nothing to choose. */
fun chooseLeg(
    board: LegBoard,
    stitchedId: String,
    waypoints: List<Waypoint>,
    departureTime: String?,
    pairKey: (List<Waypoint>) -> String,
): LegChoice? {
    val active = board.activeLeg
    val current = board.plans.getOrNull(active)?.takeIf { it.response != null } ?: return null
    val picked = board.copy(plans = board.plans.toMutableList().also { it[active] = current.copy(pickId = ownOptionId(stitchedId)) })
    val pass = planLegs(picked, waypoints, departureTime, pairKey)
    val next = pass.board.plans.getOrNull(active + 1)
    if (next == null || next.status == LegStatus.Waiting) return LegChoice(pass, false)
    return LegChoice(pass.copy(board = pass.board.copy(activeLeg = active + 1)), true)
}

/** The rider is at the stop starting [leg] and sets off now. */
fun leaveNow(board: LegBoard, leg: Int): LegBoard =
    board.copy(activeLeg = leg, leavingNow = if (leg in board.leavingNow) board.leavingNow else board.leavingNow + leg)
