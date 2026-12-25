package app.parchment.wear.lib.search

import app.parchment.lib.outdoors.trailText
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.MapBounds
import app.parchment.types.Place
import kotlin.math.cos

/** One search result as the watch lists it (31e): name, what it is, and where. */
data class SearchRow(val id: String, val name: String, val category: String?, val lat: Double, val lng: Double) {
    val place get() = WatchPlace(id, name, lat, lng)
    val recent get() = WatchRecent(kind = "place", title = name, subtitle = category, lat = lat, lng = lng, path = "/place/$id")
}

/** At most this many results, as the spec's results list. */
const val MAX_RESULTS = 8

/** Autocomplete's places, ones without a point left out (lines and categories open on the phone). */
fun autocompleteRows(results: List<AutocompleteResult>): List<SearchRow> = results.mapNotNull { r ->
    val center = r.metadata?.place?.geometry?.value?.center
    val lat = r.lat ?: center?.lat ?: return@mapNotNull null
    val lng = r.lng ?: center?.lng ?: return@mapNotNull null
    SearchRow(r.id, r.title, r.description?.ifEmpty { null }, lat, lng)
}.take(MAX_RESULTS)

/** Category results; a trail's second line is its length and climb (31n). */
fun categoryRows(places: List<Place>, metric: Boolean = true): List<SearchRow> = places.mapNotNull { p ->
    val point = p.geometry?.value?.center ?: return@mapNotNull null
    val name = p.name?.value?.ifEmpty { null } ?: return@mapNotNull null
    val detail = p.trail?.value?.let { trailText(it, metric) } ?: p.address?.value?.street1 ?: p.placeType?.value
    SearchRow(p.id, name, detail, point.lat, point.lng)
}.take(MAX_RESULTS)

/** The second line: *1.2 km · Café*, either part dropped when unknown. */
fun resultDetail(row: SearchRow, here: Coordinates?, distance: (Double) -> String): String? =
    listOfNotNull(here?.let { distance(distanceMeters(it, Coordinates(row.lat, row.lng))) }, row.category).joinToString(" · ").ifEmpty { null }

/** A square of [halfSideM] either side of [at], for `POST /search/category`. */
fun boundsAround(at: Coordinates, halfSideM: Double): MapBounds {
    val dLat = halfSideM / METRES_PER_DEGREE
    val dLng = halfSideM / (METRES_PER_DEGREE * cos(Math.toRadians(at.lat)))
    return MapBounds(north = at.lat + dLat, south = at.lat - dLat, east = at.lng + dLng, west = at.lng - dLng)
}

private const val METRES_PER_DEGREE = 111_320.0

/** A recent from the phone as somewhere to go, or null for a recent search. */
fun recentPlace(recent: WatchRecent): WatchPlace? {
    if (recent.kind != "place") return null
    return WatchPlace(recent.path ?: recent.title, recent.title, recent.lat ?: return null, recent.lng ?: return null)
}
