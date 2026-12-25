package app.parchment.lib.guidance

import kotlin.math.max

// From the web's lib/guidance/better-itinerary.ts. Whether a fresh transit plan from where the rider is now gets them
// there clearly sooner than the one they are following.

interface Itinerary {
    val segments: List<TransitSegmentInput>
    val endMs: Double
}

data class ItineraryOffer<T : Itinerary>(
    val itinerary: T,
    /** Milliseconds sooner it arrives. */
    val gainMs: Double,
    /** The lines it rides, in order. */
    val lines: List<String>,
)

const val ITINERARY_CHECK_MS = 120_000.0
private const val MIN_GAIN_MS = 3 * 60_000.0
private const val MIN_GAIN_SHARE = 0.1
private val OWN_LEGS = setOf("walking", "transit")

/** A ride with nothing personal to bring along, a bike or a car, so another transit plan can replace it wholesale. */
fun isTransitOnly(segments: List<TransitSegmentInput>): Boolean =
    segments.any { it.mode == "transit" } && segments.all { it.mode in OWN_LEGS || it.ownership == "shared" }

private fun vehicleKey(s: TransitSegmentInput) = "${s.mode}:${s.ownership.orEmpty()}"

/** Brings along no kind of vehicle, a shared bike say, that [remaining] doesn't already use. */
fun keepsModes(remaining: List<TransitSegmentInput>, candidate: List<TransitSegmentInput>): Boolean {
    val used = remaining.map(::vehicleKey).toSet()
    return candidate.all { it.mode in OWN_LEGS || vehicleKey(it) in used }
}

/** Each ride by its vehicle run, each other leg by its mode: the same plan found again has the same one. */
private fun signature(segments: List<TransitSegmentInput>) =
    segments.joinToString("|") { if (it.mode == "transit") it.tripId ?: it.lineName.orEmpty() else it.mode }

/** Transit only, and every leg has a shape guidance can follow. */
fun isFollowable(segments: List<TransitSegmentInput>): Boolean = isTransitOnly(segments) && segments.all { it.geometry.size >= 2 }

/** How much sooner another plan must arrive than one ending at [plannedEndMs] to be worth switching to. */
fun neededGain(plannedEndMs: Double, nowMs: Double): Double = max(MIN_GAIN_MS, MIN_GAIN_SHARE * (plannedEndMs - nowMs))

private fun <T : Itinerary> followable(remaining: List<TransitSegmentInput>, candidates: List<T>) =
    candidates.filter { isFollowable(it.segments) && keepsModes(remaining, it.segments) }

/** The candidate that arrives first, for when the plan being followed no longer connects. */
fun <T : Itinerary> earliestItinerary(remaining: List<TransitSegmentInput>, candidates: List<T>): T? =
    followable(remaining, candidates).minByOrNull { it.endMs }

/** The candidate worth interrupting for, if any; [remaining] is the rest of the plan being followed. */
fun <T : Itinerary> chooseItinerary(remaining: List<TransitSegmentInput>, candidates: List<T>, nowMs: Double): ItineraryOffer<T>? {
    val plannedEnd = remaining.lastOrNull()?.endMs ?: return null
    if (!isTransitOnly(remaining)) return null
    val needed = neededGain(plannedEnd, nowMs)
    val current = signature(remaining)
    var best: ItineraryOffer<T>? = null
    for (candidate in followable(remaining, candidates)) {
        if (signature(candidate.segments) == current) continue
        val gainMs = plannedEnd - candidate.endMs
        if (gainMs >= needed && (best == null || gainMs > best.gainMs)) {
            best = ItineraryOffer(candidate, gainMs, candidate.segments.filter { it.mode == "transit" }.map { it.lineName.orEmpty() })
        }
    }
    return best
}
