package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import java.util.Locale

// The web's lib/guidance/free-roam.ts: free roam has no route, so it follows the path ahead instead, a short plan
// straight on from the traveller, replanned when they leave it or near its end.

/** How far ahead the path is planned ([ahead]), and how close to its end it is replanned ([refresh]), in metres. */
enum class FreeMode(val id: String, val ahead: Double, val refresh: Double) {
    Driving("driving", 3000.0, 1000.0),
    Cycling("cycling", 1200.0, 400.0),
    Walking("walking", 500.0, 150.0),
}

/** Below this the puck is idling and its jitter isn't distance travelled. */
private const val ODOMETER_MIN_SPEED = 0.5

fun freeModeFor(mode: String): FreeMode? = canonicalMode(mode).let { key -> FreeMode.entries.firstOrNull { it.id == key } }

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
