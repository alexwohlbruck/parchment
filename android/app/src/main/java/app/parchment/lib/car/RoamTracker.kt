package app.parchment.lib.car

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.exp

/** The car between fixes in free roam: where to draw it and which way it faces. */
data class RoamPose(val position: Coordinates, val heading: Double?, val speed: Double)

private const val EASE_SEC = 0.6
private const val COAST_SEC = 2.0
/** Below this a fix's course is noise; the last good heading is kept. */
private const val HEADING_SPEED = 1.5
private const val COAST_SPEED = 0.7

/**
 * Carries the car on along its course between the 1 Hz fixes and eases out the jump each new fix makes, so the
 * free-roam camera and puck glide instead of stepping; the heading holds while the car is stopped.
 */
class RoamTracker {
    private var fix: Coordinates? = null
    private var fixAt = 0.0
    private var speed = 0.0
    private var heading: Double? = null
    private var correction = Coordinates(0.0, 0.0)

    fun push(position: Coordinates, speed: Double?, heading: Double?, tSec: Double) {
        val drawn = sample(tSec)?.position
        this.speed = speed ?: 0.0
        if (heading != null && this.speed >= HEADING_SPEED) this.heading = heading
        fix = position
        fixAt = tSec
        correction = drawn?.let { Coordinates(it.lat - position.lat, it.lng - position.lng) } ?: Coordinates(0.0, 0.0)
    }

    fun sample(tSec: Double): RoamPose? {
        val at = fix ?: return null
        val dt = (tSec - fixAt).coerceIn(0.0, COAST_SEC)
        val course = heading
        val base = if (speed > COAST_SPEED && course != null) projectLatLng(at, speed, course, dt) else at
        val decay = exp(-(tSec - fixAt).coerceAtLeast(0.0) / EASE_SEC)
        return RoamPose(Coordinates(base.lat + correction.lat * decay, base.lng + correction.lng * decay), course, speed)
    }
}

/** Moved less than this between fixes, their course is noise. */
private const val MIN_COURSE_METERS = 3.0

/**
 * Speed (m/s) and course from two fixes, for a provider that reports neither; null when they're too close in place or
 * time to say.
 */
fun courseBetween(from: Coordinates, fromSec: Double, to: Coordinates, toSec: Double): Pair<Double, Double>? {
    val dt = toSec - fromSec
    val moved = distanceMeters(from, to)
    if (dt <= 0 || moved < MIN_COURSE_METERS) return null
    return moved / dt to bearingDeg(from, to)
}
