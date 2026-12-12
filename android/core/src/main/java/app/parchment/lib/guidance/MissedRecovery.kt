package app.parchment.lib.guidance

import app.parchment.lib.transit.SAME_RUN_MS
import kotlin.math.max

// From the web's lib/guidance/missed-recovery.ts. After a missed boarding: wait for the same line's next run, or ride
// something else.

data class RecoveryPlan<T : Itinerary>(
    val itinerary: T,
    /** When its first ride leaves. */
    val departureMs: Double,
    val arrivalMs: Double,
    /** Arrival against the plan that was missed; positive is later. */
    val delayMs: Double,
)

sealed interface Recovery<T : Itinerary> {
    /** Same lines from the same stops, a later run. */
    data class Retime<T : Itinerary>(val next: RecoveryPlan<T>) : Recovery<T>

    /** The later run stands, but another plan arrives clearly sooner. */
    data class RecommendSwitch<T : Itinerary>(val next: RecoveryPlan<T>, val better: RecoveryPlan<T>) : Recovery<T>

    /** No sensible later run: the options, soonest arrival first. */
    data class Choose<T : Itinerary>(val options: List<RecoveryPlan<T>>) : Recovery<T>
}

data class MissedRide(
    /** The rest of the plan, from the missed ride on. */
    val remaining: List<TransitSegmentInput>,
    val missedMs: Double,
    val plannedEndMs: Double,
)

private const val MUCH_LATER_MS = 15 * 60_000.0
private const val MUCH_LATER_SHARE = 1.0 / 3
private const val MAX_RECOVERY_OPTIONS = 3

private fun rides(segments: List<TransitSegmentInput>) = segments.filter { it.mode == "transit" }

private fun sameStop(a: TransitStopInput?, b: TransitStopInput?): Boolean {
    if (a == null || b == null) return false
    return if (!a.id.isNullOrEmpty() && !b.id.isNullOrEmpty()) a.id == b.id else a.name == b.name
}

private fun sameLine(planned: TransitSegmentInput, ride: TransitSegmentInput): Boolean {
    val line = ride.lineName?.ifEmpty { null } ?: return false
    return line == planned.lineName || line in planned.routeOptions
}

/** Rides the same lines between the same stops as [planned], whatever the runs. */
fun ridesSameLines(planned: List<TransitSegmentInput>, candidate: List<TransitSegmentInput>): Boolean {
    val want = rides(planned)
    val got = rides(candidate)
    return want.isNotEmpty() && want.size == got.size && want.indices.all { i ->
        sameLine(want[i], got[i]) && sameStop(want[i].departureStop, got[i].departureStop) && sameStop(want[i].arrivalStop, got[i].arrivalStop)
    }
}

private fun <T : Itinerary> asPlan(itinerary: T, plannedEndMs: Double) = RecoveryPlan(
    itinerary = itinerary,
    departureMs = rides(itinerary.segments).firstOrNull()?.startMs ?: Double.NaN,
    arrivalMs = itinerary.endMs,
    delayMs = itinerary.endMs - plannedEndMs,
)

/** What to offer a rider who missed [missed], from plans fresh from where they stand. */
fun <T : Itinerary> classifyRecovery(missed: MissedRide, candidates: List<T>, nowMs: Double): Recovery<T>? {
    val plans = candidates
        .filter { isFollowable(it.segments) && keepsModes(missed.remaining, it.segments) }
        .map { asPlan(it, missed.plannedEndMs) }
        .filter { it.arrivalMs.isFinite() && it.departureMs >= nowMs }
        .sortedBy { it.arrivalMs }
    fun isLaterRun(plan: RecoveryPlan<T>) = ridesSameLines(missed.remaining, plan.itinerary.segments)
    val next = plans.firstOrNull { isLaterRun(it) && it.departureMs > missed.missedMs + SAME_RUN_MS }
    val others = plans.filterNot(::isLaterRun)
    if (next == null) return if (others.isNotEmpty()) Recovery.Choose(others.take(MAX_RECOVERY_OPTIONS)) else null

    val better = others.firstOrNull() ?: return Recovery.Retime(next)
    val gain = next.arrivalMs - better.arrivalMs
    val left = next.arrivalMs - nowMs
    if (gain >= max(MUCH_LATER_MS, MUCH_LATER_SHARE * left)) {
        return Recovery.Choose((others.take(MAX_RECOVERY_OPTIONS - 1) + next).sortedBy { it.arrivalMs })
    }
    if (gain >= neededGain(next.arrivalMs, nowMs)) return Recovery.RecommendSwitch(next, better)
    return Recovery.Retime(next)
}
