package app.parchment.services.platform

import app.parchment.lib.links.LinkTarget
import app.parchment.lib.links.appLinkRoute
import app.parchment.lib.links.firstLink
import app.parchment.lib.links.geoTarget
import app.parchment.lib.links.isMapLink
import app.parchment.lib.links.mapLinkTarget
import app.parchment.lib.links.placeAt
import app.parchment.lib.place.placeLookup
import app.parchment.router.Route
import app.parchment.services.place.PlaceService
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException

/** What another app shared (23f): the place it names, or the text to search for when it names none. */
sealed interface SharedItem {
    data class Found(val place: Place, val route: Route) : SharedItem

    /** Nothing to save; [route] opens it in the app anyway, as a search, when there's text to look for. */
    data class NotAPlace(val route: Route?) : SharedItem
}

/** Reads shared text or a vCard into a place: through `resolve-link` for maps links, then the place lookup. */
class SharedPlaceService(
    private val mapLinks: MapLinkService,
    private val places: PlaceService,
    private val selectedServer: () -> String,
) {
    suspend fun resolve(text: String): SharedItem {
        val link = firstLink(text) ?: return SharedItem.NotAPlace(text.trim().takeIf { it.isNotEmpty() }?.let { Route.SearchResults(query = it) })
        val target = when {
            link.startsWith("geo:", ignoreCase = true) -> geoTarget(link)
            isMapLink(link) -> mapLinks.resolve(link)?.let(::mapLinkTarget)
            else -> appLinkRoute(link, selectedServer())?.let(LinkTarget::Open)
        }
        val route = when (target) {
            is LinkTarget.Open -> target.route
            is LinkTarget.DirectionsTo -> placeAt(target.lat, target.lng, target.name)
            null -> return SharedItem.NotAPlace(null)
        }
        val lookup = placeLookup(route) ?: return SharedItem.NotAPlace(route.takeIf { it is Route.SearchResults })
        return try {
            SharedItem.Found(places.fetch(lookup.params), route)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SharedItem.NotAPlace(route)
        }
    }
}
