package app.parchment.lib.layers

import app.parchment.types.GeometryBounds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Bounds spanning most of the planet say nothing and would pull the camera out to the globe. */
const val WORLD_SPAN_DEGREES = 340.0

/** Where a layer's data is, to fly to once (`lib/layers/editor/bounds.ts`). */
fun boundsFromBbox(bbox: List<Double>?): GeometryBounds? {
    if (bbox == null || bbox.size < 4) return null
    val (minLng, minLat, maxLng, maxLat) = bbox
    if (!listOf(minLng, minLat, maxLng, maxLat).all { it.isFinite() } || maxLng - minLng >= WORLD_SPAN_DEGREES) return null
    return GeometryBounds(minLat, minLng, maxLat, maxLng)
}

/** `turf.bbox` over any GeoJSON object: every position in it. */
fun geoJsonBounds(document: JsonElement): GeometryBounds? {
    val box = doubleArrayOf(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
    fun visit(value: JsonElement) {
        val lng = ((value as? JsonArray)?.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
        val lat = ((value as? JsonArray)?.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
        when {
            lng != null && lat != null -> {
                box[0] = minOf(box[0], lng); box[1] = minOf(box[1], lat); box[2] = maxOf(box[2], lng); box[3] = maxOf(box[3], lat)
            }
            value is JsonArray -> value.forEach(::visit)
            value is JsonObject -> listOf("coordinates", "geometry", "geometries", "features").forEach { key -> value[key]?.let(::visit) }
        }
    }
    visit(document)
    return boundsFromBbox(box.toList())
}

/** What the bounds depend on: a new colour doesn't fly again, a new URL does. */
fun sourceDataKey(source: SourceDraft): String = listOf(
    source.kind, source.mode, source.url.trim(), source.tiles.map { it.trim() }.filter { it.isNotEmpty() }.toString(),
    source.data.trim(), source.coordinates.toString(),
).joinToString("\u0000")

/** `resolveSpecBounds` up to its fetch: declared bounds win, then inline GeoJSON or image corners, then a URL. */
sealed interface BoundsResolution {
    data class Known(val bounds: GeometryBounds?) : BoundsResolution
    data class GeoJson(val url: String) : BoundsResolution
    data class TileJson(val url: String) : BoundsResolution
}

fun resolveSpecBounds(spec: JsonObject): BoundsResolution {
    boundsFromBbox((spec["bounds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull })?.let { return BoundsResolution.Known(it) }
    return when (spec["type"]?.jsonPrimitive?.content) {
        "geojson" -> when (val data = spec["data"]) {
            is JsonPrimitive -> data.content.trim().takeIf { it.contains("://") }?.let { BoundsResolution.GeoJson(it) } ?: BoundsResolution.Known(null)
            null -> BoundsResolution.Known(null)
            else -> BoundsResolution.Known(geoJsonBounds(data))
        }
        "image" -> BoundsResolution.Known((spec["coordinates"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let(::geoJsonBounds))
        else -> (spec["url"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }?.let { BoundsResolution.TileJson(it) }
            ?: BoundsResolution.Known(null)
    }
}
