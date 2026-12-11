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

/**
 * A tap on the dot at [index] (`removePointAt`): the first dot closes an open path of 3 or more points, or reopens a
 * closed one; any other dot removes its point.
 */
fun removeMeasurePoint(points: List<Coordinates>, index: Int): List<Coordinates> {
    val closed = isClosedPath(points)
    return when {
        index == 0 && points.size >= 3 && !closed -> points + points[0]
        index == 0 && closed -> points.dropLast(1)
        else -> points.filterIndexed { i, _ -> i != index }
    }
}

/** The dot at [index] moved to [to]; the first point of a closed path takes its repeat with it. */
fun moveMeasurePoint(points: List<Coordinates>, index: Int, to: Coordinates): List<Coordinates> {
    if (index !in points.indices) return points
    val closed = isClosedPath(points)
    return points.toMutableList().apply {
        this[index] = to
        if (closed && index == 0) this[lastIndex] = to
    }
}

/** The dots a path shows: a closed path doesn't repeat its first. */
fun measureDots(points: List<Coordinates>): List<Coordinates> = if (isClosedPath(points)) points.dropLast(1) else points
