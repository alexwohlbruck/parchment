package app.parchment.lib.layers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A GeoJSON point feature at [lng], [lat] carrying the [properties] built in. */
fun pointFeature(lng: Double, lat: Double, properties: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
    put("type", "Feature")
    put("geometry", buildJsonObject {
        put("type", "Point")
        put("coordinates", buildJsonArray { add(lng); add(lat) })
    })
    put("properties", buildJsonObject(properties))
}

fun featureCollection(features: List<JsonObject>): JsonObject = buildJsonObject {
    put("type", "FeatureCollection")
    put("features", JsonArray(features))
}
