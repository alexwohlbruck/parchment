package app.parchment.components.map

import app.parchment.lib.location.Road
import app.parchment.types.Coordinates
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.VectorSource

private const val BASEMAP_SOURCE = "openmaptiles"

/** The drivable streets near [at] from the basemap tiles already loaded, read off the render thread; none before they're in. */
fun Style?.readRoads(at: Coordinates, onRead: (List<Road>) -> Unit) {
    val source = this?.getSourceAs<VectorSource>(BASEMAP_SOURCE) ?: return onRead(emptyList())
    val bounds = LatLngBounds.from(at.lat + ROAD_SEARCH_LAT, at.lng + ROAD_SEARCH_LNG, at.lat - ROAD_SEARCH_LAT, at.lng - ROAD_SEARCH_LNG)
    source.querySourceFeaturesAsync(arrayOf(ROAD_SOURCE_LAYER), bounds, null) { features -> onRead(features.flatMap(::roads)) }
}
