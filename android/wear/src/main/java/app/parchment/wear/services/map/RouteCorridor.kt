package app.parchment.wear.services.map

import android.util.Log
import app.parchment.lib.map.corridorTiles
import app.parchment.lib.map.tileCacheKey
import app.parchment.lib.map.tileStem
import app.parchment.types.Coordinates
import app.parchment.wear.services.device.DeviceConditions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

/**
 * The tiles along a route the user is about to take (31l *Where packs come from*): z13–z16 within 300 m, up to 8 MB on
 * cellular and 40 MB on Wi-Fi, kept beside the packs until the trip ends.
 */
class RouteCorridor(
    private val loader: TileLoader,
    private val source: TileSource,
    private val offline: OfflineTiles,
    private val disk: TileDiskCache,
    private val conditions: DeviceConditions,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var line: List<Coordinates>? = null

    fun prefetch(route: List<Coordinates>) {
        if (route.size < 2 || route == line || !conditions.online.value) return
        line = route
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            val manifest = loader.loadManifest() ?: return@launch
            val (variant, scale) = loader.style ?: (manifest.variant(dark = true) to manifest.scales.max())
            val cap = if (conditions.unmetered.value) WIFI_CAP_BYTES else CELLULAR_CAP_BYTES
            val tiles = corridorTiles(route, BUFFER_M, ZOOMS, limit = (cap / TYPICAL_TILE_BYTES).toInt()) ?: corridorTiles(route, BUFFER_M, ZOOMS)!!
            var bytes = 0L
            for (batch in tiles.chunked(TileSource.CONCURRENT)) {
                if (bytes >= cap) break
                bytes += batch.map { tile ->
                    async {
                        val stem = tileStem(variant, scale, tile)
                        if (offline.corridor.has(stem)) return@async 0L
                        val data = disk.read(tileCacheKey(manifest.version, variant, scale, tile))
                            ?: (source.tile(manifest, variant, scale, tile) as? TileResponse.Fresh)?.bytes
                            ?: return@async 0L
                        offline.corridor.write(stem, data)
                        data.size.toLong()
                    }
                }.awaitAll().sum()
            }
            Log.i(TAG, "Corridor kept ${bytes / 1024} KB over ${tiles.size} tiles")
        }
    }

    /** The trip ended: the corridor goes. */
    fun clear() {
        job?.cancel()
        job = null
        line = null
        scope.launch(Dispatchers.IO) { offline.corridor.clear() }
    }

    private companion object {
        const val TAG = "RouteCorridor"
        const val BUFFER_M = 300.0
        val ZOOMS = 13..16
        const val CELLULAR_CAP_BYTES = 8L * 1024 * 1024
        const val WIFI_CAP_BYTES = 40L * 1024 * 1024
        const val TYPICAL_TILE_BYTES = 20_000L
    }
}
