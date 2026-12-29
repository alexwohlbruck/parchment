package app.parchment.lib.guidance

import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.legDetail
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/guidance/leg-navigation.ts: which legs of a trip can be guided, and the segments guidance follows.

fun isLegNavigable(trip: TripOption, legIndex: Int): Boolean {
    val leg = trip.segments.filter { it.legIndex == legIndex }
    if (leg.none { it.geometry.size > 1 }) return false
    return leg.indices.all { i ->
        val s = leg[i]
        s.geometry.size > 1 || (
            s.mode == "walking" && s.distance == 0.0 &&
                leg.getOrNull(i - 1)?.mode == "transit" && leg.getOrNull(i + 1)?.mode == "transit"
            )
    }
}

fun nextNavigableLeg(trip: TripOption, after: Int): Int? =
    trip.segments.map { it.legIndex }.distinct().sorted().firstOrNull { it > after && isLegNavigable(trip, it) }

fun legSegments(trip: TripOption, legIndex: Int): List<TimelineSegment> =
    trip.segments.filter { it.legIndex == legIndex && it.geometry.size > 1 }

/** The name of the stop a leg's segments end at, when it has one. */
fun legDestination(segments: List<TimelineSegment>): String? =
    (segments.lastOrNull()?.end?.get("label") as? JsonPrimitive)?.content?.trim()?.ifEmpty { null }

/** What the route model reads of a planner segment. */
fun navSegmentInput(segment: TimelineSegment): NavSegmentInput {
    val detail = legDetail(segment)
    return NavSegmentInput(
        mode = segment.mode,
        lineColor = segment.lineColor,
        geometry = segment.geometry,
        duration = segment.duration,
        waitSeconds = segment.waitSeconds,
        instructions = detail.instructions,
        edgeSegments = detail.edges,
        hazards = detail.hazards,
        drivingSide = detail.drivingSide,
        laneGeometry = detail.laneGeometry,
        lanePlan = detail.lanePlan,
        structures = (segment.raw["structures"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>(),
        stationEntrance = GuidanceSegment.of(segment).stationEntrance,
    )
}

/** The lane plans the route came with, by step. */
fun routeLanePlans(route: NavRoute): Map<Int, LanePlan> =
    route.steps.mapNotNull { step -> step.lanePlan?.let { step.index to it } }.toMap()
