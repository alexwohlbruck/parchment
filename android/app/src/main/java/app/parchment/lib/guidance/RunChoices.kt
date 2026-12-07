package app.parchment.lib.guidance

import app.parchment.lib.transit.Reach
import app.parchment.lib.transit.SAME_RUN_MS
import app.parchment.lib.transit.approachReach
import app.parchment.lib.transit.isOutOfReach
import kotlin.math.abs

// From the web's lib/guidance/run-choices.ts.

/** Where a run that leaves the route before the planned stop lets the rider off, and the walk on from there. */
data class EarlyExit(val stop: String, val timeMs: Double, val walkSec: Double)

data class RunChoice(
    val candidate: VehicleCandidate,
    val reach: Reach,
    /** At the stop the rider gets off, where the feed knows it. */
    val arrivalMs: Double? = null,
    /** At the destination, once the walk from the stop is known. */
    val doorMs: Double? = null,
    /** Set when this run gets the rider off before the planned stop. */
    val exit: EarlyExit? = null,
    /** Time left over at the stop before it leaves, at a walk. */
    val spareSec: Double,
    val booked: Boolean,
    /** Gets the rider to the door first, of the runs still in reach. */
    val soonest: Boolean = false,
)

data class RunChoiceInput(
    val set: CandidateSet,
    val bookedTripId: String? = null,
    /** Stands in for the booked run when its trip id is unknown. */
    val bookedMs: Double,
    val alightStop: String?,
    val nowMs: Double,
    val toStopSec: Double,
    val runFactor: Double? = null,
    /** The walk from the planned stop to the destination, when the ride is the last before it. */
    val walkSec: Double? = null,
    /** Walks to the destination from the ride's other stops, by stop key, as they are fetched. */
    val walks: Map<String, Double?> = emptyMap(),
)

private const val MAX_CHOICES = 8

/** The longest walk offered from a stop before the planned one. */
const val MAX_EXIT_WALK_SEC = 15 * 60.0

/**
 * The runs still to leave, soonest first, the booked one marked: those that get the rider off where planned and, when
 * only a walk follows, those leaving the route a stop or two early that are no slower to the door. A run is only left
 * out when it is seen further down the line but not at the rider's stop; one that can't be traced stays.
 */
fun runChoices(input: RunChoiceInput): List<RunChoice> {
    val set = input.set
    val alightStop = input.alightStop
    val alightKnown = alightStop != null && alightStop in set.known
    val bookedId = input.bookedTripId ?: closestRun(set.candidates, input.bookedMs)?.tripId
    val walkMs = input.walkSec?.let { it * 1000 }
    val listed = set.candidates.mapNotNull { candidate ->
        val reach = approachReach(candidate.departureMs, input.nowMs, input.toStopSec, input.runFactor)
        if (reach == Reach.Departed) return@mapNotNull null
        val base = RunChoice(
            candidate = candidate,
            reach = reach,
            spareSec = (candidate.departureMs - input.nowMs) / 1000 - input.toStopSec,
            booked = candidate.tripId == bookedId,
        )
        val arrivalMs = if (alightKnown) candidate.calls.firstOrNull { it.stop == alightStop }?.timeMs else null
        if (arrivalMs != null || !alightKnown || candidate.calls.isEmpty()) {
            return@mapNotNull base.copy(arrivalMs = arrivalMs, doorMs = if (arrivalMs != null && walkMs != null) arrivalMs + walkMs else null)
        }
        val exit = if (walkMs != null) earlyExit(candidate, input.walks) else null
        exit?.let { base.copy(exit = it, doorMs = it.timeMs + it.walkSec * 1000) }
    }
    val choices = listed
        .filter { it.exit == null || beatsPlannedRuns(it, listed) }
        .sortedBy { it.candidate.departureMs }
        .take(MAX_CHOICES)
    return markSoonest(choices)
}

/** The last of the ride's stops a run calls at, when the walk on from there is known and short enough. */
private fun earlyExit(candidate: VehicleCandidate, walks: Map<String, Double?>): EarlyExit? {
    val last = candidate.calls.lastOrNull() ?: return null
    val walkSec = walks[last.stop] ?: return null
    return if (walkSec > MAX_EXIT_WALK_SEC) null else EarlyExit(last.stop, last.timeMs, walkSec)
}

/** No later to the door than the next run to the planned stop that leaves with it or after. */
private fun beatsPlannedRuns(choice: RunChoice, all: List<RunChoice>): Boolean {
    val door = choice.doorMs ?: return false
    val next = all
        .filter { it.exit == null && it.doorMs != null && it.candidate.departureMs >= choice.candidate.departureMs }
        .minByOrNull { it.candidate.departureMs }
    return next == null || door <= next.doorMs!!
}

private fun markSoonest(choices: List<RunChoice>): List<RunChoice> {
    if (choices.none { it.exit != null }) return choices
    val best = choices.filter { it.doorMs != null && !isOutOfReach(it.reach) }.minByOrNull { it.doorMs!! }
    return choices.map { if (it === best) it.copy(soonest = true) else it }
}

/** The runs to the planned stop listed after the booked one, for the line that names what follows it. */
fun followingRuns(choices: List<RunChoice>, bookedMs: Double, count: Int = 2): List<RunChoice> =
    choices.filter { !it.booked && it.exit == null && it.candidate.departureMs > bookedMs + SAME_RUN_MS }.take(count)

/** The ride's stops before the planned one where some run leaves the route, so the walk from each can be fetched. */
fun exitStops(set: CandidateSet, alightStop: String?): List<String> {
    if (alightStop == null || alightStop !in set.known) return emptyList()
    return set.candidates.mapNotNull { c ->
        c.calls.lastOrNull()?.stop?.takeIf { c.calls.none { call -> call.stop == alightStop } }
    }.distinct()
}

private fun closestRun(runs: List<VehicleCandidate>, ms: Double): VehicleCandidate? =
    runs.filter { abs(it.departureMs - ms) <= SAME_RUN_MS }.minByOrNull { abs(it.departureMs - ms) }
