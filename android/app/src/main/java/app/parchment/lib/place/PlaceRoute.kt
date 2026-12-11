package app.parchment.lib.place

import app.parchment.router.PlaceQuery
import app.parchment.router.Route
import app.parchment.types.Place

// The web's lib/place/place-route.ts, and the request each place route makes (views/place/Place.vue).

/** The route that opens [placeId]: `osm/node/1`, `coords/<lat>/<lng>`, `location/<name>/<lat>/<lng>`, `<provider>/<id>`. */
fun getPlaceRoute(placeId: String): Route {
    if (placeId.startsWith("pelias/")) return Route.PlaceProvider("pelias", placeId.removePrefix("pelias/"))
    if (placeId.startsWith("transit-route/")) {
        val rest = placeId.removePrefix("transit-route/")
        val sep = rest.indexOf(':')
        if (sep > 0) return Route.TransitRoute(rest.substring(0, sep), rest.substring(sep + 1))
    }
    // Overpass's related parents carry bare OSM ids such as `relation/123`.
    BARE_OSM_ID.matchEntire(placeId)?.let { return Route.Place(it.groupValues[1], it.groupValues[2]) }
    when {
        placeId.startsWith("osm/") -> {
            val parts = placeId.removePrefix("osm/").split('/')
            if (parts.size >= 2) return Route.Place(parts[0], parts[1])
        }
        placeId.startsWith("coords/") -> {
            val parts = placeId.removePrefix("coords/").split('/')
            val lat = parts.getOrNull(0)?.toDoubleOrNull()
            val lng = parts.getOrNull(1)?.toDoubleOrNull()
            if (lat != null && lng != null) return Route.PlaceCoords(lat, lng)
        }
        placeId.startsWith("location/") -> {
            val parts = placeId.removePrefix("location/").split('/')
            val lat = parts.getOrNull(1)?.toDoubleOrNull()
            val lng = parts.getOrNull(2)?.toDoubleOrNull()
            if (lat != null && lng != null) return Route.PlaceLocation(parts[0], lat, lng)
        }
        '/' in placeId -> {
            val slash = placeId.indexOf('/')
            return Route.PlaceProvider(placeId.substring(0, slash), placeId.substring(slash + 1))
        }
    }
    return Route.PlaceProvider("google", placeId)
}

/** A GTFS stop opens by its name and point as a station complex. */
fun getTransitStopRoute(name: String, lat: Double, lng: Double): Route =
    Route.PlaceLocation(name.ifEmpty { "Station" }, lat, lng, PlaceQuery(complex = true))

/** A station: its OSM object (`node/123`) when Portolan matched one, else its name and point; null with neither. */
fun getStationRoute(name: String, lat: Double?, lng: Double?, osm: String?): Route? {
    val parts = osm.orEmpty().split('/')
    if (parts.size == 2 && parts.all { it.isNotEmpty() }) return Route.Place(parts[0], parts[1], PlaceQuery(complex = true))
    if (lat == null || lng == null) return null
    return getTransitStopRoute(name, lat, lng)
}

/** A result's place view: a GTFS stop by name and point, anything else by its id. */
fun getResultPlaceRoute(place: Place, name: String): Route {
    val center = place.geometry?.value?.center
    return if (place.transitStop != null) getTransitStopRoute(name, center?.lat ?: 0.0, center?.lng ?: 0.0) else getPlaceRoute(place.id)
}

private val BARE_OSM_ID = Regex("^(node|way|relation)/(\\d+)$")

/** The place id a saved place opens as (`getBookmarkPlaceId`): OSM first, then coordinates, then any provider. */
fun savedPlaceId(externalIds: Map<String, String>?): String? {
    val ids = externalIds.orEmpty()
    val (key, value) = when {
        ids["osm"] != null -> "osm" to ids.getValue("osm")
        ids["coords"] != null -> "coords" to ids.getValue("coords")
        else -> ids.entries.firstOrNull()?.toPair() ?: return null
    }
    return if (key.isEmpty() || value.isEmpty()) null else "$key/$value"
}

/** A saved place's route from its external ids. */
fun getPlaceRouteFromExternalIds(externalIds: Map<String, String>?): Route? = savedPlaceId(externalIds)?.let(::getPlaceRoute)

/** What a place route asks `GET /places/details` for, and the id a seed for it would carry. */
data class PlaceLookup(val params: Map<String, String>, val seedId: String?)

fun placeLookup(route: Route): PlaceLookup? = when (route) {
    is Route.Place -> PlaceLookup(mapOf("source" to "osm", "id" to "${route.type}/${route.id}"), "osm/${route.type}/${route.id}")
    is Route.PlaceProvider -> PlaceLookup(mapOf("source" to route.provider, "id" to route.placeId), "${route.provider}/${route.placeId}")
    is Route.PlaceLocation -> PlaceLookup(
        mapOf("name" to route.placeName, "lat" to route.lat.plain(), "lng" to route.lng.plain()),
        null,
    )
    is Route.PlaceCoords -> PlaceLookup(
        mapOf("lat" to route.lat.plain(), "lng" to route.lng.plain()),
        "coords/${route.lat.plain()}/${route.lng.plain()}",
    )
    else -> null
}

private fun Double.plain() = if (this % 1.0 == 0.0) toLong().toString() else toString()
