package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.geo.METERS_PER_DEGREE
import app.parchment.lib.offline.TileMath
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineSource
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/route-tiles.ts and the scheduling of route-prefetch.service.ts.

data class TileId(val z: Int, val x: Int, val y: Int)

/** The route is sampled this often, well under a tile's width at any zoom worth fetching ahead. */
private const val SAMPLE_METERS = 150.0

/** The view shows about this far either side of the route. */
const val ROUTE_TILES_REACH_METERS = 500.0
const val MAX_TILES_PER_BURST = 150

/** The tiles at zoom [z] within [reach] metres of the route between [from] and [to], in travel order. */
fun routeTiles(route: MeasuredLine, from: Double, to: Double, z: Int, reach: Double): List<TileId> {
    val tiles = mutableListOf<TileId>()
    val seen = HashSet<TileId>()
    val end = min(route.length, to)
    var s = max(0.0, from)
    while (true) {
        val point = pointAt(route, s)
        val dLat = reach / METERS_PER_DEGREE
        val dLng = dLat / max(0.01, cos(Math.toRadians(point.lat)))
        val range = TileMath.tileRange(OfflineBounds(point.lng - dLng, point.lat - dLat, point.lng + dLng, point.lat + dLat), z)
        for (x in range.minX..range.maxX) {
            for (y in range.minY..range.maxY) {
                val tile = TileId(z, x, y)
                if (seen.add(tile)) tiles += tile
            }
        }
        if (s >= end) break
        s = min(end, s + SAMPLE_METERS)
    }
    return tiles
}

/** How far ahead tiles are fetched for the mode underway, by how fast it covers ground; metres. */
fun tilesAheadMeters(mode: String): Double = when (canonicalMode(mode)) {
    "cycling" -> 3000.0
    "walking" -> 1200.0
    else -> 8000.0
}

/** When the next burst is due: once the traveller is halfway through the stretch already fetched. */
fun tilesDue(s: Double, ahead: Double, coveredTo: Double): Boolean = s + ahead / 2 >= coveredTo

/**
 * Which tile URLs each burst fetches: nothing until the traveller is halfway through the stretch already covered, then
 * the next stretch's tiles at the map's zoom, each URL once per route and at most [cap] a burst.
 */
class RouteTileBursts(private val cap: Int = MAX_TILES_PER_BURST, private val reach: Double = ROUTE_TILES_REACH_METERS) {
    private val fetched = HashSet<String>()
    private var coveredTo = Double.NEGATIVE_INFINITY
    private var coveredRoute: MeasuredLine? = null

    fun isDue(route: MeasuredLine, s: Double, mode: String): Boolean =
        route !== coveredRoute || tilesDue(s, tilesAheadMeters(mode), coveredTo)

    /** The next burst's URLs, empty when none is due. */
    fun next(route: MeasuredLine, s: Double, mode: String, zoom: Double, sources: List<OfflineSource>): List<String> {
        if (!isDue(route, s, mode)) return emptyList()
        val from = if (route === coveredRoute) max(s, coveredTo) else s
        coveredRoute = route
        coveredTo = s + tilesAheadMeters(mode)
        val z = floor(zoom).toInt()
        val urls = mutableListOf<String>()
        for (source in sources) {
            if (z < source.minzoom) continue
            for (tile in routeTiles(route, from, coveredTo, min(z, source.styleMaxzoom ?: source.maxzoom), reach)) {
                val url = TileMath.tileUrl(source.tiles, tile.z, tile.x, tile.y)
                if (fetched.add(url)) urls += url
            }
        }
        urls.drop(cap).forEach(fetched::remove)
        return urls.take(cap)
    }

    /** A tile that didn't land may be asked for again. */
    fun failed(url: String) {
        fetched -= url
    }

    fun reset() {
        fetched.clear()
        coveredTo = Double.NEGATIVE_INFINITY
        coveredRoute = null
    }
}
