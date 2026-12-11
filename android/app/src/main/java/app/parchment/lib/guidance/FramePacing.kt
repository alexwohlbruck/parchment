package app.parchment.lib.guidance

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

// From the web's lib/guidance/frame-pacing.ts.

/** The fastest the camera draws while it turns or zooms, roughly a 60 Hz display. */
const val MIN_FRAME_MS = 16.0
/** Sliding straight on, it never needs more than 30 fps. */
const val MIN_PAN_FRAME_MS = 33.0
/** With the next turn this many seconds off or more, the map is only scrolling straight on. */
const val CRUISE_SECONDS = 20.0
/** Cruising, the view steps twice as far between frames, at no more than 10 fps. */
private const val CRUISE_STEP_GAIN = 2.0
const val MIN_CRUISE_FRAME_MS = 100.0
/** Edge swing above this, px/s, is a camera still settling, which wants every frame it can get. */
private const val CRUISE_SWING_PX_PER_SEC = 4.0
/** Following, labels ride the map between placements, so they are placed no more often than this. */
const val FOLLOW_PLACEMENT_MS = 600.0
/** Moving, however slowly, the map still steps at least this often. */
const val MAX_MOVING_FRAME_MS = 500.0
/** At a standstill: enough to keep the puck and labels current. */
const val STILL_FRAME_MS = 1000.0
/** Screen motion under this, px/s, is a standstill. */
private const val STILL_PX_PER_SEC = 0.5
/** How far a point near the screen's edge sits from its centre, px. */
private const val EDGE_RADIUS_PX = 400.0
/** Ground nearer the bottom of a pitched view slides faster than at its centre. */
private const val PITCH_GAIN = 1.5

data class CameraMotion(
    /** m/s along the route. */
    val speed: Double,
    val zoom: Double,
    val lat: Double,
    val pitch: Double,
    /** Spring velocities: zoom levels, degrees and degrees per second. */
    val zoomVelocity: Double = 0.0,
    val bearingVelocity: Double = 0.0,
    val pitchVelocity: Double = 0.0,
)

data class ScreenSpeed(val pan: Double, val swing: Double)

/** How fast the view slides across the screen, and how fast its edges swing as it turns, tilts and zooms; px/s. */
fun screenSpeed(motion: CameraMotion): ScreenSpeed {
    val pitchGain = 1 + (PITCH_GAIN - 1) * min(1.0, motion.pitch / 60)
    val rad = Math.PI / 180
    return ScreenSpeed(
        pan = motion.speed / metersPerPixel(motion.zoom, motion.lat) * pitchGain,
        swing = (abs(motion.bearingVelocity) * rad + abs(motion.pitchVelocity) * rad + abs(motion.zoomVelocity) * ln(2.0)) * EDGE_RADIUS_PX,
    )
}

/** The frame interval, ms, that moves the view by about [stepPx] a frame; coarser while [cruising] between turns. */
fun frameIntervalFor(motion: CameraMotion, stepPx: Double, cruising: Boolean = false): Double {
    val (pan, swing) = screenSpeed(motion)
    val pxPerSec = pan + swing
    if (pxPerSec < STILL_PX_PER_SEC) return STILL_FRAME_MS
    if (swing > pan) return min(MAX_MOVING_FRAME_MS, max(MIN_FRAME_MS, 1000 * stepPx / pxPerSec))
    val calm = cruising && swing < CRUISE_SWING_PX_PER_SEC
    val floor = if (calm) MIN_CRUISE_FRAME_MS else MIN_PAN_FRAME_MS
    val step = if (calm) stepPx * CRUISE_STEP_GAIN else stepPx
    return min(MAX_MOVING_FRAME_MS, max(floor, 1000 * step / pxPerSec))
}
