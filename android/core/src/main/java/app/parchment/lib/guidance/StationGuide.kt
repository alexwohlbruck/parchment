package app.parchment.lib.guidance

import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationWalk
import app.parchment.lib.transit.WalkKind
import app.parchment.lib.transit.platformSpot

// From the web's lib/guidance/station-guide.ts. Step-by-step guidance through a station, where GPS can't follow: the
// walk from the entrance down to the platform, between two rides, and from the platform up to the street.

data class StationGuideTarget(
    val key: String,
    val kind: WalkKind,
    val ride: Int,
    /** Walked, with at least one step. */
    val walk: StationWalk,
    /** When the ride walked to leaves; null leaving the station. */
    val departureMs: Double?,
    /** The platform section the walk should end at. */
    val spot: String?,
)

/** On the street walk away from a station by this much, GPS has the rider again. */
const val STREET_RESUME_METERS = 30.0

/** How far into segment [index] the rider is. */
data class SegmentPosition(val index: Int, val into: Double)

private val WalkKind.id get() = name.lowercase()

private fun target(segments: List<GuidanceSegment>, kind: WalkKind, ride: Int, walk: StationWalk?, departureMs: Double? = null): StationGuideTarget? {
    if (walk == null || !walk.isWalked || walk.steps.isEmpty()) return null
    return StationGuideTarget("${kind.id}:$ride", kind, ride, walk, departureMs, platformSpot(segments, kind, ride))
}

/** The ride before [index], when nothing but a walk inside the station lies between. */
private fun changesFrom(segments: List<GuidanceSegment>, index: Int): Boolean {
    val previous = segments.getOrNull(index - 1)?.mode
    return previous == "transit" || (previous == "walking" && segments.getOrNull(index - 2)?.mode == "transit")
}

/**
 * The station walk the rider is on: heading for a ride's platform from another ride or from the entrance, or leaving
 * the last ride for the street until GPS shows them walking away.
 */
fun stationGuideTarget(segments: List<GuidanceSegment>, stage: TransitStage?, current: SegmentPosition?): StationGuideTarget? {
    if (stage is TransitStage.Boarding && stage !is TransitStage.MissedVehicle) {
        val ride = segments.getOrNull(stage.segmentIndex)
        if (changesFrom(segments, stage.segmentIndex)) return target(segments, WalkKind.Transfer, stage.segmentIndex, ride?.transfer?.walk, stage.departureMs)
        return if (stage is TransitStage.Wait) target(segments, WalkKind.Access, stage.segmentIndex, ride?.entrance, stage.departureMs) else null
    }
    if (stage != null || current == null || segments.getOrNull(current.index)?.mode != "walking" || current.into >= STREET_RESUME_METERS) return null
    val ride = current.index - 1
    return if (segments.getOrNull(ride)?.mode == "transit") target(segments, WalkKind.Egress, ride, segments[ride].exit) else null
}
