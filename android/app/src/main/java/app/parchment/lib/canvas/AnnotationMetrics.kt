package app.parchment.lib.canvas

import app.parchment.lib.measure.circleAreaSquareMeters
import app.parchment.lib.measure.circleCircumferenceMeters
import app.parchment.lib.measure.pathLengthMeters
import app.parchment.lib.measure.polygonAreaSquareMeters
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// The web's lib/canvas/annotation-metrics.ts.

enum class MetricKind { Length, Area }

/** [key] names the string under `canvases.annotations.metrics`. */
data class AnnotationMetric(val kind: MetricKind, val key: String, val value: Double)

private fun coords(positions: List<Position>) = positions.map { Coordinates(it[1], it[0]) }

fun annotationMetrics(annotation: CanvasAnnotation): List<AnnotationMetric> = when (annotation.tool) {
    "line", "doodle" -> listOf(AnnotationMetric(MetricKind.Length, "length", pathLengthMeters(coords(annotation.positions))))
    "route" -> listOf(
        AnnotationMetric(MetricKind.Length, "length", pathLengthMeters(coords(annotation.routedGeometry?.takeIf { annotation.routed != null } ?: annotation.positions))),
    )
    "circle" -> annotation.radiusMeters?.takeIf { it != 0.0 }?.let { radius ->
        listOf(
            AnnotationMetric(MetricKind.Length, "radius", radius),
            AnnotationMetric(MetricKind.Length, "circumference", circleCircumferenceMeters(radius)),
            AnnotationMetric(MetricKind.Area, "area", circleAreaSquareMeters(radius)),
        )
    }.orEmpty()
    "isochrone", "polygon", "rectangle" -> {
        val geometry = annotationFeature(annotation)?.get("geometry") as? JsonObject
        val ring = (geometry?.takeIf { it.str("type") == "Polygon" }?.get("coordinates") as? JsonArray)?.firstOrNull()?.let(::positionsOf)
        if (ring == null) emptyList() else listOf(
            AnnotationMetric(MetricKind.Area, "area", polygonAreaSquareMeters(coords(ring))),
            AnnotationMetric(MetricKind.Length, "perimeter", pathLengthMeters(coords(ring))),
        )
    }
    else -> emptyList()
}

/** The one number a row has room for: the area when there is one. */
fun annotationMeasurement(annotation: CanvasAnnotation): AnnotationMetric? {
    val metrics = annotationMetrics(annotation)
    return metrics.firstOrNull { it.key == "area" } ?: metrics.firstOrNull()
}
