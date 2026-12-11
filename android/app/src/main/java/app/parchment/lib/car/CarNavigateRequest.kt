package app.parchment.lib.car

import app.parchment.lib.links.LinkTarget
import app.parchment.lib.links.geoTarget
import app.parchment.router.Route
import app.parchment.types.Coordinates

/** A "navigate to" from the Assistant or another app (14h-b `NF-6`): a point goes to the preview, text to Search. */
sealed interface CarNavigateRequest {
    data class To(val place: CarPlace) : CarNavigateRequest
    data class Search(val query: String) : CarNavigateRequest
}

fun carNavigateRequest(uri: String, untitled: String): CarNavigateRequest? {
    val route = (geoTarget(uri) as? LinkTarget.Open)?.route ?: return null
    return when (route) {
        is Route.PlaceLocation -> CarNavigateRequest.To(CarPlace("geo:${route.lat},${route.lng}", route.placeName, null, Coordinates(route.lat, route.lng)))
        is Route.PlaceCoords -> CarNavigateRequest.To(CarPlace("geo:${route.lat},${route.lng}", untitled, null, Coordinates(route.lat, route.lng)))
        is Route.SearchResults -> route.query?.takeIf { it.isNotBlank() }?.let(CarNavigateRequest::Search)
        else -> null
    }
}
