package app.parchment.components.map

import app.parchment.lib.location.Road
import app.parchment.lib.location.isDrivableRoad
import app.parchment.types.Coordinates
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

private const val BASEMAP_SOURCE = "openmaptiles"
private const val ROAD_TILES = "transportation"
private const val SEARCH_LAT = 0.0025
private const val SEARCH_LNG = 0.0035

/** The drivable streets near [at] from the basemap tiles already loaded, read off the render thread; none before they're in. */
fun Style?.readRoads(at: Coordinates, onRead: (List<Road>) -> Unit) {
    val source = this?.getSourceAs<VectorSource>(BASEMAP_SOURCE) ?: return onRead(emptyList())
    val bounds = LatLngBounds.from(at.lat + SEARCH_LAT, at.lng + SEARCH_LNG, at.lat - SEARCH_LAT, at.lng - SEARCH_LNG)
    source.querySourceFeaturesAsync(arrayOf(ROAD_TILES), bounds, null) { features -> onRead(features.flatMap(::roads)) }
}

private fun roads(feature: Feature): List<Road> {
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
