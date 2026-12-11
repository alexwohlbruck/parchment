package app.parchment.lib.offline

import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineLayerOption
import app.parchment.types.OfflineSource
import app.parchment.types.OfflineSourceKind
import kotlin.math.pow

/** Port of `region-plan.ts`: how many tiles and files an area holds, and roughly how many bytes. */
object RegionPlan {
    /** Past this many tiles and files a download takes too long and too much space, on every platform. */
    const val MAX_TILES = 30_000

    private const val AVERAGE_FILE_BYTES = 40_000.0
    private const val SAMPLE_WEIGHT = 0.5
    private const val MIN_TILE_BYTES = 2_000.0
    private const val MAX_TILE_BYTES = 500_000.0

    private fun averageTileBytes(kind: OfflineSourceKind) = when (kind) {
        OfflineSourceKind.Vector -> 45_000.0
        OfflineSourceKind.Raster -> 30_000.0
        OfflineSourceKind.RasterDem -> 90_000.0
    }

    /** [optionBytes]: a source or file two options share counts toward the first. */
    data class Plan(
        val sources: List<OfflineSource>,
        val files: List<String>,
        val total: Int,
        val estimatedBytes: Double,
        val optionBytes: Map<String, Double>,
    ) {
        val isTooLarge: Boolean get() = total > MAX_TILES
    }

    /** One tile at [z] from a sample at the source's deepest zoom: a zoom out covers four times the ground and is about twice the size. */
    fun scaledTileBytes(sample: Double, maxzoom: Int, z: Int): Double =
        (sample * SAMPLE_WEIGHT * 2.0.pow(maxzoom - z)).coerceIn(MIN_TILE_BYTES, MAX_TILE_BYTES)

    fun plan(bounds: OfflineBounds, options: List<OfflineLayerOption>, sampledBytes: (OfflineSource) -> Double? = { null }): Plan {
        val seen = mutableSetOf<String>()
        val sources = mutableListOf<OfflineSource>()
        val files = LinkedHashSet<String>()
        val optionBytes = LinkedHashMap<String, Double>()
        var tiles = 0
        for (option in options) {
            var bytes = 0.0
            val optionFiles = option.files.toMutableList()
            for (source in option.sources) {
                val key = source.tiles.firstOrNull() ?: continue
                if (!seen.add(key)) continue
                val zooms = TileMath.countTilesByZoom(source, bounds)
                val count = zooms.sumOf { it.second }
                if (count == 0) continue
                sources += source
                optionFiles += source.files
                tiles += count
                val sample = sampledBytes(source)
                for ((z, n) in zooms) bytes += n * (sample?.let { scaledTileBytes(it, source.maxzoom, z) } ?: averageTileBytes(source.kind))
            }
            for (file in optionFiles) if (files.add(file)) bytes += AVERAGE_FILE_BYTES
            optionBytes[option.id] = bytes
        }
        return Plan(sources, files.toList(), tiles + files.size, optionBytes.values.sum(), optionBytes)
    }

    /** The URL of the deepest tile under the area's centre (`sampleUrl`). */
    fun sampleUrl(source: OfflineSource, bounds: OfflineBounds): String {
        val z = source.maxzoom
        val center = bounds.center
        return TileMath.tileUrl(source.tiles, z, TileMath.lngToTileX(center.lng, z), TileMath.latToTileY(center.lat, z))
    }
}
