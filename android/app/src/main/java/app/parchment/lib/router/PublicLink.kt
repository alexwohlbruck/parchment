package app.parchment.lib.router

import app.parchment.lib.library.publicLinkServer
import app.parchment.router.Route
import java.net.URI

// The routes that open without a session (`router/guards.ts`), and the App Links that claim them.

/** A public view and the server whose public endpoint it reads. */
data class PublicLinkTarget(val route: Route, val server: String)

val Route.isPublicLink: Boolean get() = this is Route.CollectionPublic || this is Route.RoutePublic || this is Route.CanvasPublic

/**
 * An `https` link to a collection, route or canvas on a web origin the app knows: Production's, or [selected]'s own.
 * Other origins aren't claimed, so they stay in the browser.
 */
fun publicLinkTarget(url: String, selected: String): PublicLinkTarget? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme != "https" && uri.scheme != "http") return null
    val origin = "${uri.scheme}://${uri.authority}"
    val server = publicLinkServer(origin, selected) ?: return null
    val route = RoutePath.parse(uri.rawPath ?: return null).takeIf { it.isPublicLink } ?: return null
    return PublicLinkTarget(route, server)
}
