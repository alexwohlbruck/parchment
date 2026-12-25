package app.parchment.lib.guidance

import app.parchment.types.Coordinates

/** Where the follow camera puts the map this frame; [focal] is the puck's place, 0 (top) … 1 (bottom) of the map. */
data class FollowFrame(val at: Coordinates, val zoom: Double, val pitch: Double, val bearing: Double, val focal: Double)

/** How far the zoom buttons can take the follow camera from its framing, in zoom levels. */
const val MAX_FOLLOW_ZOOM_OFFSET = 4.0

/**
 * The guidance follow camera the phone and the car both run: the framing for the puck, held against small changes and
 * sprung toward. The zoom buttons shift it by [zoomOffset] and following carries on, still closing in on each turn.
 */
class GuidanceFollowCamera {
    val springs = CameraSprings()
    private val speed = FramingSpeed()
    private var heldZoom: Double? = null
    private var heldFacing: Double? = null

    var zoomOffset = 0.0
        private set

    fun nudgeZoom(by: Double) {
        zoomOffset = (zoomOffset + by).coerceIn(-MAX_FOLLOW_ZOOM_OFFSET, MAX_FOLLOW_ZOOM_OFFSET)
    }

    /** Back to the camera's own framing, jumping rather than easing from wherever the map was left. */
    fun reset() {
        springs.reset()
    }

    /** Keeps the compass bearing held through every frame, following or not, so resuming doesn't swing. */
    fun hold(facing: Facing?): FacingPull? {
        heldFacing = facing?.compass?.let { holdBearing(heldFacing, it) }
        return heldFacing?.takeIf { facing != null && facing.weight > 0 }?.let { FacingPull(it, facing!!.weight) }
    }

    /** The next frame for [puck], drawn at [shown], in a map [heightDp] tall; [dt] is seconds since the last frame. */
    fun frame(
        route: NavRoute,
        puck: PuckState,
        shown: Coordinates,
        mode: CameraMode,
        bearingMode: BearingMode,
        heightDp: Double,
        facing: FacingPull?,
        nowMs: Long,
        dt: Double,
    ): FollowFrame {
        val travelMode = travelModeAt(route, puck.s)
        val target = frameCamera(
            FramingInput(
                route, puck, mode, bearingMode, travelMode, heightDp,
                speed = speed.step(framingSpeed(route, puck, travelMode), nowMs / 1000.0),
                facing = facing,
            ),
        )
        val held = holdZoom(heldZoom, target.zoom, target.framingManeuver).also { heldZoom = it }
        return FollowFrame(shown, springs.zoom(held + zoomOffset, dt), springs.pitch(target.pitch, dt), springs.bearing(target.bearing, dt), target.focal)
    }
}
