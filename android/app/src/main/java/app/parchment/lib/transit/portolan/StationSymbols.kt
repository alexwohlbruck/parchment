package app.parchment.lib.transit.portolan

import app.parchment.lib.geo.METERS_PER_DEGREE
import app.parchment.lib.geo.METERS_PER_DEGREE_LAT
import app.parchment.lib.geo.distanceToLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos

// Station and line bullet symbols of the web's lib/transit/portolan/station-symbols.ts and expressions.ts: the
// tiles' symbols narrowed to an isolated line or a trip's legs, with the bullets of lines not running faded.

/** A tile symbol's properties, as read off the source. */
typealias SymbolProps = Map<String, Any?>

private fun SymbolProps.text(key: String) = get(key)?.toString().orEmpty()

private fun SymbolProps.number(key: String) = (get(key) as? Number)?.toDouble() ?: get(key)?.toString()?.toDoubleOrNull()

fun routesOf(p: SymbolProps): List<String> = p.text("routes").split(',').filter { it.isNotEmpty() }

/** When the network is judged: a Monday-first day and an hour, or null for every service. */
data class ServiceHour(val day: Int, val hour: Int)

/** `stationVisible`: any of its routes in a class that's on and, with a time, awake here then. */
fun stationVisible(p: SymbolProps, at: ServiceHour?, classesOff: Set<String>): Boolean {
    val routes = routesOf(p)
    if (routes.isEmpty()) return true
    val modes = p.text("modes").split(',')
    val acts = p.text("acts").split(';')
    return routes.indices.any { i ->
        if (modes.getOrNull(i) in classesOff) return@any false
        if (at == null) return@any true
        val a = acts.getOrNull(i)
        a == null || a.length != 42 || maskActive(a, at.day, at.hour)
    }
}

/** `activeRouteIdx`: the routes still shown, or null when none is filtered out. */
fun activeRouteIdx(p: SymbolProps, at: ServiceHour?, classesOff: Set<String>): List<Int>? {
    val routes = routesOf(p)
    if (routes.isEmpty() || (at == null && classesOff.isEmpty())) return null
    val modes = p.text("modes").split(',')
    val acts = p.text("acts").split(';')
    val idx = routes.indices.filter { i ->
        if (modes.getOrNull(i) in classesOff) return@filter false
        if (at == null) return@filter true
        val a = acts.getOrNull(i)
        a == null || a.length != 42 || maskActive(a, at.day, at.hour)
    }
    return if (idx.size == routes.size) null else idx
}

/** `stationServesRoute`: the symbol carries [route] and, with an hour, that route's own mask has it awake. */
fun stationServesRoute(p: SymbolProps, route: String, at: ServiceHour?): Boolean {
    val i = routesOf(p).indexOf(route)
    if (i < 0) return false
    if (at == null) return true
    val own = p.text("acts").split(';').getOrNull(i)
    return own == null || own.length != 42 || maskActive(own, at.day, at.hour)
}

const val DIM_SUFFIX = "~"

fun bulletId(label: String, hex: String, shape: String = "") = "blt-${hex.ifEmpty { "888888" }}-$shape-$label"

private fun isVariantLabel(l: String, all: List<String>) = l.length >= 2 && l.endsWith("X") && l.dropLast(1) in all

/** `bulletIdsOf`: one bullet per distinct label and colour, for classes where a bullet means something. */
fun bulletIdsOf(p: SymbolProps, notRunning: ((Int) -> Boolean)? = null): List<String> {
    val labels = p.text("labels").split(',')
    val colors = p.text("route_colors").split(',')
    val modes = p.text("modes").split(',')
    val shapes = p.text("shapes").split(',')
    val out = mutableListOf<String>()
    val dim = mutableMapOf<String, Boolean>()
    labels.forEachIndexed { i, l ->
        if (l.isEmpty() || l.length > 8) return@forEachIndexed
        if (modes.getOrNull(i) == "regional" || modes.getOrNull(i) == "bus") return@forEachIndexed
        if (isVariantLabel(l, labels)) return@forEachIndexed
        val id = bulletId(l, colors.getOrNull(i).orEmpty(), shapes.getOrNull(i).orEmpty())
        val off = notRunning?.invoke(i) ?: false
        if (id in dim) {
            if (!off) dim[id] = false
            return@forEachIndexed
        }
        out += id
        dim[id] = off
    }
    return out.map { if (dim[it] == true) it + DIM_SUFFIX else it }
}

/** A line bullet riding a ribbon (`cat`), rather than a station or marker. */
fun isCat(p: SymbolProps) = p["ftype"] == "cat"

/** `parseCatAnchors`: a bullet's `vec` and `veclo` offsets, which tiles carry as JSON text; null when either is unreadable. */
fun catAnchors(p: SymbolProps): SymbolProps? {
    fun pair(key: String): List<Double>? = when (val v = p[key]) {
        is List<*> -> v.map { (it as? Number)?.toDouble() ?: return null }
        else -> v?.toString()?.trim()?.removeSurrounding("[", "]")?.split(',')?.map { it.trim().toDoubleOrNull() ?: return null }
    }?.takeIf { it.size == 2 }
    return p + mapOf("vec" to (pair("vec") ?: return null), "veclo" to (pair("veclo") ?: return null))
}

