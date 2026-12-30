package app.parchment.wear.services.map

import android.util.Log
import app.parchment.lib.map.TileId
import app.parchment.lib.map.corridorTiles
import app.parchment.lib.map.worldOf
import app.parchment.types.Coordinates
import app.parchment.wear.services.device.DeviceConditions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The map along a route the user is about to take (31l *Where packs come from*): within 300 m, up to 8 MB on cellular
 * and 40 MB on Wi-Fi, kept as an offline region until the trip ends.
 */
class RouteCorridor(
    private val regions: OfflineRegions,
    private val conditions: DeviceConditions,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var line: List<Coordinates>? = null
    @Volatile private var squares: Set<TileId> = emptySet()

    fun prefetch(route: List<Coordinates>) {
        if (route.size < 2 || route == line || !conditions.online.value) return
        line = route
        job?.cancel()
        job = scope.launch {
            val tiles = corridorTiles(route, BUFFER_M, SQUARE_ZOOM..SQUARE_ZOOM).orEmpty().toSet()
            squares = tiles
            val cap = if (conditions.unmetered.value) WIFI_CAP_BYTES else CELLULAR_CAP_BYTES
            val result = regions.corridor(tiles, cap)
            Log.i(TAG, "Corridor over ${tiles.size} squares: $result")
        }
    }

    /** Whether the corridor reaches this point, for *Not saved for offline*. */
    fun covers(lat: Double, lng: Double): Boolean {
        val at = worldOf(lat, lng)
        val n = 1 shl SQUARE_ZOOM
        return TileId(SQUARE_ZOOM, (at.x * n).toInt(), (at.y * n).toInt()) in squares
    }

    /** The trip ended: the corridor goes. A corridor left by a killed process goes when the next one replaces it. */
    fun clear() {
        if (line == null) return
        job?.cancel()
        job = null
        line = null
        squares = emptySet()
        scope.launch { regions.clearCorridor() }
    }

    private companion object {
        const val TAG = "RouteCorridor"
        const val BUFFER_M = 300.0
        const val SQUARE_ZOOM = 15
        const val CELLULAR_CAP_BYTES = 8L * 1024 * 1024
        const val WIFI_CAP_BYTES = 40L * 1024 * 1024
    }
}
