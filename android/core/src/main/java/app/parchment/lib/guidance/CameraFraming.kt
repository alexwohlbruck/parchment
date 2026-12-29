package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// From the web's lib/guidance/camera-framing.ts: where the navigation camera wants to be, how much road ahead to
// show, how tilted, and which way up. Springs in the camera smooth the result.

enum class CameraMode(val id: String) {
    NorthUp("north-up"),
    HeadingUp("heading-up"),
    Follow3d("follow-3d");

    companion object {
        /** The order the camera button steps through. */
        val cycle = listOf(Follow3d, HeadingUp, NorthUp)

        fun of(id: String): CameraMode? = entries.firstOrNull { it.id == id }
    }
}

enum class BearingMode(val id: String) { Straight("straight"), LookAhead("look-ahead") }

data class CameraTuning(
    /** Seconds of travel the cruising view shows ahead of the puck. */
    val aheadSeconds: Double = 25.0,
    /** A maneuver closer than this many seconds takes over the framing. */
    val maneuverSeconds: Double = 12.0,
    /** Road shown past a maneuver, metres. */
    val pastManeuver: Double = 100.0,
    val cruisePitch: Double = 55.0,
    val maneuverPitch: Double = 35.0,
    /** Puck position as a fraction of the visible map height, from the top. */
    val focal: Double = 0.86,
    /** Look-ahead bearing: seconds of travel to aim at, and the clamp. */
    val lookAheadSeconds: Double = 4.0,
    val lookAheadMaxDeg: Double = 45.0,
)

val DEFAULT_CAMERA_TUNING = CameraTuning()

/** Room kept under the puck for the road-name pill, px. */
const val PUCK_FOOTROOM = 84.0
/** Zoom is sized to this share of the map, so a lower puck shows more road ahead rather than zooming in. */
private const val FRAMED_SHARE = 0.72
private const val TILE_SIZE = 512.0
/** WGS84 equatorial circumference, the width of the web-mercator world. */
const val EQUATOR_CIRCUMFERENCE_M = 40_075_016.686

/** Where the puck sits, 0 (top) … 1 (bottom) of the visible map; low on screen, but never so low the road name is cut off. */
fun puckFocal(mode: CameraMode, tuning: CameraTuning, visibleHeight: Double): Double {
    if (mode == CameraMode.NorthUp) return 0.5
    return max(0.5, min(tuning.focal, 1 - PUCK_FOOTROOM / max(1.0, visibleHeight)))
}

fun metersPerPixel(zoom: Double, lat: Double): Double =
    EQUATOR_CIRCUMFERENCE_M * cos(Math.toRadians(lat)) / (TILE_SIZE * 2.0.pow(zoom))

/** Zoom at which [meters] of ground spans [pixels] of screen, foreshortened by pitch. */
fun zoomForGroundSpan(meters: Double, pixels: Double, lat: Double, pitch: Double): Double {
    val stretch = 1 / max(0.35, cos(Math.toRadians(pitch)))
    val mpp = meters / max(1.0, pixels) / stretch
    return ln(EQUATOR_CIRCUMFERENCE_M * cos(Math.toRadians(lat)) / (TILE_SIZE * mpp)) / ln(2.0)
}

/** The compass's pull on the view while the traveller dawdles. */
data class FacingPull(val bearing: Double, val weight: Double)

data class FramingInput(
    val route: NavRoute,
    val puck: PuckState,
    val mode: CameraMode,
    val bearingMode: BearingMode,
    val travelMode: String,
    /** Height of the unobstructed map, px. */
    val visibleHeight: Double,
    /** Speed to size the view for, m/s; the puck's, floored by [framingSpeed], when null. */
    val speed: Double? = null,
    val tuning: CameraTuning = DEFAULT_CAMERA_TUNING,
    val facing: FacingPull? = null,
)

data class CameraTarget(
    val zoom: Double,
    val pitch: Double,
    val bearing: Double,
    /** 0 (top) … 1 (bottom) of the visible map where the puck sits. */
    val focal: Double,
    /** Seconds until the next framed maneuver; infinity when none is near. */
    val secondsToManeuver: Double,
    /** A maneuver is close enough to be sizing the view instead of speed. */
    val framingManeuver: Boolean,
)

private val FRAMED_TYPE = Regex("turn|roundabout|destination|arrive")
private val UNFRAMED_TYPE = Regex("keep|merge")

