package app.parchment.lib.guidance

import app.parchment.lib.directions.compassReliable
import kotlin.math.abs

// Which way the traveller faces. On foot the phone's compass leads; on a bike it
// leads only while they dawdle; anyone heading against the route shows their course.

/** Modes where the phone is in hand or on the bars, so it points the way the traveller does. */
private val COMPASS_MODES = setOf("walking", "cycling", "biking")
/** At or below this the compass alone sets the facing; at `COURSE_SPEED` the route does. */
private const val COMPASS_SPEED = 0.5
private const val COURSE_SPEED = 1.2
/** Tilt of a phone being looked at; beyond it the phone is likely upright in a pocket or face down. */
private const val MIN_TILT = -15.0
private const val MAX_TILT = 75.0
private const val COMPASS_SMOOTH_SEC = 0.25
private const val WEIGHT_SMOOTH_SEC = 0.4
/** Compass wobble the camera ignores, degrees. */
const val CAMERA_DEAD_BAND = 10.0

data class CompassReading(
    val heading: Double?,
    /** Degrees of uncertainty; negative when uncalibrated, null when the platform gives none. */
    val accuracy: Double?,
    /** Front-back tilt towards the viewer, degrees: 0 flat, 90 upright. */
    val tilt: Double?,
)

data class Facing(
    /** The puck's bearing. Null when neither the route, the course nor the compass says. */
    val bearing: Double?,
    val compass: Double?,
    /** How far the camera turns from the route towards the compass: 0 … 1. */
    val weight: Double,
)

data class FacingInput(
    /** Null when the puck's course is unknown. */
    val routeBearing: Double?,
    /** GPS course, only while it is trustworthy. */
    val course: Double?,
    val speed: Double,
    val mode: String,
    val compass: CompassReading,
)

private fun finite(value: Double?): Boolean = value != null && value.isFinite()

fun compassUsable(compass: CompassReading): Boolean {
    if (!finite(compass.heading)) return false
    if (!compassReliable(compass.accuracy)) return false
    val tilt = compass.tilt
    return tilt == null || (tilt >= MIN_TILT && tilt <= MAX_TILT)
}

/** How far the camera turns towards the compass. */
fun compassWeight(speed: Double, mode: String, compass: CompassReading): Double {
    if (mode !in COMPASS_MODES || !compassUsable(compass)) return 0.0
    val t = (speed - COMPASS_SPEED) / (COURSE_SPEED - COMPASS_SPEED)
    return 1 - t.coerceIn(0.0, 1.0)
}

/** How far the puck turns towards the compass: a walker's phone points their way at any pace. */
fun puckCompassWeight(speed: Double, mode: String, compass: CompassReading): Double {
    if (mode == "walking" && compassUsable(compass)) return 1.0
    return compassWeight(speed, mode, compass)
}

/** The route's bearing, unless the traveller is plainly moving against it. */
fun travelBearing(routeBearing: Double?, course: Double?): Double? {
    if (course == null || !course.isFinite()) return routeBearing
    return if (routeBearing == null || facesAway(course, routeBearing)) course else routeBearing
}

fun blendAngle(from: Double, to: Double, weight: Double): Double = normalizeDeg(from + angleDelta(from, to) * weight)

/** Keeps [held] until [target] strays more than [band] from it. */
fun holdBearing(held: Double?, target: Double, band: Double = CAMERA_DEAD_BAND): Double =
    if (held == null || abs(angleDelta(held, target)) > band) target else held

class FacingFilter {
    private var compass = createSpring(0.0)
    private var hasCompass = false
    private var cameraWeight = createSpring(0.0)
    private var puckWeight = createSpring(0.0)
    private var lastT: Double? = null

    fun update(input: FacingInput, t: Double): Facing {
        val dt = lastT?.let { (t - it).coerceIn(0.0, 0.2) } ?: 0.0
        lastT = t

        val cameraTarget = compassWeight(input.speed, input.mode, input.compass)
        val puckTarget = puckCompassWeight(input.speed, input.mode, input.compass)
        val heading = input.compass.heading
        if (puckTarget > 0 && heading != null && heading.isFinite()) {
            if (hasCompass) stepAngleSpring(compass, heading, COMPASS_SMOOTH_SEC, dt)
            else compass = createSpring(normalizeDeg(heading))
            hasCompass = true
        }
        fun step(spring: Spring, target: Double) =
            if (hasCompass) stepSpring(spring, target, WEIGHT_SMOOTH_SEC, dt).coerceIn(0.0, 1.0) else 0.0
        val weight = step(cameraWeight, cameraTarget)
        val puck = step(puckWeight, puckTarget)
        val compassValue = if (hasCompass) compass.value else null

        var bearing = travelBearing(input.routeBearing, input.course)
        if (compassValue != null && puck > 0) bearing = bearing?.let { blendAngle(it, compassValue, puck) } ?: compassValue
        return Facing(bearing, compassValue, weight)
    }

    fun reset() {
        hasCompass = false
        cameraWeight = createSpring(0.0)
        puckWeight = createSpring(0.0)
        lastT = null
    }
}
