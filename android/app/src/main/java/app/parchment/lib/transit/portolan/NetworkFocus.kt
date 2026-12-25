package app.parchment.lib.transit.portolan

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

// The web's lib/transit/portolan/isolation.ts, isolation-tuning.ts and route-token.ts, and the network modes of
// trip-isolation.service.ts.

const val ISOLATION_WIDTH = 2.0
const val ISOLATION_THIN = 0.65
private const val NETWORK_DIM_LIGHT = 0.25
private const val NETWORK_DIM_DARK = 0.42

/** The same alpha reads as gone against a near-black basemap, so the dark dim is lighter. */
fun networkDim(dark: Boolean) = if (dark) NETWORK_DIM_DARK else NETWORK_DIM_LIGHT

/**
 * What the ribbons step back for: an isolated route's token, or the whole network dimmed, at [dim] and the hour [at].
 * [overridden] means a separate line draws the route's real geometry, so its tile ribbon dims with the rest.
 */
data class IsolationView(val route: String?, val networkDimmed: Boolean, val dim: Double, val at: ServiceHour?, val overridden: Boolean = false)

/** How the network sits under a trip (`transitFocus.networkMode`). */
enum class NetworkMode { Normal, Dimmed, Hidden }

/** A line page leaves the network to its isolation; a transit trip dims it, any other trip hides it. */
fun networkMode(linePageOpen: Boolean, trip: List<String>?): NetworkMode = when {
    linePageOpen || trip == null -> NetworkMode.Normal
    "transit" in trip -> NetworkMode.Dimmed
    else -> NetworkMode.Hidden
}

/** What a view brings forward: a line's or a leg's route ids, and how to draw it when no pyramid has it. */
data class FocusRoute(val routeIds: List<String>, val drawn: DrawnRoute)

/** What the network does for a focus: a route [isolated] with its [stops], the trip's [legs], and the routes [drawn] because no pyramid has them. */
data class NetworkPlan(
    val isolated: String? = null,
    val stops: List<LngLat>? = null,
    val legs: List<TripLeg>? = null,
    val drawn: List<DrawnRoute>? = null,
) {
    val narrowed get() = isolated != null || legs != null || drawn != null
}

/** An open [line]: its token once [token] finds one, or drawn as a route of its own when the search has [settled]. */
fun planLine(line: FocusRoute, settled: Boolean, token: (String, List<LngLat>) -> String?): NetworkPlan {
    val stops = line.drawn.stops.map { it.lng to it.lat }
    val found = line.routeIds.firstNotNullOfOrNull { token(it, probesAlong(stops)) }
    return when {
        found != null -> NetworkPlan(isolated = found, stops = stops)
        settled -> NetworkPlan(drawn = listOf(line.drawn))
        else -> NetworkPlan()
    }
}

/** A trip's transit [legs]: those the network has, and once [settled] the others drawn. */
fun planTrip(legs: List<FocusRoute>, settled: Boolean, token: (String, List<LngLat>) -> String?): NetworkPlan {
    val found = mutableListOf<TripLeg>()
    val rest = mutableListOf<DrawnRoute>()
    for (leg in legs) {
        val stops = leg.drawn.stops.map { it.lng to it.lat }
        val probes = probesAlong(stops)
        val routes = leg.routeIds.mapNotNull { token(it, probes) }
        if (routes.isNotEmpty()) found += TripLeg(routes, stops) else rest += leg.drawn
    }
    return NetworkPlan(legs = found.ifEmpty { null }, drawn = rest.filter { it.stops.size >= 2 }.takeIf { settled && it.isNotEmpty() })
}

/** A ribbon's opacity with the dim folded in per feature; [ghost] copies already carry the occlusion. */
fun isolationOpacity(base: JsonElement, view: IsolationView): JsonElement {
    val route = view.route ?: return if (view.networkDimmed) arr("*", base, view.dim) else base
    if (view.overridden) return arr("*", base, view.dim)
    return arr("*", base, arr("case", routeFilter(route, view.at), 1, view.dim))
}