/** Continue, keep, merge and ramps don't change which road you're on; framing ignores them. */
private fun isFramedManeuver(step: NavStep): Boolean {
    val type = step.instruction.type
    return step.instruction.modifier != "straight" && FRAMED_TYPE.containsMatchIn(type) && !UNFRAMED_TYPE.containsMatchIn(type)
}

private fun framedManeuversAhead(route: NavRoute, puck: PuckState, within: Double): List<NavStep> {
    val ahead = mutableListOf<NavStep>()
    for (step in route.steps.drop(puck.stepIndex + 1)) {
        if (step.startDistance - puck.s > within) break
        if (step.startDistance > puck.s + 1 && isFramedManeuver(step)) ahead += step
    }
    return ahead
}

/** Speed the view is sized for: not below a share of the limit, so a red light doesn't zoom in. */
fun framingSpeed(route: NavRoute, puck: PuckState, travelMode: String): Double {
    if (travelMode != "driving") return max(puck.speed, if (travelMode == "cycling") 4.0 else 1.3)
    val edge = edgeAt(route, puck.s)
    val limitKmh = edge?.speedLimit ?: edge?.averageSpeed
    val floor = if (limitKmh != null && limitKmh != 0.0) limitKmh / 3.6 * 0.7 else 6.0
    return max(puck.speed, floor)
}

private fun lookAheadBearing(route: NavRoute, puck: PuckState, tuning: CameraTuning): Double {
    val distance = max(50.0, puck.speed * tuning.lookAheadSeconds)
    val target = drawnPoint(route, min(route.length, puck.s + distance))
    if (target.lat == puck.position.lat && target.lng == puck.position.lng) return puck.bearing
    val delta = angleDelta(puck.bearing, bearingDeg(puck.position, target))
    return normalizeDeg(puck.bearing + delta.coerceIn(-tuning.lookAheadMaxDeg, tuning.lookAheadMaxDeg))
}

fun frameCamera(input: FramingInput): CameraTarget {
    val (route, puck, mode, _, travelMode, visibleHeight, _, tuning, facing) = input
    val range = modeProfile(travelMode).camera
    val speed = input.speed ?: framingSpeed(route, puck, travelMode)

    val cruise = min(range.maxAhead, max(range.minAhead, speed * tuning.aheadSeconds))
    // Do not turn the camera toward a maneuver on the abandoned road.
    val onLine = puck.snapped && !puck.loose
    val upcoming = if (onLine) framedManeuversAhead(route, puck, cruise) else emptyList()
    // Dense junctions (downtown) pull the view in; open road lets it out.
    var ahead = max(range.minAhead, cruise / (1 + 0.15 * upcoming.size))
    var pitch = if (mode == CameraMode.Follow3d) tuning.cruisePitch * range.pitchScale else 0.0

    val maneuver = upcoming.firstOrNull()
    val toManeuver = maneuver?.let { it.startDistance - puck.s } ?: Double.POSITIVE_INFINITY
    val zone = max(range.minManeuverZone, speed * tuning.maneuverSeconds)
    val framingManeuver = maneuver != null && toManeuver < zone
    if (framingManeuver) {
        val closeness = 1 - toManeuver / zone
        val framed = max(range.minAhead, toManeuver + tuning.pastManeuver)
        ahead = min(ahead, max(framed, ahead * (1 - closeness)))
        if (mode == CameraMode.Follow3d) {
            val turnPitch = tuning.maneuverPitch * range.pitchScale
            pitch += (turnPitch - pitch) * closeness
        }
    }

    val focal = puckFocal(mode, tuning, visibleHeight)
    val aheadPixels = visibleHeight * min(focal, FRAMED_SHARE)
    val zoom = zoomForGroundSpan(ahead, aheadPixels, puck.position.lat, pitch).coerceIn(range.minZoom, range.maxZoom)

    val course = if (onLine && input.bearingMode == BearingMode.LookAhead) lookAheadBearing(route, puck, tuning) else puck.bearing
    val bearing = when {
        mode == CameraMode.NorthUp -> 0.0
        facing != null -> normalizeDeg(course + angleDelta(course, facing.bearing) * facing.weight)
        else -> course
    }

    return CameraTarget(
        zoom = zoom,
        pitch = pitch,
        bearing = bearing,
        focal = focal,
        secondsToManeuver = if (maneuver != null) toManeuver / max(0.5, puck.speed) else Double.POSITIVE_INFINITY,
        framingManeuver = framingManeuver,
    )
}
