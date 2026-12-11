package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import app.parchment.types.SelectedMode
import app.parchment.types.Waypoint
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// The web's lib/guidance/free-roam.ts: free roam has no route, so it follows the path ahead instead, a short plan
// straight on from the traveller, replanned when they leave it or near its end.

/** How far ahead the path is planned ([ahead]), and how close to its end it is replanned ([refresh]), in metres. */
enum class FreeMode(val id: String, val ahead: Double, val refresh: Double) {
    Driving("driving", 3000.0, 1000.0),
    Cycling("cycling", 1200.0, 400.0),
    Walking("walking", 500.0, 150.0);

    val vehicleType: String get() = when (this) {
        Driving -> "car"
        Cycling -> "bicycle"
        Walking -> "foot"
    }
}

/** Below this the puck is idling and its jitter isn't distance travelled. */
private const val ODOMETER_MIN_SPEED = 0.5

fun freeModeFor(mode: String): FreeMode? = canonicalMode(mode).let { key -> FreeMode.entries.firstOrNull { it.id == key } }

/** Directions offers free roam while From is the current location and nothing else is set; All drives. */
fun freeRoamMode(waypoints: List<Waypoint>, selectedMode: String): FreeMode? {
    val origin = waypoints.firstOrNull() ?: return null
    if (!origin.isCurrentLocation || waypoints.drop(1).any { it.point != null }) return null
    return freeModeFor(if (selectedMode == SelectedMode.MULTI) SelectedMode.DRIVING else selectedMode)
}

fun horizonTarget(position: Coordinates, heading: Double, mode: FreeMode): Coordinates = projectLatLng(position, mode.ahead, heading, 1.0)

/** The path ahead is a guess: its turns are not instructions, so nothing frames or announces them. */
fun horizonSegment(segment: NavSegmentInput, mode: FreeMode): NavSegmentInput = segment.copy(
    mode = mode.id,
    instructions = segment.instructions.map { it.copy(modifier = "straight") },
    lanePlan = emptyList(),
)

/** Off any road there is nothing to plan along; the traveller is assumed to carry straight on. */
fun straightSegment(position: Coordinates, heading: Double, mode: FreeMode): NavSegmentInput =
    NavSegmentInput(mode = mode.id, geometry = listOf(position, horizonTarget(position, heading, mode)))

fun needsHorizon(horizon: NavRoute?, puck: PuckState?, mode: FreeMode): Boolean {
    if (horizon == null || puck == null || horizon.segments.firstOrNull()?.mode != mode.id) return true
    return !puck.snapped || horizon.length - puck.s < mode.refresh
}

/** Progress without a destination: only what the road under the puck says. */
fun roamProgress(horizon: NavRoute, puck: PuckState): ProgressSummary = ProgressSummary(
    remainingSeconds = 0.0,
    remainingMeters = 0.0,
    stepIndex = puck.stepIndex,
    next = null,
    then = null,
    distanceToNext = null,
    speedLimitKmh = if (puck.snapped) edgeAt(horizon, puck.s)?.speedLimit else null,
)

/** A server segment (a reroute's) as a timeline segment of [mode], ending at [end]. */
fun roamSegment(fresh: JsonObject, mode: FreeMode, now: Instant, end: JsonObject? = null): TimelineSegment {
    val base = TimelineSegment(
        id = "free-${now.toEpochMilli()}",
        legIndex = 0,
        mode = mode.id,
        vehicleType = mode.vehicleType,
        startTime = now,
        endTime = now,
        duration = 0.0,
        distance = 0.0,
        end = end,
        raw = JsonObject(if (end != null) mapOf("end" to end) else emptyMap()),
    )
    val merged = base.patched(fresh)
    return merged.copy(mode = mode.id, endTime = now.plusMillis((merged.duration * 1000).toLong()))
}

/** A one-leg trip around [segments], for guiding to a place picked while roaming. */
fun roamTrip(segments: List<TimelineSegment>, mode: FreeMode, now: Instant): TripOption = TripOption(
    id = "free-${now.toEpochMilli()}",
    mode = mode.id,
    vehicleType = mode.vehicleType,
    totalDuration = segments.sumOf { it.duration },
    totalDistance = segments.sumOf { it.distance },
    segments = segments,
    startTime = now,
    endTime = segments.lastOrNull()?.endTime ?: now,
    isRecommended = false,
    rank = 1,
)

/** The waypoint a roam ends at once a place is picked, with the place when it is one. */
fun roamDestination(stop: AddedStop, placeId: String?): JsonObject = buildJsonObject {
    stop.label?.let { put("label", it) }
    putJsonObject("location") {
        put("lat", stop.location.lat)
        put("lng", stop.location.lng)
    }
    placeId?.let { id -> putJsonObject("place") { put("id", id) } }
}

/** Metres to add to the trip odometer for a move from [last] to [position]. */
fun odometerAdvance(last: Coordinates?, position: Coordinates, speed: Double): Double =
    if (last != null && speed > ODOMETER_MIN_SPEED) distanceMeters(last, position) else 0.0

/** Raises each hazard ahead once, though the path it lies on is replanned under it. */
class HazardWatch {
    private val raised = mutableSetOf<String>()

    fun update(horizon: NavRoute, puck: PuckState): HazardAhead? {
        if (!puck.snapped) return null
        val ahead = upcomingHazard(horizon, puck.s, puck.speed) ?: return null
        return if (raised.add(key(ahead.hazard))) ahead else null
    }

    private fun key(hazard: NavHazard): String {
        val at = hazard.coordinate?.let { "%.4f,%.4f".format(Locale.ROOT, it.lat, it.lng) } ?: hazard.startDistance.toString()
        return "${hazard.kind}:$at"
    }
}
