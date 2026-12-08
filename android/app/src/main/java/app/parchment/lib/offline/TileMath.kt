package app.parchment.lib.offline

import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Port of `tile-math.ts`: which tiles a source has over an area. */
object TileMath {
    private const val MAX_LAT = 85.0511287798
    private val NON_TILE_PLACEHOLDER = Regex("""\{(?!z\}|x\}|y\}|-y\})[^}]*\}""")

    data class TileRange(val z: Int, val minX: Int, val maxX: Int, val minY: Int, val maxY: Int) {
        val count: Int get() = (maxX - minX + 1) * (maxY - minY + 1)
    }

    fun lngToTileX(lng: Double, z: Int): Int {
        val n = 1 shl z
        return floor((lng + 180) / 360 * n).toInt().coerceIn(0, n - 1)
    }

    fun latToTileY(lat: Double, z: Int): Int {
        val n = 1 shl z
        val rad = lat.coerceIn(-MAX_LAT, MAX_LAT) * PI / 180
        return floor((1 - ln(tan(rad) + 1 / cos(rad)) / PI) / 2 * n).toInt().coerceIn(0, n - 1)
    }

    fun intersect(a: OfflineBounds, b: OfflineBounds?): OfflineBounds? {
        b ?: return a
        val area = OfflineBounds(maxOf(a.west, b.west), maxOf(a.south, b.south), minOf(a.east, b.east), minOf(a.north, b.north))
        return area.takeIf { it.west < it.east && it.south < it.north }
    }

    fun tileRange(bounds: OfflineBounds, z: Int) =
        TileRange(z, lngToTileX(bounds.west, z), lngToTileX(bounds.east, z), latToTileY(bounds.north, z), latToTileY(bounds.south, z))

    fun countTilesByZoom(source: OfflineSource, bounds: OfflineBounds): List<Pair<Int, Int>> {
        val area = intersect(bounds, source.bounds) ?: return emptyList()
        if (source.minzoom > source.maxzoom) return emptyList()
        return (source.minzoom..source.maxzoom).map { it to tileRange(area, it).count }
    }

    fun countTiles(source: OfflineSource, bounds: OfflineBounds) = countTilesByZoom(source, bounds).sumOf { it.second }

    /** Fills a template the way MapLibre does, including its subdomain pick. */
    fun tileUrl(templates: List<String>, z: Int, x: Int, y: Int): String =
        templates[(x + y) % templates.size]
            .replace("{z}", z.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())
            .replace("{-y}", ((1 shl z) - 1 - y).toString())

    /** Templates with placeholders other than z/x/y can't be enumerated. */
    fun isEnumerableTemplate(template: String) = !NON_TILE_PLACEHOLDER.containsMatchIn(template)

    /** Approximate east-west width at the middle, in kilometres. */
    fun boundsWidthKm(bounds: OfflineBounds): Double {
        val midLat = (bounds.south + bounds.north) / 2
        return (bounds.east - bounds.west) * 111.32 * cos(midLat * PI / 180)
    }
}
