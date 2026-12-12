package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteHazard
import kotlin.math.max

// From the web's lib/guidance/hazards.ts.

/** Worth a spoken alert and a banner chip; lights and signs show only on the map. */
private val ALERT_KINDS = setOf(
    "crosswalk", "uncontrolled_crossing", "rail_crossing", "ford", "sharp_curve", "steep_grade", "steps", "dismount",
    "shared_space", "tram_tracks", "tram_crossing", "unlit", "flood_prone", "icy_bridge", "school_zone", "no_sidewalk",
    "low_clearance", "speed_camera", "movable_bridge", "bike_lane_end", "bike_lane_start", "bike_track_start", "hazard",
)

private const val ALERT_LEAD_SEC = 12.0
private const val MIN_ALERT_METERS = 40.0

/** A crosswalk, or a stretch to push the bike, this soon after a turn belongs to the turn's prompt instead. */
const val TURN_HAZARD_METERS = 30.0
private val TURN_KINDS = setOf("crosswalk", "dismount")

/** Pushing for less than this, over a crosswalk or a curb cut, isn't worth a word. */
const val MIN_DISMOUNT_METERS = 20.0

/** The push off a turn can start at the curb just short of the turn's point. */
const val DISMOUNT_LEAD_METERS = 5.0

data class HazardCount(val kind: String, val count: Int)

data class HazardAhead(val hazard: NavHazard, val distance: Double)

fun isAlertable(hazard: RouteHazard): Boolean {
    if (hazard.kind !in ALERT_KINDS) return false
    if (hazard.kind == "dismount") return (hazard.endDistance ?: hazard.startDistance) - hazard.startDistance >= MIN_DISMOUNT_METERS
    // A crosswalk at a light is covered by the light.
    return hazard.kind != "crosswalk" || hazard.severity == "high"
}

fun alertDistance(speed: Double): Double = max(MIN_ALERT_METERS, speed * ALERT_LEAD_SEC)

/** The crosswalk just past a turn, which drivers cross while turning. */
fun crosswalkAfter(route: NavRoute, step: NavStep): NavHazard? = route.hazards.firstOrNull {
    it.kind == "crosswalk" && it.startDistance >= step.startDistance && it.startDistance - step.startDistance <= TURN_HAZARD_METERS
}

fun isAtTurn(route: NavRoute, hazard: NavHazard): Boolean {
    val lead = if (hazard.kind == "dismount") DISMOUNT_LEAD_METERS else 0.0
    return hazard.kind in TURN_KINDS && route.steps.any { step ->
        step.index > 0 && hazard.startDistance >= step.startDistance - lead && hazard.startDistance - step.startDistance <= TURN_HAZARD_METERS
    }
}

/** The nearest alertable hazard ahead, if it's within warning range. */
fun upcomingHazard(route: NavRoute, s: Double, speed: Double): HazardAhead? {
    val range = alertDistance(speed)
    for (hazard in route.hazards) {
        val distance = hazard.startDistance - s
        if (distance < 0) continue
        if (distance > range) return null
        if (isAlertable(hazard.hazard) && !isAtTurn(route, hazard)) return HazardAhead(hazard, distance)
    }
    return null
}

/** Hazards grouped by kind, most common first, for a leg's summary line. */
fun hazardCounts(hazards: List<RouteHazard>): List<HazardCount> =
    hazards.groupingBy { it.kind }.eachCount().map { (kind, count) -> HazardCount(kind, count) }.sortedByDescending { it.count }
