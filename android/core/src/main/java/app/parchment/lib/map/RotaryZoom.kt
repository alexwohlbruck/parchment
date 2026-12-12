package app.parchment.lib.map

import kotlin.math.floor
import kotlin.math.sign

/**
 * Crown and bezel input to zoom (31i *Rotary zoom*). A high-resolution crown zooms continuously, [pixelsPerZoom]
 * scroll pixels a level; a low-resolution bezel moves [DETENT_ZOOM] per click whatever its pixel count.
 */
object RotaryZoom {
    const val DETENT_ZOOM = 0.5

    /** About three levels a full turn: a crown scrolls roughly three screens of a list per turn. */
    const val SCREENS_PER_ZOOM = 1.0

    fun delta(scrollPixels: Float, pixelsPerZoom: Float, lowRes: Boolean): Double = when {
        scrollPixels == 0f -> 0.0
        lowRes -> DETENT_ZOOM * sign(scrollPixels.toDouble())
        else -> scrollPixels / pixelsPerZoom.toDouble()
    }

    /** How many whole levels lie between [from] and [to], for one tick of haptics each. */
    fun levelsCrossed(from: Double, to: Double): Int = kotlin.math.abs(floor(to).toInt() - floor(from).toInt())

    /** True when [to] has just reached an end of [range] that [from] wasn't at. */
    fun hitEnd(from: Double, to: Double, range: ZoomRange = ZoomRange.DEFAULT): Boolean =
        (to <= range.min && from > range.min) || (to >= range.max && from < range.max)
}
