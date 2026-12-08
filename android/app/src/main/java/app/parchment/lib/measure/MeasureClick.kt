package app.parchment.lib.measure

import app.parchment.types.Coordinates

// The web's lib/measure/measure-click.ts.

/** Where a tap on a measurement lands: inserted into a segment, closing the loop, or appended; null does nothing. */
fun nextMeasurePoints(
    points: List<Coordinates>,
    click: MeasureClick,
    project: Project,
    closed: Boolean,
    thresholds: MeasureThresholds = POINTER_THRESHOLDS,
): List<Coordinates>? {
    if (project(click.at) == null) return points + click.at

    findSegmentToInsert(points, click, project, thresholds.insertPx)?.let { insert ->
        val start = project(points[insert.segmentIndex])
        val end = project(points[insert.segmentIndex + 1])
        val at = project(insert.point)
        val nearStart = start != null && at != null && distancePx(at, start) < thresholds.vertexPx
        val nearEnd = end != null && at != null && distancePx(at, end) < thresholds.vertexPx
        if (!nearStart && !nearEnd) return points.toMutableList().apply { add(insert.segmentIndex + 1, insert.point) }
    }

    if (closed) return null
    if (shouldCloseLoop(points, click, project, thresholds.closePx)) return points + points[0]
    return points + click.at
}

enum class CrosshairActionKind { Add, Close, Open, None }

/** What placing at the crosshair would do, so the button can say it before it's pressed. */
data class CrosshairAction(val kind: CrosshairActionKind, val next: List<Coordinates>?)

fun measureCrosshairAction(
    points: List<Coordinates>,
    at: MeasureClick,
    project: Project,
    thresholds: MeasureThresholds = POINTER_THRESHOLDS,
): CrosshairAction {
    val closed = isClosedPath(points)
    if (closed && shouldCloseLoop(points, at, project, thresholds.closePx)) return CrosshairAction(CrosshairActionKind.Open, points.dropLast(1))
    val next = nextMeasurePoints(points, at, project, closed, thresholds) ?: return CrosshairAction(CrosshairActionKind.None, null)
    return CrosshairAction(if (!closed && isClosedPath(next)) CrosshairActionKind.Close else CrosshairActionKind.Add, next)
}
