package app.parchment.lib.map

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * Coasting after a fling: velocity falls by [RATE_PER_MS] each millisecond, as a scroll view's normal deceleration,
 * the same constant watchOS uses. Both axes share one time constant, so a diagonal fling keeps its direction.
 */
object Inertia {
    const val RATE_PER_MS = 0.998

    /** Below this speed, in pixels a second, the map has stopped. */
    const val STOP_PX_PER_S = 20.0

    private val k = -ln(RATE_PER_MS)

    fun velocityAt(v0PxPerS: Double, ms: Double): Double = v0PxPerS * RATE_PER_MS.pow(ms)

    /** Distance covered after [ms], in pixels. */
    fun offsetAt(v0PxPerS: Double, ms: Double): Double = v0PxPerS / 1000.0 * (1 - RATE_PER_MS.pow(ms)) / k

    /** Where the fling comes to rest if nothing stops it. */
    fun restOffset(v0PxPerS: Double): Double = v0PxPerS / 1000.0 / k

    /** When the speed drops below [STOP_PX_PER_S]; zero for a fling that never got going. */
    fun durationMs(v0PxPerS: Double): Double = if (abs(v0PxPerS) <= STOP_PX_PER_S) 0.0 else ln(STOP_PX_PER_S / abs(v0PxPerS)) / ln(RATE_PER_MS)
}
