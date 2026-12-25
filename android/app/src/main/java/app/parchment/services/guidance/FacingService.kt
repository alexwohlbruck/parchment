package app.parchment.services.guidance

import app.parchment.lib.directions.MIN_COURSE_SPEED
import app.parchment.lib.guidance.Facing
import app.parchment.lib.guidance.FacingFilter
import app.parchment.lib.guidance.FacingInput
import app.parchment.lib.guidance.headingKnown
import app.parchment.lib.guidance.segmentAt
import app.parchment.services.device.CompassService
import app.parchment.stores.guidance.GuidanceStore

// The web's facing.service.ts: the traveller's facing for the frame being drawn, shared by the puck, the vehicle
// and the camera so they never disagree.

/** A course older than this no longer says which way the traveller is going. */
private const val COURSE_MAX_AGE_SEC = 4.0
/** One sample per drawn frame, however many callers ask. */
private const val FRAME_SEC = 1.0 / 120

class FacingService(private val store: GuidanceStore, private val compass: CompassService) {
    private val filter = FacingFilter()
    private var lastT = Double.NaN
    private var last: Facing? = null
    private var release: (() -> Unit)? = null

    /** Holds the compass while guidance runs, in the background too. */
    fun guiding(on: Boolean) {
        compass.guiding = on
        if (on && release == null) release = compass.acquire()
        if (!on) {
            release?.invoke()
            release = null
        }
    }

    fun sample(t: Double = System.currentTimeMillis() / 1000.0): Facing? {
        if (!lastT.isNaN() && Math.abs(t - lastT) < FRAME_SEC) return last
        lastT = t
        val puck = store.samplePuck()
        val route = store.state.value.route
        if (puck == null || route == null) {
            filter.reset()
            last = null
            return null
        }
        compass.setPosition(puck.position.lat, puck.position.lng)
        val fix = store.lastFix()
        val speed = fix?.speed
        val course = fix?.heading?.takeIf { speed != null && speed >= MIN_COURSE_SPEED && t - fix.t <= COURSE_MAX_AGE_SEC }
        last = filter.update(
            FacingInput(
                routeBearing = puck.bearing.takeIf { headingKnown(puck.snapped, puck.speed) },
                course = course,
                speed = puck.speed,
                mode = segmentAt(route, puck.s)?.mode ?: "driving",
                compass = compass.reading.value,
            ),
            t,
        )
        return last
    }
}