/** A ribbon's width, doubled for the isolated route and thinned for the rest. */
fun isolationWidth(base: JsonElement, view: IsolationView): JsonElement {
    val route = view.route ?: return base
    val boost = if (view.overridden) JsonPrimitive(ISOLATION_THIN) else arr("case", routeFilter(route, view.at), ISOLATION_WIDTH, ISOLATION_THIN)
    return mapZoomOutputs(base) { arr("*", it, boost) }
}

/** A ribbon's offset, zeroed for the isolated route so it runs on its own centreline. */
fun isolationOffset(base: JsonElement?, view: IsolationView): JsonElement? {
    val route = view.route ?: return base
    if (base == null || view.overridden) return base
    return mapZoomOutputs(base) { arr("case", routeFilter(route, view.at), 0, it) }
}

/** Applies [each] to every output of a top-level zoom interpolate; any other expression is left as it is. */
private fun mapZoomOutputs(base: JsonElement, each: (JsonElement) -> JsonElement): JsonElement {
    if (base !is JsonArray) return each(base)
    if ((base.firstOrNull() as? JsonPrimitive)?.content != "interpolate") return base
    return JsonArray(base.take(3) + base.drop(3).chunked(2).flatMap { (stop, out) -> listOf(stop, each(out)) })
}

/** A ribbon vertex this close to a point, in degrees, is the same station: about 1.5 km at mid latitudes. */
private const val NEAR_LNG = 0.02
private const val NEAR_LAT = 0.015

/** A ribbon feature as the token search sees it: its `routes` and its lines' vertices as `[lng, lat]`. */
data class RibbonFeature(val routes: String, val lines: List<List<Pair<Double, Double>>>)

data class RouteTokenCandidate(val token: String, val exact: Boolean, val covered: Int)

/** Every token on [ribbons] that could be [routeId] (itself, or feed-prefixed `fN:id`), scored by the points [along] it covers. */
fun routeTokenCandidates(ribbons: List<RibbonFeature>, routeId: String, along: List<Pair<Double, Double>>): List<RouteTokenCandidate> {
    val suffix = ":$routeId"
    val hits = linkedMapOf<String, Int>()
    val exact = mutableMapOf<String, Boolean>()
    for (feature in ribbons) {
        val covered = along.count { (lng, lat) -> feature.lines.any { line -> line.any { (x, y) -> abs(x - lng) < NEAR_LNG && abs(y - lat) < NEAR_LAT } } }
        for (token in feature.routes.split(',')) {
            if (token != routeId && !token.endsWith(suffix)) continue
            exact.getOrPut(token) { token == routeId }
            hits[token] = (hits[token] ?: 0) + covered
        }
    }
    return hits.map { (token, covered) -> RouteTokenCandidate(token, exact.getValue(token), covered) }
}

/** `pickRouteToken`: the one candidate, else the one covering most of the path (exact, then lowest, on ties); null when none covers it. */
fun pickRouteToken(candidates: List<RouteTokenCandidate>): String? {
    if (candidates.size <= 1) return candidates.firstOrNull()?.token
    if (candidates.none { it.covered > 0 }) return null
    return candidates.sortedWith(compareByDescending<RouteTokenCandidate> { it.covered }.thenByDescending { it.exact }.thenBy { it.token }).first().token
}

private const val TOKEN_PROBES = 8

/** `probesAlong`: up to [max] stops spread evenly along a line, ends included, to find its token by. */
fun probesAlong(stops: List<LngLat>, max: Int = TOKEN_PROBES): List<LngLat> {
    if (stops.isEmpty()) return emptyList()
    val want = minOf(max, stops.size)
    val step = (stops.size - 1).toDouble() / maxOf(1, want - 1)
    return (0 until want).map { stops[Math.round(it * step).toInt()] }
}

/** `markerSize(true)`: station dots follow the isolated line, which draws [ISOLATION_WIDTH] wider. */
fun narrowedMarkerSize(base: JsonElement): JsonElement = mapZoomOutputs(base) { arr("*", it, ISOLATION_WIDTH) }

/** `bulletRowImage(true)`: once the stops are the subject, the strip under a name shows from z0. */
val NARROWED_BULLET_ROW: JsonElement = arr("step", arr("zoom"), "", 0, arr("coalesce", arr("get", "brow"), ""))
