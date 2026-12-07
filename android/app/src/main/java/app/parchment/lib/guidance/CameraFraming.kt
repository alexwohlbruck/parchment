package app.parchment.lib.guidance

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
