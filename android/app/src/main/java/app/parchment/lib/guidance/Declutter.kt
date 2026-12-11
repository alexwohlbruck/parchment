package app.parchment.lib.guidance

import kotlin.math.hypot

// From the web's lib/guidance/declutter.ts.

data class ScreenPoint(val x: Double, val y: Double)

/** Which points survive, taken in priority order, so no two kept ones are nearer than [minPx]. */
fun declutter(points: List<ScreenPoint>, minPx: Double): List<Boolean> {
    val kept = mutableListOf<ScreenPoint>()
    return points.map { point ->
        val crowded = kept.any { hypot(it.x - point.x, it.y - point.y) < minPx }
        if (!crowded) kept += point
        !crowded
    }
}

data class ScreenBox(val left: Double, val top: Double, val right: Double, val bottom: Double)

/** Whether two boxes come within [margin] px of each other. */
fun boxesCrowd(a: ScreenBox, b: ScreenBox, margin: Double = 0.0): Boolean =
    a.left - margin < b.right && b.left - margin < a.right && a.top - margin < b.bottom && b.top - margin < a.bottom
