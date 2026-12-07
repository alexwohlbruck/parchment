package app.parchment.lib.guidance

// The state machine of the web's composables/guidance/useGuidanceCamera.ts, without the map: following, free and
// overview, the resume timer, and the camera button.

/** Free browsing goes back to following this long after the last gesture ends. */
const val AUTO_RESUME_MS = 10_000L

class GuidanceCameraState {
    var state = CameraState.Following
        private set
    /** When free browsing resumes following, in the caller's clock, ms. */
    var resumeAtMs: Long? = null
        private set

    val following get() = state == CameraState.Following

    fun gestureBegan() {
        resumeAtMs = null
        state = stateAfterGesture(state)
    }

    fun gestureEnded(nowMs: Long) {
        if (state != CameraState.Free) return
        resumeAtMs = nowMs + AUTO_RESUME_MS
    }

    /** True once, when the resume timer runs out and following picks up again. */
    fun resumeIfDue(nowMs: Long): Boolean {
        val at = resumeAtMs ?: return false
        if (state != CameraState.Free || nowMs < at) return false
        follow()
        return true
    }

    fun follow() {
        state = CameraState.Following
        resumeAtMs = null
    }

    fun overview() {
        state = CameraState.Overview
        resumeAtMs = null
    }

    /** Arrived: the camera settles on the destination and stays where the user leaves it. */
    fun arrive() {
        state = CameraState.Free
        resumeAtMs = null
    }

    /** The camera button: resumes following when free or in overview; otherwise the next mode to switch to, else null. */
    fun pressCameraButton(current: CameraMode, budget: NavPowerBudget): CameraMode? {
        if (!following) {
            follow()
            return null
        }
        return nextCameraMode(current, budget)
    }
}

/** The camera button's next mode, skipping any the power budget flattens. */
fun nextCameraMode(current: CameraMode, budget: NavPowerBudget): CameraMode {
    val modes = CameraMode.cycle.filter { navCameraMode(it, budget) == it }
    return modes[(modes.indexOf(current) + 1) % modes.size]
}
