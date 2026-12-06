package app.parchment.lib.place

import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry

// The web's lib/place/poi-place.ts.

data class TappedPoi(val poiType: String, val osmId: Long, val name: String?)

/** What a tap on a basemap POI already tells us about the place, to show while its details load. */
fun poiPartialPlace(poi: TappedPoi, at: Coordinates, timestamp: String): Place {
    fun <T> sourced(value: T) = AttributedValue(value, "osm", timestamp)
    return Place(
        id = "osm/${poi.poiType}/${poi.osmId}",
        externalIds = mapOf("osm" to "${poi.poiType}/${poi.osmId}"),
        name = poi.name?.takeIf { it.isNotEmpty() }?.let { sourced<String?>(it) },
        geometry = sourced(PlaceGeometry(type = "point", center = at)),
        placeType = sourced("poi"),
    )
}
