package app.parchment.lib.canvas

import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/attribute-table.ts.

data class AttributeColumn(val key: String, val label: String)

/** [index] points into the layer's features, which have no ids of their own. */
data class AttributeRow(val index: Int, val cells: List<InspectedValue?>)

/** Columns in the order they first appear, bookkeeping left out. */
fun attributeColumns(features: List<JsonObject>): List<AttributeColumn> =
    features.flatMap { (it["properties"] as? JsonObject)?.keys.orEmpty() }.distinct().filterNot(::isHiddenProperty).map { AttributeColumn(it, propertyLabel(it)) }

/** The rows with a value containing [query], case-insensitively. */
fun attributeRows(features: List<JsonObject>, columns: List<AttributeColumn>, query: String = "", locale: Locale = Locale.getDefault()): List<AttributeRow> {
    val needle = query.trim().lowercase()
    return features.mapIndexedNotNull { index, feature ->
        val properties = feature["properties"] as? JsonObject
        val cells = columns.map { formatPropertyValue(it.key, properties?.get(it.key), locale) }
        if (needle.isNotEmpty() && cells.none { it?.text?.lowercase()?.contains(needle) == true }) null else AttributeRow(index, cells)
    }
}

/** Where a feature sits: a point on it for its callout, and its bounds for framing. */
data class FeatureAnchor(val center: Position, val bounds: CanvasBounds)

fun featureAnchor(feature: JsonObject): FeatureAnchor? {
    val geometry = feature["geometry"] as? JsonObject ?: return null
    val bounds = boundsOf(geometryPositions(geometry)) ?: return null
    val center = if ((geometry["type"] as? JsonPrimitive)?.content == "Point") geometryPositions(geometry).first()
    else pointOnFeature(geometry) ?: listOf((bounds.minLng + bounds.maxLng) / 2, (bounds.minLat + bounds.maxLat) / 2)
    return FeatureAnchor(center, bounds)
}

/** A vertex of the geometry nearest its bounds' centre, so a callout hangs on the feature even when it's concave. */
private fun pointOnFeature(geometry: JsonObject): Position? {
    val points = geometryPositions(geometry)
    val bounds = boundsOf(points) ?: return null
    val cx = (bounds.minLng + bounds.maxLng) / 2
    val cy = (bounds.minLat + bounds.maxLat) / 2
    if ((geometry["type"] as? JsonPrimitive)?.content in setOf("Polygon", "MultiPolygon")) {
        val ring = when ((geometry["type"] as JsonPrimitive).content) {
            "Polygon" -> positionsOf((geometry["coordinates"] as? JsonArray)?.firstOrNull())
            else -> positionsOf(((geometry["coordinates"] as? JsonArray)?.firstOrNull() as? JsonArray)?.firstOrNull())
        }
        if (inside(listOf(cx, cy), ring)) return listOf(cx, cy)
    }
    return points.minByOrNull { (it[0] - cx) * (it[0] - cx) + (it[1] - cy) * (it[1] - cy) }
}

private fun inside(p: Position, ring: List<Position>): Boolean {
    var hit = false
    var j = ring.lastIndex
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[j]
        if ((a[1] > p[1]) != (b[1] > p[1]) && p[0] < (b[0] - a[0]) * (p[1] - a[1]) / (b[1] - a[1]) + a[0]) hit = !hit
        j = i
    }
    return hit
}
