package app.parchment.lib.directions

import kotlin.math.max
import kotlin.math.min

// The web's lib/directions/route-gradient.ts: a coloured leg as `line-gradient` stops over `line-progress`.

/** One `line-progress` stop: a fraction of the line and its colour. */
data class GradientStop(val fraction: Double, val color: String)

private const val TRANSITION_METERS = 10.0
private const val MAX_HALF_TRANSITION = 0.004

private fun flat(color: String) = listOf(GradientStop(0.0, color), GradientStop(1.0, color))

/**
 * Stops for an `interpolate` over `line-progress`, strictly ascending: a solid run per colour, blended over ~10 m at each
 * change. Gaps between edges, and a line with no length or no edges, take [fallbackColor]; [useCase] colours the casing.
 */
fun routeGradientStops(
    edges: List<RouteEdgeSegment>,
    totalDistance: Double,
    profile: RouteProfileType,
    fallbackColor: String,
    useCase: Boolean,
): List<GradientStop> {
    if (totalDistance == 0.0) return flat(fallbackColor)
    val halfT = min(MAX_HALF_TRANSITION, TRANSITION_METERS / totalDistance / 2)
    fun colorFor(edge: RouteEdgeSegment) =
        if (useCase) getEdgeCaseColor(profile, edge, fallbackColor) else getEdgeColor(profile, edge, fallbackColor)

    data class Span(val start: Double, val end: Double, val color: String)
    val spans = mutableListOf<Span>()
    for (edge in edges) {
        val s = (edge.startDistance / totalDistance).coerceIn(0.0, 1.0)
        val e = (edge.endDistance / totalDistance).coerceIn(0.0, 1.0)
        if (s >= e) continue
        val previousEnd = spans.lastOrNull()?.end ?: 0.0
        if (s > previousEnd + 1e-9) spans += Span(previousEnd, s, fallbackColor)
        spans += Span(s, e, colorFor(edge))
    }
    if (spans.isEmpty()) return flat(fallbackColor)
    if (spans.last().end < 1 - 1e-9) spans += Span(spans.last().end, 1.0, fallbackColor)

    val raw = mutableListOf<GradientStop>()
    spans.forEachIndexed { i, span ->
        val previous = spans.getOrNull(i - 1)
        if (previous == null) {
            raw += GradientStop(0.0, span.color)
        } else if (previous.color != span.color) {
            raw += GradientStop(max(raw.lastOrNull()?.fraction ?: 0.0, span.start - halfT), previous.color)
            raw += GradientStop(min(1.0, span.start + halfT), span.color)
        }
    }
    if (raw.last().fraction < 1) raw += GradientStop(1.0, spans.last().color)

    val stops = mutableListOf<GradientStop>()
    var last = -1.0
    for (stop in raw) {
        var fraction = stop.fraction
        if (fraction <= last) fraction = last + 1e-6
        fraction = min(1.0, fraction)
        if (fraction <= last) continue
        stops += GradientStop(fraction, stop.color)
        last = fraction
    }
    return if (stops.size < 2) flat(fallbackColor) else stops
}
