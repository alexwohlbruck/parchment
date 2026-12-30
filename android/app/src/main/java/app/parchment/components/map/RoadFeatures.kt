package app.parchment.components.map

import app.parchment.lib.location.Road
import app.parchment.lib.location.isDrivableRoad
import app.parchment.types.Coordinates
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

internal const val ROAD_SOURCE_LAYER = "transportation"
internal const val ROAD_SEARCH_LAT = 0.0025
internal const val ROAD_SEARCH_LNG = 0.0035

/** The native renderer returns the same OpenMapTiles features as GeoJSON, with bounds in west/south/east/north order. */
internal fun nativeRoads(at: Coordinates, query: (String, DoubleArray) -> String): List<Road> {
    val bounds = doubleArrayOf(at.lng - ROAD_SEARCH_LNG, at.lat - ROAD_SEARCH_LAT, at.lng + ROAD_SEARCH_LNG, at.lat + ROAD_SEARCH_LAT)
    val json = query(ROAD_SOURCE_LAYER, bounds)
    if (json.isBlank()) return emptyList()
    return try {
        FeatureCollection.fromJson(json).features().orEmpty().flatMap(::roads)
    } catch (_: RuntimeException) {
        // An unavailable or malformed tile response leaves the car on the filtered GPS fix.
        emptyList()
    }
}

internal fun roads(feature: Feature): List<Road> {
    if (!isDrivableRoad(feature.string("class"), feature.string("service"))) return emptyList()
    val oneway = feature.string("oneway")?.toDoubleOrNull()?.toInt() ?: 0
    val lines = when (val geometry = feature.geometry()) {
        is LineString -> listOf(geometry.coordinates())
        is MultiLineString -> geometry.coordinates()
        else -> emptyList()
    }
    return lines.filter { it.size >= 2 }.map { line -> Road(line.map(Point::toCoordinates), oneway) }
}

private fun Feature.string(key: String) = getProperty(key)?.takeIf { it.isJsonPrimitive }?.asString

private fun Point.toCoordinates() = Coordinates(latitude(), longitude())
