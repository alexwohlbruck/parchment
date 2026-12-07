package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The web's lib/guidance/guidance-display.ts: what the guidance UI shows, derived from the route and the puck.

private const val FEET_PER_METER = 3.28084
private const val METERS_PER_MILE = 1609.344

enum class DistanceUnit(val id: String) { Ft("ft"), Mi("mi"), M("m"), Km("km") }

data class SpokenDistance(val value: String, val unit: DistanceUnit)

/** JavaScript's `toFixed`, which rounds the exact binary value half up. */
private fun toFixed(value: Double, digits: Int): String = BigDecimal(value).setScale(digits, RoundingMode.HALF_UP).toPlainString()

private fun roundTo(value: Double, step: Int): Int = (value / step).roundToInt() * step

/** "0.4 mi", "500 ft", "50 ft": coarse far away, fine close in. */
fun bannerDistance(meters: Double, metric: Boolean): SpokenDistance {
    val m = max(0.0, meters)
    if (metric) {
        if (m >= 950) return SpokenDistance(toFixed(m / 1000, if (m >= 9500) 0 else 1), DistanceUnit.Km)
        val step = if (m >= 200) 50 else 10
        return SpokenDistance(max(step, roundTo(m, step)).toString(), DistanceUnit.M)
    }
    val miles = m / METERS_PER_MILE
    if (miles >= 0.19) return SpokenDistance(toFixed(miles, if (miles >= 9.5) 0 else 1), DistanceUnit.Mi)
    val feet = m * FEET_PER_METER
    val step = if (feet >= 300) 50 else 10
    return SpokenDistance(max(10, roundTo(feet, step)).toString(), DistanceUnit.Ft)
}

/** Road-class names for ways without one, and no street beside them. */
private val GENERIC_ROADS = mapOf(
    "footway" to "path", "path" to "path", "pedestrian" to "pedestrian", "cycleway" to "cycleway",
    "steps" to "steps", "track" to "track", "service" to "service",
)
private val CROSSWALKS = setOf("marked", "unmarked", "traffic_signals", "uncontrolled")
private val RAIL_CROSSINGS = setOf("railway", "railway_barrier")
private val WALKWAYS = setOf("footway", "path", "pedestrian")

/** What an unnamed way is to someone on it: a crosswalk, a footbridge, a park path, else its class. */
private fun genericRoad(edge: NavEdge?): String {
    val roadClass = edge?.roadClass.orEmpty()
    val crossing = edge?.crossing?.lowercase().orEmpty()
    // A road carries the crossings of junctions it passes through; only a path is the crossing itself.
    if (crossing in CROSSWALKS && (roadClass in WALKWAYS || roadClass == "cycleway")) return "crosswalk"
    if (crossing in RAIL_CROSSINGS) return "railCrossing"
    if (roadClass in WALKWAYS) {
        if (edge?.roadEnvironment == "bridge") return "footbridge"
        if (edge?.roadEnvironment == "tunnel") return "underpass"
        if (edge?.inPark == true && roadClass != "pedestrian") return "parkPath"
    }
    return GENERIC_ROADS[roadClass] ?: "road"
}

sealed interface RoadLabel {
    data class Named(val name: String, val ref: String? = null) : RoadLabel

    /** A key under `guidance.rich.roads`: `crosswalk`, `footbridge`, `parkPath`, `road`, …. */
    data class Generic(val key: String) : RoadLabel
}

fun roadText(label: RoadLabel, t: Translate): String = when (label) {
    is RoadLabel.Named -> label.name
    is RoadLabel.Generic -> t("guidance.roads.${label.key}")
}

/** How far past a maneuver the label waits before naming the new road. */
private const val LABEL_SETTLE_METERS = 15.0

fun currentRoadStep(route: NavRoute, s: Double): NavStep? {
    var found: NavStep? = null
    for (step in route.steps) {
        if (step.startDistance + (if (step.index == 0) 0.0 else LABEL_SETTLE_METERS) > s) break
        found = step
    }
    return found
}

