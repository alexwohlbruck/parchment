package app.parchment.lib.ask

import app.parchment.types.Coordinates
import app.parchment.types.IsochroneGeometry
import app.parchment.types.Place
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Ask frames no closer than this. */
const val ASK_FIT_MAX_ZOOM = 16.0

/** What the map fits to: the places' centres and the reach's outer-ring vertices. */
fun askFramePoints(places: List<Place>, reach: IsochroneGeometry?): List<Coordinates> =
    places.mapNotNull { it.geometry?.value?.center } + reach?.let(::outerRings).orEmpty().flatten()

private fun outerRings(reach: IsochroneGeometry): List<List<Coordinates>> {
    val coordinates = reach.coordinates as? JsonArray ?: return emptyList()
    val polygons = if (reach.type == "MultiPolygon") coordinates.mapNotNull { it as? JsonArray } else listOf(coordinates)
    return polygons.mapNotNull { polygon -> (polygon.firstOrNull() as? JsonArray)?.mapNotNull(::point) }
}

private fun point(json: kotlinx.serialization.json.JsonElement): Coordinates? {
    val pair = json as? JsonArray ?: return null
    val lng = (pair.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return null
    val lat = (pair.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return null
    return Coordinates(lat, lng)
}