/** A bullet's single route as the aligned lists the class and hour filters read. */
private fun withCatRoutes(p: SymbolProps): SymbolProps = if (isCat(p)) p + mapOf("routes" to p["route"], "modes" to p["mode"]) else p

/**
 * `prepareSymbol` with `serviceDimmedBullets`: a marker's icon, and for anything that letters a name its bullet strip
 * and wrap count, with the lines not running faded rather than dropped. A board's [running] routes decide where one
 * was read; elsewhere the timetable masks at [at] do.
 */
fun prepareSymbol(p: SymbolProps, at: ServiceHour?, classesOff: Set<String>, rows: (String) -> Int, running: Set<String>? = null): SymbolProps {
    val out = withCatRoutes(p).toMutableMap()
    if (isCat(p)) return out
    if (p["ftype"] == "marker") {
        out["icon"] = p.text("dots").takeIf { it.isNotEmpty() }?.let { "dots-$it" } ?: "pill-${p.number("span_px")?.let(::compact) ?: "0"}"
        if ((p.number("nmarkers") ?: 0.0) <= 1) return out
    }
    val notRunning: ((Int) -> Boolean)? = if (running != null) {
        val routes = routesOf(p)
        val off = { i: Int -> routes.getOrNull(i)?.let(::bareRouteId)?.let { it !in running } ?: false }
        off
    } else {
        activeRouteIdx(p, at, classesOff)?.toSet()?.let { awake -> { i: Int -> i !in awake } }
    }
    val ids = bulletIdsOf(p, notRunning)
    if (ids.isNotEmpty()) out["brow"] = "row-" + ids.joinToString("|")
    out["nrows"] = rows(p.text("name"))
    return out
}

/** A number as JavaScript prints it into an id: `12` not `12.0`. */
private fun compact(n: Double) = if (n == Math.floor(n) && !n.isInfinite()) n.toLong().toString() else n.toString()

/** Routes running per bare stop id, as departure boards report them. */
typealias StopService = Map<String, Set<String>>

/** `mergeStopService`: a route any publisher's board saw running at a stop is running there; null when none answered. */
fun mergeStopService(bySource: Collection<StopService>): StopService? {
    val merged = mutableMapOf<String, MutableSet<String>>()
    for (entries in bySource) for ((stop, routes) in entries) merged.getOrPut(stop) { mutableSetOf() } += routes
    return merged.takeIf { it.isNotEmpty() }
}

/** `serviceAt`: the routes a station's own ids say are running, or null when no board covering it has answered. */
fun serviceAt(service: StopService?, p: SymbolProps): Set<String>? {
    service ?: return null
    // "f-dr5r-nyctsubway:250N": the feed's own id follows the onestop id.
    return p.text("gtfs_ids").split(';').filter { it.isNotEmpty() }.firstNotNullOfOrNull { service[it.substringAfter(':')] }
}

/** A tile station further than this from every stop on a path is not on it: a platform-to-entrance offset, not the next station. */
const val PATH_MATCH_M = 160.0
/** A bullet rides the line between stops, so it is measured against the chain of them. */
const val LEG_PATH_M = 400.0

fun nearAnyStop(at: LngLat, stops: List<LngLat>): Boolean {
    val kx = METERS_PER_DEGREE * cos(at.second * PI / 180)
    return stops.any { (lng, lat) ->
        val dx = (at.first - lng) * kx
        val dy = (at.second - lat) * METERS_PER_DEGREE_LAT
        dx * dx + dy * dy <= PATH_MATCH_M * PATH_MATCH_M
    }
}

/** One leg of a trip in the tiles' terms: Portolan's tokens for the line it rides, and every stop it calls at. */
data class TripLeg(val routes: List<String>, val stops: List<LngLat>)

/** `tripLegFor`: which of a leg's lines a symbol belongs to, or null. Structure decides the line, the leg's stops the span. */
fun tripLegFor(at: LngLat, p: SymbolProps, legs: List<TripLeg>): String? {
    for (leg in legs) {
        val route = leg.routes.firstOrNull { stationServesRoute(withCatRoutes(p), it, null) } ?: continue
        val onLeg = if (isCat(p)) leg.stops.size > 1 && distanceToLine(leg.stops.map { listOf(it.first, it.second) }, at.second, at.first) <= LEG_PATH_M
        else nearAnyStop(at, leg.stops)
        if (onLeg) return route
    }
    return null
}

/** `isolatedMarkerFeature`: a marker redrawn as one dot in [route]'s colour on the centreline, when its colour is known. */
fun isolatedMarker(p: SymbolProps, route: String): SymbolProps {
    if (p["ftype"] != "marker") return p
    val i = routesOf(p).indexOf(route).takeIf { it >= 0 } ?: return p
    val hex = p.text("route_colors").split(',').getOrNull(i)?.uppercase()?.takeIf { Regex("^[0-9A-F]{6}$").matches(it) } ?: return p
    return p + ("icon" to "dots-$hex@0")
}