/** The road under `s`: the street beside a sidewalk as it changes along the step, else the step's own. */
fun roadLabel(route: NavRoute, s: Double): RoadLabel {
    val beside = edgeAt(route, s)?.streetName
    return if (!beside.isNullOrEmpty()) RoadLabel.Named(beside) else stepRoad(route, currentRoadStep(route, s), s)
}

/** The road a step follows, by its name or number, else the street beside the sidewalk under `s`, else its class. */
fun stepRoad(route: NavRoute, step: NavStep?, s: Double): RoadLabel {
    val name = step?.instruction?.streetName?.trim()?.takeIf { it.isNotEmpty() }
    val ref = step?.instruction?.streetRef?.trim()?.takeIf { it.isNotEmpty() }
    if (name != null) return RoadLabel.Named(name, ref?.takeIf { it != name })
    if (ref != null) return RoadLabel.Named(ref)
    val edge = edgeAt(route, s)
    val street = edge?.streetName
    return if (!street.isNullOrEmpty()) RoadLabel.Named(street) else RoadLabel.Generic(genericRoad(edge))
}

data class ProgressSummary(
    /** Seconds left in the leg, from the planned segment durations. */
    val remainingSeconds: Double,
    val remainingMeters: Double,
    val stepIndex: Int,
    val next: NavStep?,
    /** The maneuver after `next`, when it follows closely enough to mention. */
    val then: NavStep?,
    val distanceToNext: Double?,
    val speedLimitKmh: Double?,
)

const val THEN_WITHIN_METERS = 150.0

/** `durations` are each segment's planned seconds, by segment index. */
fun summarizeProgress(route: NavRoute, puck: PuckState, durations: List<Double>): ProgressSummary {
    var remainingSeconds = 0.0
    for (segment in route.segments) {
        val span = segment.endDistance - segment.startDistance
        if (puck.s >= segment.endDistance || span <= 0) continue
        val left = min(1.0, (segment.endDistance - max(puck.s, segment.startDistance)) / span)
        remainingSeconds += (durations.getOrNull(segment.index) ?: 0.0) * left
    }
    val next = route.steps.getOrNull(puck.stepIndex + 1)
    val afterNext = next?.let { route.steps.getOrNull(it.index + 1) }
    val then = afterNext?.takeIf { next != null && it.startDistance - next.startDistance <= THEN_WITHIN_METERS }
    return ProgressSummary(
        remainingSeconds = remainingSeconds,
        remainingMeters = max(0.0, route.length - puck.s),
        stepIndex = puck.stepIndex,
        next = next,
        then = then,
        distanceToNext = next?.let { max(0.0, it.startDistance - puck.s) },
        speedLimitKmh = edgeAt(route, puck.s)?.speedLimit,
    )
}

/** A speed limit in the driver's units: mph limits are posted in steps of 5. */
fun postedLimit(kmh: Double, metric: Boolean): Int = roundTo(if (metric) kmh else kmh / 1.609344, 5)

/** A fix this coarse can't tell arriving from being across the street. */
private const val ARRIVAL_MAX_ACCURACY = 30.0
private const val ARRIVAL_FIX_MAX_AGE_SEC = 15.0

/** Arrived only on a fresh, accurate fix at the destination; an estimated puck never arrives. */
fun hasArrived(route: NavRoute, puck: PuckState, fix: Fix?, nowSec: Double): Boolean {
    val radius = modeProfile(travelModeAt(route, puck.s)).arrivalRadius
    if (!puck.snapped || puck.estimated || route.length - puck.s > radius) return false
    if (fix == null || fix.accuracy > ARRIVAL_MAX_ACCURACY || nowSec - fix.t > ARRIVAL_FIX_MAX_AGE_SEC) return false
    return distanceMeters(fix.position, route.points.last()) <= radius + fix.accuracy
}

/** A destination this close to the saved home is home. */
private const val HOME_RADIUS_METERS = 75.0

fun endsAtHome(end: Coordinates?, home: Coordinates?): Boolean =
    end != null && home != null && distanceMeters(end, home) <= HOME_RADIUS_METERS

fun travelModeAt(route: NavRoute, s: Double): String = segmentAt(route, s)?.mode ?: "driving"
