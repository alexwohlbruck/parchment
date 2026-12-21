package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.types.TimelineSegment
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/guidance/handoff.ts: the moment one segment of a leg gives way to the next, what to tell the
// traveller, and when.

data class HandoffShared(
    val stationName: String? = null,
    val toStationName: String? = null,
    val availableDocks: Int? = null,
    val provider: String? = null,
)

data class HandoffSegment(
    val mode: String,
    val ownership: String? = null,
    val duration: Double? = null,
    val endLabel: String? = null,
    val sharedMobilityDetails: HandoffShared? = null,
)

enum class HandoffKind(val id: String) {
    Park("park"), LockBike("lock-bike"), DockBike("dock-bike"), UnlockBike("unlock-bike"),
    GetInCar("get-in-car"), GetOnBike("get-on-bike"), Continue("continue"),
}

data class Handoff(
    /** Index of the segment being left. */
    val from: Int,
    val kind: HandoffKind,
    val nextMode: String,
    /** Planned seconds of the segment that follows. */
    val nextDuration: Double,
    /** Where the next segment ends, when the planner named it. */
    val nextEnd: String? = null,
    val station: String? = null,
    val docks: Int? = null,
)

/** After this long at walking pace, a drive or ride is over even short of its end. */
const val STOPPED_HANDOFF_SEC = 20.0
private const val STOPPED_SPEED = 2.0
private const val STOPPED_WITHIN_METERS = 300.0

private fun kindFor(from: HandoffSegment, to: HandoffSegment): HandoffKind {
    val fromMode = canonicalMode(from.mode)
    val toMode = canonicalMode(to.mode)
    return when {
        fromMode == "driving" -> HandoffKind.Park
        fromMode == "cycling" -> if (from.ownership == "shared") HandoffKind.DockBike else HandoffKind.LockBike
        toMode == "cycling" -> if (to.ownership == "shared") HandoffKind.UnlockBike else HandoffKind.GetOnBike
        toMode == "driving" -> HandoffKind.GetInCar
        else -> HandoffKind.Continue
    }
}

fun describeHandoff(segments: List<HandoffSegment>, from: Int): Handoff? {
    val current = segments.getOrNull(from) ?: return null
    val next = segments.getOrNull(from + 1) ?: return null
    val kind = kindFor(current, next)
    val docking = kind == HandoffKind.DockBike
    val shared = when (kind) {
        HandoffKind.DockBike -> current.sharedMobilityDetails
        HandoffKind.UnlockBike -> next.sharedMobilityDetails
        else -> null
    }
    return Handoff(
        from = from,
        kind = kind,
        nextMode = next.mode,
        nextDuration = next.duration ?: 0.0,
        nextEnd = next.endLabel,
        station = if (docking) shared?.toStationName ?: shared?.stationName else shared?.stationName,
        docks = if (docking) shared?.availableDocks else null,
    )
}

/** The handoff due at route distance [s]: near the end of a segment that isn't the last, or once a drive or ride has stopped at walking pace close to its end. */
fun dueHandoff(route: NavRoute, s: Double, segments: List<HandoffSegment>, slowForSec: Double): Handoff? {
    val segment = segmentAt(route, s) ?: return null
    if (segment.index >= route.segments.size - 1) return null
    val left = segment.endDistance - s
    val stopped = segment.mode != "walking" && slowForSec >= STOPPED_HANDOFF_SEC && left <= STOPPED_WITHIN_METERS
    if (left > modeProfile(segment.mode).handoffRadius && !stopped) return null
    // Live transit guidance owns the stop: waiting, boarding and getting off.
    if (segment.mode == "transit" || segments.getOrNull(segment.index + 1)?.mode == "transit") return null
    return describeHandoff(segments, segment.index)
}

/** Tracks how long the traveller has been at walking pace. */
fun slowDuration(previous: Double, speed: Double, dtSec: Double): Double = if (speed < STOPPED_SPEED) previous + dtSec else 0.0

data class HandoffTransition(val settle: Int?, val show: Handoff?)

/** What becomes of the handoff card this tick. A card no longer due was answered by moving on (`settle` its segment); a due one not yet settled is shown and read out. */
fun handoffTransition(shown: Handoff?, due: Handoff?, settled: Set<Int>): HandoffTransition {
    val settle = if (shown != null && (due == null || due.from != shown.from)) shown.from else null
    val stillShown = if (settle == null) shown else null
    val show = if (due != null && stillShown == null && due.from !in settled) due else null
    return HandoffTransition(settle, show)
}

/** A segment as the engine guides it, for a route that came without the plan's own segments. */
fun handoffSegment(input: NavSegmentInput): HandoffSegment = HandoffSegment(mode = input.mode, duration = input.duration)

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

fun handoffSegment(segment: TimelineSegment): HandoffSegment {
    val shared = segment.sharedMobilityDetails
    return HandoffSegment(
        mode = segment.mode,
        ownership = segment.ownership,
        duration = segment.duration,
        endLabel = (segment.end ?: segment.raw["end"] as? JsonObject)?.str("label"),
        sharedMobilityDetails = shared?.let {
            HandoffShared(
                it.str("stationName"), it.str("toStationName"),
                (it["availableDocks"] as? JsonPrimitive)?.doubleOrNull?.toInt(), it.str("provider"),
            )
        },
    )
}
