package app.parchment.lib.guidance

import app.parchment.lib.directions.MIN_COURSE_SPEED
import app.parchment.lib.directions.holdsStartHeading
import kotlin.math.abs
import kotlin.math.roundToInt

// The web's lib/guidance/turn-around.ts. Walkers and slow cyclists are routed without regard to which way they face,
// so guidance tells them to turn round when they start off facing away, or whenever they set off the wrong way.

const val TURN_AROUND_DEGREES = 110.0
const val ALIGNED_DEGREES = 60.0

/** Progress along the route that shows the traveller found the way. */
private const val UNDER_WAY_METERS = 30.0

/** Modes told when they head the wrong way along the route; drivers get a reroute instead. */
private val WRONG_WAY_MODES = setOf("walking", "cycling", "biking")

/** How long a traveller must keep moving the wrong way before being told. */
private const val WRONG_WAY_SEC = 4.0

enum class Cardinal(val id: String) {
    North("north"), Northeast("northeast"), East("east"), Southeast("southeast"),
    South("south"), Southwest("southwest"), West("west"), Northwest("northwest"),
}

fun cardinal(bearing: Double): Cardinal = Cardinal.entries[(normalizeDeg(bearing) / 45).roundToInt() % 8]

/** Whether [mode] is routed without the start heading, so the traveller may need to turn round. */
fun turnsRound(mode: String, speed: Double?): Boolean = mode in WRONG_WAY_MODES && !holdsStartHeading(mode, speed)

fun facesAway(heading: Double, routeBearing: Double): Boolean = abs(angleDelta(heading, routeBearing)) > TURN_AROUND_DEGREES

/** [s] is distance along the route; [t] seconds. */
data class TravelPose(
    val mode: String,
    val speed: Double?,
    val heading: Double?,
    val routeBearing: Double,
    val s: Double,
    val t: Double,
)

/** Raises a turn-around when the traveller faces away at the start, or heads the wrong way later on. */
class TurnAroundWatch(private val startS: Double = 0.0) {
    private var atStart = true
    private var raised = false
    private var awaySince: Double? = null

    val active: Boolean get() = raised

    /** True the moment a turn-around is raised. */
    fun update(pose: TravelPose): Boolean {
        if (!turnsRound(pose.mode, pose.speed) || pose.s - startS > UNDER_WAY_METERS) atStart = false
        if (pose.mode !in WRONG_WAY_MODES) return clear()
        val heading = pose.heading ?: return false
        val delta = abs(angleDelta(heading, pose.routeBearing))
        if (delta < ALIGNED_DEGREES) {
            atStart = false
            return clear()
        }
        if (delta <= TURN_AROUND_DEGREES || raised) {
            awaySince = null
            return false
        }
        if (atStart) return raise()
        if ((pose.speed ?: 0.0) < MIN_COURSE_SPEED) {
            awaySince = null
            return false
        }
        val since = awaySince ?: pose.t.also { awaySince = it }
        return if (pose.t - since >= WRONG_WAY_SEC) raise() else false
    }

    private fun raise(): Boolean {
        raised = true
        awaySince = null
        return true
    }

    private fun clear(): Boolean {
        raised = false
        awaySince = null
        return false
    }
}
