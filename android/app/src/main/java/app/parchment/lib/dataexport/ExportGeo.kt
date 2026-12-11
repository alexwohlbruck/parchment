package app.parchment.lib.dataexport

import app.parchment.lib.geofile.GeoFeature
import app.parchment.lib.geofile.GeoGeometry
import app.parchment.types.RouteBody
import app.parchment.types.RouteMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/data-export/export-geo.ts: saved places as features, saved routes as tracks.

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
private fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()

private fun placeFeature(place: JsonObject, collections: List<String>): JsonObject? {
    val lat = place["lat"].number() ?: return null
    val lng = place["lng"].number() ?: return null
    val properties = linkedMapOf<String, JsonElement>("name" to JsonPrimitive(place["name"].text() ?: ""))
    listOf("address" to place["address"].text(), "collections" to collections.joinToString(", "), "frequentType" to place["frequentType"].text())
        .forEach { (key, value) -> if (!value.isNullOrEmpty()) properties[key] = JsonPrimitive(value) }
    (place["externalIds"] as? JsonObject)?.forEach { (provider, id) -> properties[provider] = id }
    return JsonObject(
        linkedMapOf(
            "type" to JsonPrimitive("Feature"),
            "geometry" to JsonObject(linkedMapOf("type" to JsonPrimitive("Point"), "coordinates" to JsonArray(listOf(JsonPrimitive(lng), JsonPrimitive(lat))))),
            "properties" to JsonObject(properties),
        ),
    )
}

/**
 * Every saved place in an exported library as a GeoJSON FeatureCollection, private collections' included, each naming
 * the collections it is in. Properties are flat strings, so every format shows them: KML as data fields, CSV as columns.
 */
fun libraryPlaces(library: JsonObject): JsonObject {
    val collections = library["collections"].list().filterIsInstance<JsonObject>()
    val names = linkedMapOf<String, String>()
    collections.forEach { c -> c["id"].text()?.let { id -> names.putIfAbsent(id, c["name"].text() ?: "") } }
    fun named(ids: List<String>) = ids.mapNotNull { names[it] }.filter { it.isNotEmpty() }
    val bookmarks = library["bookmarks"].list().filterIsInstance<JsonObject>().mapNotNull { b ->
        placeFeature(b, named(b["collectionIds"].list().mapNotNull { it.text() }))
    }
    val points = collections.flatMap { c ->
        c["points"].list().filterIsInstance<JsonObject>().mapNotNull { placeFeature(it, named(listOfNotNull(c["id"].text()))) }
    }
    return JsonObject(linkedMapOf("type" to JsonPrimitive("FeatureCollection"), "features" to JsonArray(bookmarks + points)))
}

private fun routePositions(body: RouteBody): List<List<Double>> {
    val elevation = body.elevation
    val aligned = elevation?.size == body.geometry.size
    return body.geometry.mapIndexed { i, point -> if (aligned) listOf(point[0], point[1], elevation!![i]) else listOf(point[0], point[1]) }
}

/** A saved route as a line, with elevation where the route has it. */
fun routeTrack(name: String?, description: String?, mode: String, body: RouteBody) = GeoFeature(
    GeoGeometry.LineString(routePositions(body)),
    linkedMapOf(
        "name" to (name ?: ""),
        "description" to description,
        "mode" to mode,
        "distance" to body.stats?.distance,
        "duration" to body.stats?.duration,
    ),
)

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

/** The exported routes long enough to draw. */
fun routeTracks(routes: List<JsonElement>): List<GeoFeature> = routes.filterIsInstance<JsonObject>().mapNotNull { route ->
    val body = (route["body"] as? JsonObject)?.let { runCatching { lenient.decodeFromJsonElement(RouteBody.serializer(), it) }.getOrNull() }
    body?.takeIf { it.geometry.size > 1 }?.let { routeTrack(route["name"].text(), route["description"].text(), route["mode"].text() ?: RouteMode.WALKING, it) }
}
