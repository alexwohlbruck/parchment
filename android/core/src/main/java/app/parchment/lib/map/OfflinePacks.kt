package app.parchment.lib.map

import app.parchment.types.Coordinates
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

private const val EARTH_CIRCUMFERENCE = 40_075_016.686
private const val METRES_PER_DEGREE_LAT = 111_320.0

/** What *Save this area* keeps: the map on screen plus [marginM] on every side (31l *Where packs come from*). */
fun saveAreaBounds(camera: WorldCamera, viewport: Viewport, marginM: Double = 2_000.0): GeoBounds {
    val topLeft = coordinatesOf(camera.worldAt(ScreenPoint(0.0, 0.0), viewport))
    val bottomRight = coordinatesOf(camera.worldAt(ScreenPoint(viewport.widthPx, viewport.heightPx), viewport))
    val dLat = marginM / METRES_PER_DEGREE_LAT
    val midLat = (topLeft.lat + bottomRight.lat) / 2
    val dLng = marginM / (METRES_PER_DEGREE_LAT * cos(Math.toRadians(midLat)).coerceAtLeast(0.01))
    return GeoBounds(
        west = (topLeft.lng - dLng).coerceAtLeast(-180.0),
        south = (bottomRight.lat - dLat).coerceAtLeast(-MAX_MERCATOR_LAT),
        east = (bottomRight.lng + dLng).coerceAtMost(180.0),
        north = (topLeft.lat + dLat).coerceAtMost(MAX_MERCATOR_LAT),
    )
}

/**
 * Every tile within [bufferM] of the route at each zoom, nearest the start first so a cut-short prefetch still has
 * the beginning. Null when it would pass [limit] tiles.
 */
fun corridorTiles(line: List<Coordinates>, bufferM: Double, zooms: IntRange, limit: Int = Int.MAX_VALUE): List<TileId>? {
    if (line.isEmpty()) return emptyList()
    val points = line.map { worldOf(it.lat, it.lng) to it.lat }
    val tiles = LinkedHashSet<TileId>()
    for (z in zooms) {
        val n = 2.0.pow(z)
        fun index(world: Double) = floor(world * n).toInt().coerceIn(0, n.toInt() - 1)
        fun mark(p: WorldPoint, lat: Double): Boolean {
            val r = bufferM / (EARTH_CIRCUMFERENCE * cos(Math.toRadians(lat)))
            for (ty in index(p.y - r)..index(p.y + r)) for (tx in index(p.x - r)..index(p.x + r)) tiles += TileId(z, tx, ty)
            return tiles.size <= limit
        }
        points.forEachIndexed { i, (a, latA) ->
            if (!mark(a, latA)) return null
            val (b, latB) = points.getOrNull(i + 1) ?: return@forEachIndexed
            val steps = ceil(max(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y)) * n * 2).toInt()
            for (s in 1 until steps) {
                val t = s.toDouble() / steps
                if (!mark(WorldPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t), latA + (latB - latA) * t)) return null
            }
        }
    }
    return tiles.toList()
}

/** Metres along [line], for the 1 km rule on route overviews. */
fun lineLengthM(line: List<Coordinates>): Double = line.zipWithNext().sumOf { (a, b) ->
    val dLat = (b.lat - a.lat) * METRES_PER_DEGREE_LAT
    val dLng = (b.lng - a.lng) * METRES_PER_DEGREE_LAT * cos(Math.toRadians((a.lat + b.lat) / 2))
    kotlin.math.sqrt(dLat * dLat + dLng * dLng)
}

/** A pack drawn from an older map is refreshed once it has been kept 60 days (31l *Downloading*). */
fun packNeedsRefresh(packVersion: String, currentVersion: String?, downloadedAtMs: Long, nowMs: Long): Boolean =
    currentVersion != null && packVersion != currentVersion && nowMs - downloadedAtMs > REFRESH_AFTER_MS

const val REFRESH_AFTER_MS = 60L * 24 * 60 * 60 * 1000

/** One saved pack, as the storage cap weighs it. */
data class StoredPack(val id: String, val bytes: Long, val usedAtMs: Long)

/** The packs to delete, oldest unused first, so [incomingBytes] fits under [capBytes]; [keep] is never chosen. */
fun packsToEvict(packs: List<StoredPack>, incomingBytes: Long, capBytes: Long, keep: String? = null): List<String> {
    var total = packs.sumOf { it.bytes } + incomingBytes
    if (total <= capBytes) return emptyList()
    val out = mutableListOf<String>()
    for (pack in packs.filter { it.id != keep }.sortedBy { it.usedAtMs }) {
        if (total <= capBytes) break
        out += pack.id
        total -= pack.bytes
    }
    return out
}
