package app.parchment.lib.place

import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

// The web's lib/place/place-geometry-geojson.ts.

val EMPTY_FEATURE_COLLECTION = buildJsonObject {
    put("type", "FeatureCollection")
    put("features", JsonArray(emptyList()))
}

/** [ring] with its first point repeated at the end, when it isn't already. */
fun closeRing(ring: List<List<Double>>): List<List<Double>> =
    if (ring.size < 2 || ring.first() == ring.last()) ring else ring + listOf(ring.first())

/** The outline of an area or a line as a GeoJSON feature collection; empty for points and missing geometry. */
fun createGeometryGeoJSON(place: Place): JsonObject {
    val geometry = place.geometry?.value ?: return EMPTY_FEATURE_COLLECTION
    fun List<Coordinates>.positions() = map { listOf(it.lng, it.lat) }
    val rings = geometry.rings
    val nodes = geometry.nodes
    val shape: Pair<String, JsonElement>? = when (geometry.type) {
        "linestring" -> geometry.nodes?.takeIf { it.isNotEmpty() }?.let { "LineString" to it.positions().json() }
        "polygon" -> when {
            !rings.isNullOrEmpty() -> "Polygon" to rings.map { closeRing(it.positions()) }.json()
            !nodes.isNullOrEmpty() -> "Polygon" to listOf(closeRing(nodes.positions())).json()
            else -> null
        }
        "multipolygon" -> multipolygon(geometry.polygons)?.let { "MultiPolygon" to it.json() }
        else -> return EMPTY_FEATURE_COLLECTION
    }
    val (type, coordinates) = shape ?: return EMPTY_FEATURE_COLLECTION
    return buildJsonObject {
        put("type", "FeatureCollection")
        put("features", buildJsonArray {
            add(buildJsonObject {
                put("type", "Feature")
                put("properties", buildJsonObject {
                    put("id", place.id)
                    put("name", place.name?.value.orEmpty())
                    put("placeType", place.placeType?.value.orEmpty())
                    put("geometryType", geometry.type)
                })
                put("geometry", buildJsonObject {
                    put("type", type)
                    put("coordinates", coordinates)
                })
            })
        })
    }
}

/** Each polygon as rings, reading both the ringed form and the older flat one. */
private fun multipolygon(polygons: JsonElement?): List<List<List<List<Double>>>>? {
    val list = (polygons as? JsonArray)?.takeIf { it.isNotEmpty() } ?: return null
    return list.map { polygon ->
        val items = polygon as? JsonArray ?: JsonArray(emptyList())
        val ringed = items.firstOrNull() is JsonArray
        val rings = if (ringed) items.map { it as JsonArray } else listOf(items)
        rings.map { ring -> closeRing(ring.mapNotNull(::position)) }
    }
}

private fun position(node: JsonElement): List<Double>? {
    val obj = node as? JsonObject ?: return null
    val lat = (obj["lat"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val lng = (obj["lng"] as? JsonPrimitive)?.doubleOrNull ?: return null
    return listOf(lng, lat)
}

private fun List<*>.json(): JsonElement = JsonArray(map { item ->
    when (item) {
        is List<*> -> item.json()
        is Double -> JsonPrimitive(item)
        else -> error("unexpected $item")
    }
})

/** Whether a place has an outline to draw. */
fun hasOutline(place: Place) = createGeometryGeoJSON(place)["features"].let { it is JsonArray && it.isNotEmpty() }
