package app.parchment.lib.transit.portolan

// The web's lib/transit/portolan/route-ref.ts.

/** What a tapped line bullet identifies: the feed's own route id, its class, where it was, and its cache key. */
data class PortolanRouteRef(val routeId: String, val mode: String?, val lat: Double, val lng: Double, val key: String)

private val GROUP_PREFIX = Regex("^f\\d+:(.+)$")

/** A merged pyramid prefixes every feed after the first (`f3:2`); only that exact shape is a prefix. */
fun bareRouteId(token: String): String = GROUP_PREFIX.matchEntire(token)?.groupValues?.get(1) ?: token

/** `routeRefFor`: the route a bullet at [lng], [lat] names, or null when it names none. */
fun routeRefFor(p: SymbolProps, lng: Double, lat: Double): PortolanRouteRef? {
    val token = p["route"]?.toString().orEmpty()
    if (token.isEmpty() || !lat.isFinite() || !lng.isFinite()) return null
    return PortolanRouteRef(bareRouteId(token), p["mode"]?.toString()?.ifEmpty { null }, lat, lng, "${p["_feed"] ?: ""}|$token")
}
