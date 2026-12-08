package app.parchment.lib.transit.portolan

import kotlin.math.abs
import kotlin.math.ceil

// Station and line bullet symbols of the web's lib/transit/portolan/station-symbols.ts and expressions.ts, network
// view only: isolation, trip legs and departure-board service are 15g.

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
 * `prepareSymbol`: a marker's icon, and for anything that letters a name its bullet strip and wrap count; with
 * the routes not running at [at] faded rather than dropped (`serviceDimmedBullets`, timetable masks only).
 */
fun prepareSymbol(p: SymbolProps, at: ServiceHour?, classesOff: Set<String>, rows: (String) -> Int): SymbolProps {
    val out = withCatRoutes(p).toMutableMap()
    if (isCat(p)) return out
    if (p["ftype"] == "marker") {
        out["icon"] = p.text("dots").takeIf { it.isNotEmpty() }?.let { "dots-$it" } ?: "pill-${p.number("span_px")?.let(::compact) ?: "0"}"
        if ((p.number("nmarkers") ?: 0.0) <= 1) return out
    }
    val awake = activeRouteIdx(p, at, classesOff)?.toSet()
    val ids = bulletIdsOf(p, awake?.let { set -> { i: Int -> i !in set } })
    if (ids.isNotEmpty()) out["brow"] = "row-" + ids.joinToString("|")
    out["nrows"] = rows(p.text("name"))
    return out
}

/** A number as JavaScript prints it into an id: `12` not `12.0`. */
private fun compact(n: Double) = if (n == Math.floor(n) && !n.isInfinite()) n.toLong().toString() else n.toString()

/** `shownSymbols` for the whole network: the stations still running a shown class, their bullets prepared, each kept with its [T]. */
/** Bullets fade by [fadeAt] even when [at] is null, as the web judges them by now under Full service. */
fun <T> shownSymbols(
    symbols: List<Pair<T, SymbolProps>>,
    at: ServiceHour?,
    classesOff: Set<String>,
    rows: (String) -> Int,
    fadeAt: ServiceHour? = at,
): List<Pair<T, SymbolProps>> {
    val filtered = at != null || classesOff.isNotEmpty()
    return symbols.filter { !filtered || stationVisible(withCatRoutes(it.second), at, classesOff) }
        .map { (key, p) -> key to prepareSymbol(p, fadeAt, classesOff, rows) }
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
