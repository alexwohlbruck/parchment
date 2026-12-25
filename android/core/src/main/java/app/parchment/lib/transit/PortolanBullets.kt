package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TransitRoute
import app.parchment.types.TripOption
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The lookups in the web's portolan-bullets.service.ts and portolan-stops.service.ts, over indexes the store holds.

/** One row of `index.json`: a feed with a cut pyramid, and the box it covers (`[w, s, e, n]`). */
@Serializable
data class PortolanIndexEntry(val feed: String, val name: String? = null, val bounds: List<Double>? = null, val maxzoom: Int = 0)

/** A route's curated bullet from `<feed>/routes.json`. */
@Serializable
data class PortolanBullet(val label: String, val color: String? = null, val shape: String? = null, val mode: String? = null)

typealias RouteIndex = Map<String, PortolanBullet>

/** `<feed-onestop>:<stop_id>` → `node/123`. */
typealias StopIndex = Map<String, String>

private fun area(b: List<Double>?): Double =
    if (b == null || b.size != 4) Double.POSITIVE_INFINITY else abs(b[2] - b[0]) * abs(b[3] - b[1])

private fun covers(b: List<Double>?, lat: Double, lng: Double) =
    b != null && b.size == 4 && lng >= b[0] && lng <= b[2] && lat >= b[1] && lat <= b[3]

/** Feeds whose pyramid covers a point, tightest first: a city feed beats a continental one. */
fun feedsAt(regions: List<PortolanIndexEntry>, lat: Double, lng: Double): List<String> =
    regions.filter { covers(it.bounds, lat, lng) }.sortedBy { area(it.bounds) }.map { it.feed }

/**
 * The curated bullet for a route in [feeds], or null for the feed's own name and colours. The exact id first, then
 * a group pyramid's `:<id>` suffix narrowed to the route's mode class; across agencies the label must agree with one
 * of [names], and several candidates without agreement are no answer.
 */
fun bulletFor(routeId: String, feeds: List<String>, indexes: Map<String, RouteIndex?>, routeType: RouteTypeValue? = null, names: List<String?> = emptyList()): PortolanBullet? {
    if (routeId.isEmpty()) return null
    val wanted = portolanClassOf(routeType)
    fun usable(b: PortolanBullet?) = b != null && (wanted == null || b.mode == null || b.mode == wanted)
    val wantedNames = names.mapNotNull { it?.trim()?.lowercase()?.ifEmpty { null } }.toSet()
    val suffix = ":$routeId"
    for (feed in feeds) {
        val index = indexes[feed] ?: continue
        index[routeId]?.takeIf(::usable)?.let { return it }
        val candidates = index.filterKeys { it.endsWith(suffix) }.values.filter(::usable)
        if (candidates.isEmpty()) continue
        candidates.firstOrNull { it.label.trim().lowercase() in wantedNames }?.let { return it }
        return candidates.singleOrNull()
    }
    return null
}

/** The OSM object a GTFS stop is, as `node/123`, from the first of [feeds] that knows it. */
fun osmForStop(feedOnestopId: String?, stopId: String?, feeds: List<String>, indexes: Map<String, StopIndex?>): String? {
    if (feedOnestopId.isNullOrEmpty() || stopId.isNullOrEmpty()) return null
    val key = "$feedOnestopId:$stopId"
    return feeds.firstNotNullOfOrNull { indexes[it]?.get(key) }
}

/** A route as a stop list knows it. */
data class StopRouteRef(
    val routeId: String,
    val shortName: String?,
    val longName: String?,
    val type: Int?,
    val color: String?,
    val textColor: String? = null,
)

/** A route's bullet at one stop: the curated glyph where the pyramid covering it has one, else the feed's own. */
data class ResolvedBullet(val label: String, val color: String?, val shape: BulletShape, val textColor: String?)

/** Looks up a route's curated bullet at a point; the store's `bullet`. */
typealias BulletLookup = (routeId: String, at: Coordinates?, type: RouteTypeValue?, names: List<String?>) -> PortolanBullet?

/** [route]'s bullet, the curated one taking the label, colour and shape, with the luma rule for its glyphs. */
fun resolveBullet(curated: PortolanBullet?, label: String, color: String?, textColor: String?) = ResolvedBullet(
    label = curated?.label?.ifEmpty { null } ?: label,
    color = curated?.color?.ifEmpty { null } ?: color,
    shape = BulletShape.of(curated?.shape),
    textColor = if (curated?.color.isNullOrEmpty()) textColor else null,
)