/** What the tile symbols are shown for: the network filters, and what narrows them (`SymbolView`). */
data class SymbolView(
    val at: ServiceHour? = null,
    val classesOff: Set<String> = emptySet(),
    /** Bullets fade by this hour even when [at] is null, as the web judges them by now under Full service. */
    val fadeAt: ServiceHour? = at,
    val isolatedRoute: String? = null,
    /** Stops on the isolated route's running path, when the line page knows it. */
    val isolatedStops: List<LngLat>? = null,
    val tripLegs: List<TripLeg>? = null,
    /** A drawn route is on the map, which takes the tiles' own stations off it. */
    val drawn: Boolean = false,
    val stopService: StopService? = null,
) {
    /** Whether the stops are the subject of the view rather than the network's crowd (`stopsNarrowed`). */
    val narrowed get() = isolatedRoute != null || tripLegs != null || drawn
}

/**
 * `shownSymbols`: an isolated line or a trip narrows the tile symbols to its own stops; the network keeps every station
 * still running a shown class. Each is prepared, kept with its [T], whose position [at] reads.
 */
fun <T> shownSymbols(symbols: List<Pair<T, SymbolProps>>, view: SymbolView, rows: (String) -> Int, at: (T) -> LngLat): List<Pair<T, SymbolProps>> {
    fun prepared(p: SymbolProps) = prepareSymbol(p, view.fadeAt, view.classesOff, rows, serviceAt(view.stopService, p))
    view.isolatedRoute?.let { route ->
        val stops = view.isolatedStops
        // A running path answers "does it stop here now"; without one the timetable masks do.
        return symbols.filter { (key, p) ->
            val own = withCatRoutes(p)
            if (stops != null) stationServesRoute(own, route, null) && nearAnyStop(at(key), stops) else stationServesRoute(own, route, view.fadeAt)
        }.map { (key, p) -> key to isolatedMarker(prepared(p), route) }
    }
    view.tripLegs?.let { legs ->
        return symbols.mapNotNull { (key, p) -> tripLegFor(at(key), p, legs)?.let { route -> key to isolatedMarker(prepared(p), route) } }
    }
    if (view.drawn) return emptyList()
    val filtered = view.at != null || view.classesOff.isNotEmpty()
    return symbols.filter { !filtered || stationVisible(withCatRoutes(it.second), view.at, view.classesOff) }
        .map { (key, p) -> key to prepared(p) }
}

/**
 * `symbolKey` dedup across cached zoom levels. Native's `querySourceFeatures` returns the parent zoom's tiles too,
 * and each zoom quantises a symbol's point differently, so copies land up to a metre apart rather than on it.
 */
class SymbolDedup(private val toleranceDeg: Double = 2e-5) {
    private val seen = HashMap<String, MutableList<Pair<DoubleArray, Int>>>()

    /** The [index] an earlier copy of this symbol was kept under, or null after keeping this one as [index]. */
    fun earlier(identity: String, lng: Double, lat: Double, index: Int): Int? {
        val points = seen.getOrPut(identity) { mutableListOf() }
        points.firstOrNull { (p, _) -> abs(p[0] - lng) < toleranceDeg && abs(p[1] - lat) < toleranceDeg }?.let { return it.second }
        points += doubleArrayOf(lng, lat) to index
        return null
    }
}

/** Tiles below z13 carry no heights, so a copy from a closer zoom replaces one without them. */
fun preferRaised(kept: SymbolProps, copy: SymbolProps): SymbolProps =
    if (kept["elevation"] == null && copy["elevation"] != null) copy else kept

/** `stopTargetFor` as a path: the OSM station, else its first Transitland stop, always as the whole complex. */
fun stopTargetPath(p: SymbolProps): String? {
    val osm = p.text("osm")
    val slash = osm.indexOf('/')
    if (slash > 0 && slash < osm.length - 1) return "/place/${osm.substring(0, slash)}/${osm.substring(slash + 1)}?complex=1"
    val pair = p.text("gtfs_ids").split(';').firstOrNull { val c = it.indexOf(':'); c > 0 && c < it.length - 1 } ?: return null
    return "/place/provider/transitland/$pair?complex=1"
}

private val BREAKABLE = setOf(0x0a, 0x20, 0x26, 0x29, 0x2b, 0x2d, 0x2f, 0xad, 0xb7, 0x200b, 0x2010, 0x2013, 0x2027)
private const val MAX_ROWS = 4

private fun breakOpportunities(text: String): Int =
    (0 until text.length - 1).count { text[it].code in BREAKABLE || text[it + 1].code == 0x28 }

/**
 * `estRows`: how many rows the engine shapes a name into at `text-max-width` 10 em, from [advance], the name's
 * width at a 100 px em in the label font. Only a decisive overrun wraps, the web's 12 % slack.
 */
fun estRows(name: String, advance: (String) -> Double): Int {
    val text = name.trim()
    if (text.isEmpty()) return 1
    val rows = ceil(advance(text) / (10 * 100 * 1.12)).toInt()
    return maxOf(1, minOf(MAX_ROWS, rows, breakOpportunities(text) + 1))
}
