package app.parchment.lib.map.camera

import kotlin.math.max
import kotlin.math.min

// The web's lib/map/camera/map-padding.ts (`calculateFitPadding`).

data class Rect(val x: Double, val y: Double, val width: Double, val height: Double)

data class Padding(val top: Double, val right: Double, val bottom: Double, val left: Double)

private const val MARGIN_X_FRACTION = 0.05
private const val MARGIN_Y_FRACTION = 0.08
private const val MIN_MARGIN = 16.0
private const val MAX_MARGIN = 100.0

/** Padding for fitting bounds into [visibleArea]: each side's obstruction plus a margin scaled to the viewport. */
fun calculateFitPadding(visibleArea: Rect, viewportWidth: Double, viewportHeight: Double, tight: Boolean = false): Padding {
    fun clamp(v: Double) = if (tight) MIN_MARGIN else max(MIN_MARGIN, min(MAX_MARGIN, v))
    val marginX = clamp(viewportWidth * MARGIN_X_FRACTION)
    val marginY = clamp(viewportHeight * MARGIN_Y_FRACTION)
    return Padding(
        top = max(0.0, visibleArea.y) + marginY,
        right = max(0.0, viewportWidth - (visibleArea.x + visibleArea.width)) + marginX,
        bottom = max(0.0, viewportHeight - (visibleArea.y + visibleArea.height)) + marginY,
        left = max(0.0, visibleArea.x) + marginX,
    )
}
