package app.parchment.lib.canvas

import app.parchment.lib.measure.destination
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/annotation-nodes.ts: the handles on a selected mark and what dragging them does.

/** [index] into positions, or -1 for a circle's radius handle. */
data class AnnotationNode(val index: Int, val position: Position, val radius: Boolean = false)

private val NO_HANDLES = setOf("text", "note", "doodle", "isochrone")

/** Words have no joints, a doodle is too many to grab, and a travel-time area is the engine's shape. */
fun hasHandles(annotation: CanvasAnnotation) = annotation.tool !in NO_HANDLES

fun annotationNodes(annotation: CanvasAnnotation): List<AnnotationNode> {
    val positions = annotation.positions
    val radius = annotation.radiusMeters
    if (annotation.tool == "circle" && radius != null && radius != 0.0) {
        val centre = positions.firstOrNull() ?: return emptyList()
        val east = destination(Coordinates(centre[1], centre[0]), radius, 90.0)
        return listOf(AnnotationNode(0, centre), AnnotationNode(-1, listOf(east.lng, east.lat), radius = true))
    }
    return positions.mapIndexed { i, p -> AnnotationNode(i, p) }
}

/** Midpoint handles on each edge, carrying the index a new vertex goes in at. */
fun annotationMidpoints(annotation: CanvasAnnotation): List<Pair<Int, Position>> {
    val positions = annotation.positions
    if (annotation.tool !in setOf("line", "route", "polygon") || positions.size < 2) return emptyList()
    val edges = if (annotation.tool == "polygon") positions.size else positions.size - 1
    return (0 until edges).map { i ->
        val a = positions[i]
        val b = positions[(i + 1) % positions.size]
        (i + 1) to listOf((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
    }
}

fun moveNode(annotation: CanvasAnnotation, node: AnnotationNode, to: Position): Map<String, JsonElement> =
    if (node.radius) mapOf("radiusMeters" to JsonPrimitive(turfDistance(annotation.positions[0], to)))
    else mapOf("positions" to positionsJson(annotation.positions.mapIndexed { i, p -> if (i == node.index) to else p }))

fun insertNode(annotation: CanvasAnnotation, index: Int, at: Position): Map<String, JsonElement> =
    mapOf("positions" to positionsJson(annotation.positions.toMutableList().apply { add(index, at) }))

/** Null when the shape can't spare a point. */
fun removeNode(annotation: CanvasAnnotation, index: Int): Map<String, JsonElement>? {
    if (annotation.positions.size <= (TOOL_MINIMUM[annotation.tool] ?: 1)) return null
    return mapOf("positions" to positionsJson(annotation.positions.filterIndexed { i, _ -> i != index }))
}

/** The whole mark shifted, with a route's path and a travel-time area along with it. */
fun translateAnnotation(annotation: CanvasAnnotation, from: Position, to: Position): Map<String, JsonElement> {
    val dLng = to[0] - from[0]
    val dLat = to[1] - from[1]
    fun shift(p: Position) = listOf(p[0] + dLng, p[1] + dLat) + p.drop(2)
    val patch = mutableMapOf<String, JsonElement>("positions" to positionsJson(annotation.positions.map(::shift)))
    annotation.routed?.let { r -> annotation.routedGeometry?.let { patch["routed"] = r.with("geometry", positionsJson(it.map(::shift))) } }
    annotation.isochrone?.let { iso -> annotation.isochroneRings?.let { rings -> patch["isochrone"] = iso.with("geometry", JsonArray(rings.map { ring -> positionsJson(ring.map(::shift)) })) } }
    return patch
}

/** What a tap does to the shape in progress: keep drawing, or commit with these positions. */
sealed interface DrawStep {
    data class Continue(val positions: List<Position>) : DrawStep
    data class Commit(val positions: List<Position>) : DrawStep
}

/**
 * The next state for a tap at [at] while drawing [tool] (`useCanvasAnnotations`' click handling). [closesPolygon]
 * says the tap landed on the first point, within reach on touch.
 */
fun drawStep(tool: String, positions: List<Position>, at: Position, closesPolygon: Boolean): DrawStep {
    if (tool == "polygon" && closesPolygon && positions.size >= 3) return DrawStep.Commit(positions)
    val next = positions + listOf(at)
    return if (tool in TOOL_AUTOCOMPLETES && isComplete(tool, next.size)) DrawStep.Commit(next) else DrawStep.Continue(next)
}

/** Undo while drawing takes the last point off. */
fun undoPoint(positions: List<Position>): List<Position> = positions.dropLast(1)

