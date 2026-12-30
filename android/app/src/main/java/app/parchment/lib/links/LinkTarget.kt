package app.parchment.lib.links

import app.parchment.lib.library.publicLinkServer
import app.parchment.lib.router.RoutePath
import app.parchment.router.Route
import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.Serializable

/** Where a link from another app leads (23f): a route to open, or directions to a point. */
sealed interface LinkTarget {
    data class Open(val route: Route) : LinkTarget

    data class DirectionsTo(val lat: Double, val lng: Double, val name: String?) : LinkTarget
}

/** `GET /places/resolve-link`'s answer. */
@Serializable
data class MapLink(
    val intent: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val name: String? = null,
    val query: String? = null,
)

private val GEO_POINT = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*(?:\((.*)\))?\s*$""")

private fun point(lat: Double, lng: Double): Pair<Double, Double>? =
    (lat to lng).takeIf { kotlin.math.abs(lat) <= 90 && kotlin.math.abs(lng) <= 180 && !(lat == 0.0 && lng == 0.0) }

/** A point's place page: by its label when it has one, else bare coordinates. */
fun placeAt(lat: Double, lng: Double, label: String?): Route =
    label?.trim()?.takeIf { it.isNotEmpty() }?.let { Route.PlaceLocation(it, lat, lng) } ?: Route.PlaceCoords(lat, lng)

/**
 * A `geo:` URI: `geo:lat,lng`, `geo:lat,lng?z=`, `geo:0,0?q=lat,lng(label)` and `geo:0,0?q=address`. A point opens its
 * place page; text opens search. Null when it names neither.
 */
fun geoTarget(uri: String): LinkTarget? {
    if (!uri.startsWith("geo:", ignoreCase = true)) return null
    val body = uri.substring(4)
    val path = body.substringBefore('?').substringBefore(';')
    val query = body.substringAfter('?', "").split('&').firstNotNullOfOrNull { param ->
        param.takeIf { it.startsWith("q=") }?.let { URLDecoder.decode(it.substring(2), Charsets.UTF_8.name()) }
    }
    if (query != null) {
        GEO_POINT.matchEntire(query)?.let { m ->
            point(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())?.let { (lat, lng) ->
                return LinkTarget.Open(placeAt(lat, lng, m.groupValues[3]))
            }
        }
        if (query.isNotBlank() && GEO_POINT.matchEntire(query) == null) return LinkTarget.Open(Route.SearchResults(query = query.trim()))
    }
    val m = GEO_POINT.matchEntire(path) ?: return null
    val (lat, lng) = point(m.groupValues[1].toDouble(), m.groupValues[2].toDouble()) ?: return null
    return LinkTarget.Open(Route.PlaceCoords(lat, lng))
}

/** A resolved Google or Apple Maps link: its place, a search for its text, or directions to it. */
fun mapLinkTarget(link: MapLink): LinkTarget? {
    val lat = link.lat
    val lng = link.lng
    if (lat != null && lng != null) {
        return if (link.intent == "directions") LinkTarget.DirectionsTo(lat, lng, link.name) else LinkTarget.Open(placeAt(lat, lng, link.name))
    }
    return link.query?.takeIf { it.isNotBlank() }?.let { LinkTarget.Open(Route.SearchResults(query = it)) }
}

/** The hosts whose map links Parchment offers to open, through `resolve-link`. */
val MAP_LINK_HOSTS = setOf("maps.google.com", "www.google.com", "google.com", "maps.app.goo.gl", "goo.gl", "maps.apple.com")

fun isMapLink(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (uri.scheme != "https" && uri.scheme != "http") return false
    if (host == "www.google.com" || host == "google.com") return uri.rawPath.orEmpty().startsWith("/maps")
    if (host == "goo.gl") return uri.rawPath.orEmpty().startsWith("/maps")
    return host in MAP_LINK_HOSTS
}

/**
 * A `parchment://` link, or a link to one of Parchment's own web pages on Production's origin or [selected] server's:
 * the route it names, with its query and section, in the documented link format too. A path the app doesn't route is
 * [Route.NotFound]; null for another site.
 */
fun parchmentLinkRoute(url: String, selected: String): Route? {
    if (!url.startsWith("${LinkFormat.SCHEME}:", ignoreCase = true)) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "https" && uri.scheme != "http") return null
        publicLinkServer("${uri.scheme}://${uri.authority}", selected) ?: return null
    }
    return RoutePath.parse(LinkFormat.path(url), includeDeveloper = false)
}

/** As [parchmentLinkRoute], but null for a path the app doesn't route, so the link stays in the browser. */
fun appLinkRoute(url: String, selected: String): Route? = parchmentLinkRoute(url, selected)?.takeIf { it !is Route.NotFound }

/** The first link in shared text, as apps share a place: its name, then the link. */
fun firstLink(text: String): String? = Regex("""(https?://|geo:)[^\s<>"]+""").find(text)?.value?.trimEnd('.', ',', ')')
