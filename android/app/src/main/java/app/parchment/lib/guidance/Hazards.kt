package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteHazard

// From the web's lib/guidance/hazards.ts.

/** Pushing for less than this, over a crosswalk or a curb cut, isn't worth a word. */
const val MIN_DISMOUNT_METERS = 20.0

data class HazardCount(val kind: String, val count: Int)

/** Hazards grouped by kind, most common first, for a leg's summary line. */
fun hazardCounts(hazards: List<RouteHazard>): List<HazardCount> =
    hazards.groupingBy { it.kind }.eachCount().map { (kind, count) -> HazardCount(kind, count) }.sortedByDescending { it.count }
