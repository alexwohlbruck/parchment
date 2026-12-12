package app.parchment.lib.directions

import kotlin.math.max
import kotlin.math.roundToInt

// The web's lib/directions/start-motion.ts: which way the traveller faces at a current-location origin.

/** Below this the GPS course is noise. */
const val MIN_COURSE_SPEED = 1.0
private const val MAX_COMPASS_ERROR = 30.0

/** Above this a cyclist is riding with traffic and cannot simply turn round (server lib/directions/start-heading.ts). */
const val HELD_CYCLING_SPEED = 4.0

/** Whether the route must leave the way the traveller faces, rather than have them turn round. */
fun holdsStartHeading(mode: String, speed: Double?): Boolean = when (mode) {
    "driving" -> true
    "cycling", "biking" -> (speed ?: 0.0) > HELD_CYCLING_SPEED
    else -> false
}

data class HeadingSources(val course: Double?, val speed: Double?, val compass: Double?, val compassAccuracy: Double? = null)

data class StartMotion(val heading: Int? = null, val speed: Double? = null)

private fun Double?.usable(): Boolean = this != null && isFinite()

fun compassReliable(accuracy: Double?): Boolean = accuracy == null || (accuracy >= 0 && accuracy <= MAX_COMPASS_ERROR)

/** Their course while moving, else a calibrated compass. */
fun travellerHeading(sources: HeadingSources): Double? {
    if (sources.course.usable() && sources.speed.usable() && sources.speed!! >= MIN_COURSE_SPEED) return sources.course
    if (!sources.compass.usable()) return null
    return if (compassReliable(sources.compassAccuracy)) sources.compass else null
}

fun startMotion(sources: HeadingSources): StartMotion = StartMotion(
    heading = travellerHeading(sources)?.let { it.roundToInt() % 360 },
    speed = sources.speed?.takeIf { it.isFinite() }?.let { max(0.0, it) },
)