/** `StationRouteBullet`'s choice for [route]: the curated bullet, else the feed's own label and colours. */
fun resolveRouteBullet(route: TransitRoute, curated: PortolanBullet?, t: Translate) =
    resolveBullet(curated, getRouteBulletLabel(route.shortName, route.longName, route.type, t), route.color, route.textColor)

/** The pyramids and the route indexes covering some points, for bullets resolved away from the phone's store. */
data class BulletIndex(val regions: List<PortolanIndexEntry> = emptyList(), val routes: Map<String, RouteIndex?> = emptyMap()) {
    /** `StationRouteBullet`: [route]'s curated bullet seen from [at], else its feed's own. */
    fun bullet(route: TransitRoute, at: Coordinates?, t: Translate): ResolvedBullet {
        val feeds = at?.let { feedsAt(regions, it.lat, it.lng) } ?: routes.keys.toList()
        return resolveRouteBullet(route, bulletFor(route.id, feeds, routes, route.type?.let(RouteTypeValue::Gtfs), listOf(route.shortName, route.longName)), t)
    }
}

/** A stop's routes as bullets in the order a station header puts them (`stopBulletsFor`). */
fun stopBullets(routes: List<StopRouteRef>, stop: Coordinates, lookup: BulletLookup): List<Pair<StopRouteRef, ResolvedBullet>> =
    orderBullets(
        routes.map { route ->
            val name = route.shortName?.ifEmpty { null } ?: route.longName
            route to resolveBullet(lookup(route.routeId, stop, route.type?.let(RouteTypeValue::Gtfs), listOf(route.shortName, route.longName)), name.orEmpty(), route.color, route.textColor)
        },
    ) { (route, bullet) -> BulletRoute(bullet.label, bullet.color, id = route.routeId) }

/** Where a transit segment boards, which picks the pyramid its line is curated in. */
fun boardingPoint(segment: TimelineSegment): Coordinates? {
    if (segment.mode != "transit") return null
    val location = (segment.transitDetails?.get("departureStop") as? JsonObject)?.get("location") as? JsonObject ?: return null
    val lat = (location["lat"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val lng = (location["lng"] as? JsonPrimitive)?.doubleOrNull ?: return null
    return Coordinates(lat, lng)
}

/** A MOTIS id (`feed_route`) without its feed; an id with no underscore is already feed-local. */
fun localRouteId(id: String) = id.substringAfter('_', id)

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/**
 * A trip with its lines in the colours the map draws them (`withCuratedLineColors`): each transit segment and its
 * interchangeable routes take the curated colour and shape at the boarding stop. Names stay the feed's own.
 */
fun withCuratedLineColors(trip: TripOption, lookup: BulletLookup): TripOption = trip.copy(
    segments = trip.segments.map { seg ->
        val at = boardingPoint(seg) ?: return@map seg
        val type = seg.routeType?.let(RouteTypeValue::Planner)
        val td = seg.transitDetails ?: return@map seg
        val routeId = (td["route"] as? JsonObject)?.str("id")
        val own = routeId?.let { lookup(localRouteId(it), at, type, listOf(seg.lineName)) }?.takeIf { !it.color.isNullOrEmpty() }
        val options = (td["routeOptions"] as? JsonArray)?.map { option ->
            val o = option as? JsonObject ?: return@map option
            val curated = o.str("id")?.let { lookup(localRouteId(it), at, type, listOf(o.str("shortName"))) }?.takeIf { !it.color.isNullOrEmpty() }
            if (curated == null) o
            else JsonObject(o + mapOf("color" to JsonPrimitive(curated.color), "textColor" to JsonNull) + shapeOf(curated))
        }
        val details = if (options != null) JsonObject(td + ("routeOptions" to JsonArray(options))) else td
        if (own == null) seg.copy(transitDetails = details)
        else seg.copy(lineColor = own.color, lineTextColor = null, lineShape = own.shape, transitDetails = details)
    },
)

private fun shapeOf(b: PortolanBullet) = b.shape?.let { mapOf("shape" to JsonPrimitive(it)) }.orEmpty()
