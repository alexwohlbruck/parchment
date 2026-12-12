package app.parchment.wear.components.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.FloatDecayAnimationSpec
import androidx.compose.animation.core.generateDecayAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.map.Inertia
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.ScreenPoint
import app.parchment.lib.map.Viewport
import kotlin.math.hypot

/**
 * The map's camera as Compose state (31i *Wear OS*). [camera] is read only while drawing, so a moving map redraws
 * without recomposing. Animations run under one mutex: a new touch cancels a coast or a zoom at once.
 */
@Stable
class MapCameraState(initial: WorldCamera, following: Boolean) {
    var camera by mutableStateOf(initial)
    var following by mutableStateOf(following)
    /** A finger is dragging the map. */
    var dragging by mutableStateOf(false)
    private var animating by mutableStateOf(false)

    /** A finger is down or an animation runs; the ring beyond the viewport waits until this is false. */
    val moving: Boolean get() = dragging || animating
    var viewport by mutableStateOf<Viewport?>(null)
        internal set

    private val motion = MutatorMutex()

    /** Stops a coast or zoom where it is. */
    suspend fun stop() = motion.mutate(MutatePriority.UserInput) {}

    fun pan(dx: Double, dy: Double) {
        val v = viewport ?: return
        camera = camera.panned(dx, dy, v)
    }

    fun zoomTo(zoom: Double, anchor: ScreenPoint? = null) {
        val v = viewport ?: return
        camera = camera.zoomedAbout(zoom, anchor ?: centre(v), v)
    }

    /** Coasts from a release at [vx], [vy] pixels a second, along a straight line. */
    suspend fun fling(vx: Float, vy: Float) = motion.mutate {
        val speed = hypot(vx, vy)
        if (speed <= Inertia.STOP_PX_PER_S) return@mutate
        val ux = vx / speed
        val uy = vy / speed
        animating = true
        try {
            var last = 0f
            Animatable(0f).animateDecay(speed, INERTIA) {
                val step = value - last
                last = value
                pan((ux * step).toDouble(), (uy * step).toDouble())
            }
        } finally {
            animating = false
        }
    }

    /** Zooms to [target] about [anchor] over [durationMs]; zero jumps there. */
    suspend fun animateZoom(target: Double, anchor: ScreenPoint? = null, durationMs: Int = ZOOM_MS) = motion.mutate {
        if (durationMs == 0) return@mutate zoomTo(target, anchor)
        animating = true
        try {
            Animatable(camera.zoom.toFloat()).animateTo(target.toFloat(), tween(durationMs)) { zoomTo(value.toDouble(), anchor) }
        } finally {
            animating = false
        }
    }

    /** Glides the centre to [to] and the zoom to [zoom] together. */
    suspend fun animateTo(to: WorldCamera, durationMs: Int = ZOOM_MS) = motion.mutate {
        val from = camera
        if (durationMs == 0) {
            camera = to.clamped()
            return@mutate
        }
        animating = true
        try {
            Animatable(0f).animateTo(1f, tween(durationMs)) {
                val t = value.toDouble()
                camera = WorldCamera(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t, from.zoom + (to.zoom - from.zoom) * t).clamped()
            }
        } finally {
            animating = false
        }
    }

    private fun centre(v: Viewport) = ScreenPoint(v.widthPx / 2, v.heightPx / 2)

    companion object {
        const val ZOOM_MS = 250
        private val INERTIA: DecayAnimationSpec<Float> = InertiaDecay().generateDecayAnimationSpec()
    }
}

/** [Inertia]'s exponential decay as a Compose decay spec, so `animateDecay` coasts exactly as the tests say. */
private class InertiaDecay : FloatDecayAnimationSpec {
    override val absVelocityThreshold = Inertia.STOP_PX_PER_S.toFloat()

    override fun getValueFromNanos(playTimeNanos: Long, initialValue: Float, initialVelocity: Float) =
        initialValue + Inertia.offsetAt(initialVelocity.toDouble(), playTimeNanos / 1e6).toFloat()

    override fun getDurationNanos(initialValue: Float, initialVelocity: Float) = (Inertia.durationMs(initialVelocity.toDouble()) * 1e6).toLong()

    override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: Float, initialVelocity: Float) =
        Inertia.velocityAt(initialVelocity.toDouble(), playTimeNanos / 1e6).toFloat()

    override fun getTargetValue(initialValue: Float, initialVelocity: Float) = initialValue + Inertia.restOffset(initialVelocity.toDouble()).toFloat()
}
