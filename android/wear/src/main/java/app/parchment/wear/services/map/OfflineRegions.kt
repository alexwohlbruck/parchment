package app.parchment.wear.services.map

import android.content.Context
import android.util.Log
import app.parchment.lib.map.GeoBounds
import app.parchment.lib.map.TileId
import app.parchment.lib.map.WorldPoint
import app.parchment.lib.map.coordinatesOf
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineGeometryRegionDefinition
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionDefinition
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Point

/** How fetching a region ended. */
sealed interface RegionResult {
    data class Done(val bytes: Long) : RegionResult
    /** The network stalled: try again on the next run. */
    data object Later : RegionResult
    data object Failed : RegionResult
}

/** What [app.parchment.wear.services.offline.OfflineDownloads] needs from the engine's offline store. */
interface RegionDownloader {
    /** Fetches the area's region, revalidating every tile when [refresh]; [progress] gets 0–1. */
    suspend fun download(id: String, bounds: GeoBounds, refresh: Boolean, progress: (Float) -> Unit): RegionResult

    suspend fun delete(id: String)
}

/**
 * Saved areas and the route corridor as the engine's offline regions (31l), named by the area's id in their metadata.
 * The engine keeps their tiles out of its ambient cache's eviction.
 */
class OfflineRegions(context: Context, private val styleUrl: suspend () -> String) : RegionDownloader {
    private val manager by lazy {
        MapLibre.getInstance(context.applicationContext)
        OfflineManager.getInstance(context.applicationContext).apply { setOfflineMapboxTileCountLimit(TILE_LIMIT) }
    }

    override suspend fun download(id: String, bounds: GeoBounds, refresh: Boolean, progress: (Float) -> Unit): RegionResult {
        val style = styleUrl()
        return withContext(Dispatchers.Main) {
            val region = find(id)?.also { if (refresh) invalidate(it) }
                ?: create(id, OfflineTilePyramidRegionDefinition(style, LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west), AREA_ZOOMS.start, AREA_ZOOMS.endInclusive, PIXEL_RATIO))
                ?: return@withContext RegionResult.Failed
            follow(region, capBytes = null, progress)
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.Main) { find(id)?.let { remove(it) } ?: Unit }

    /** The route's corridor: every z15 square within [tiles], up to [capBytes]. Replaces the last one. */
    suspend fun corridor(tiles: Collection<TileId>, capBytes: Long): RegionResult {
        val style = styleUrl()
        return withContext(Dispatchers.Main) {
            find(CORRIDOR)?.let { remove(it) }
            val squares = MultiPolygon.fromLngLats(tiles.map { listOf(square(it)) })
            val region = create(CORRIDOR, OfflineGeometryRegionDefinition(style, squares, CORRIDOR_ZOOMS.start, CORRIDOR_ZOOMS.endInclusive, PIXEL_RATIO))
                ?: return@withContext RegionResult.Failed
            follow(region, capBytes) {}
        }
    }

    suspend fun clearCorridor() = delete(CORRIDOR)

    /** Signed out: every region and the ambient cache go. */
    suspend fun wipe() = withContext(Dispatchers.Main) {
        list().forEach { remove(it) }
        suspendCancellableCoroutine { done ->
            manager.clearAmbientCache(object : OfflineManager.FileSourceCallback {
                override fun onSuccess() = done.resume(Unit)
                override fun onError(message: String) = done.resume(Unit)
            })
        }
    }

    private suspend fun follow(region: OfflineRegion, capBytes: Long?, progress: (Float) -> Unit): RegionResult =
        callbackFlow<OfflineRegionStatus?> {
            region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                override fun onStatusChanged(status: OfflineRegionStatus) {
                    trySend(status)
                }

                override fun onError(error: OfflineRegionError) {
                    Log.w(TAG, "Offline region ${error.reason}: ${error.message}")
                }

                override fun mapboxTileCountLimitExceeded(limit: Long) {
                    trySend(null)
                }
            })
            region.setDownloadState(OfflineRegion.STATE_ACTIVE)
            awaitClose {
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                region.setObserver(null)
            }
        }.stalls().mapNotNull { status ->
            when {
                status == null -> RegionResult.Failed
                status.isComplete -> RegionResult.Done(status.completedResourceSize)
                capBytes != null && status.completedResourceSize >= capBytes -> RegionResult.Done(status.completedResourceSize)
                else -> {
                    if (status.requiredResourceCount > 0) progress(status.completedResourceCount.toFloat() / status.requiredResourceCount)
                    null
                }
            }
        }.catch { if (it is TimeoutCancellationException) emit(RegionResult.Later) else throw it }.first()

    @OptIn(FlowPreview::class)
    private fun <T> kotlinx.coroutines.flow.Flow<T>.stalls() = timeout(STALL_MS.milliseconds)

    private suspend fun list(): List<OfflineRegion> = suspendCancellableCoroutine { done ->
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) = done.resume(offlineRegions.orEmpty().toList())
            override fun onError(error: String) = done.resume(emptyList())
        })
    }

    private suspend fun find(id: String): OfflineRegion? = list().firstOrNull { it.metadata.decodeToString() == id }

    private suspend fun create(id: String, definition: OfflineRegionDefinition): OfflineRegion? = suspendCancellableCoroutine { done ->
        manager.createOfflineRegion(definition, id.encodeToByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) = done.resume(offlineRegion)
            override fun onError(error: String) {
                Log.w(TAG, "Couldn't create region $id: $error")
                done.resume(null)
            }
        })
    }

    private suspend fun invalidate(region: OfflineRegion) = suspendCancellableCoroutine { done ->
        region.invalidate(object : OfflineRegion.OfflineRegionInvalidateCallback {
            override fun onInvalidate() = done.resume(Unit)
            override fun onError(error: String) = done.resume(Unit)
        })
    }

    private suspend fun remove(region: OfflineRegion) {
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        suspendCancellableCoroutine { done ->
            region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() = done.resume(Unit)
                override fun onError(error: String) = done.resume(Unit)
            })
        }
    }

    private fun square(tile: TileId): List<Point> {
        val n = (1 shl tile.z).toDouble()
        val corners = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1, 0 to 0)
        return corners.map { (dx, dy) -> coordinatesOf(WorldPoint((tile.x + dx) / n, (tile.y + dy) / n)).let { Point.fromLngLat(it.lng, it.lat) } }
    }

    private companion object {
        const val TAG = "OfflineRegions"
        const val CORRIDOR = "corridor"
        /** 31l's z10–z16 and z13–z16, in the engine's 512-point zooms. Tiles past the source's z14 are drawn from z14. */
        val AREA_ZOOMS = 9.0..15.0
        val CORRIDOR_ZOOMS = 12.0..15.0
        const val PIXEL_RATIO = 1f
        const val TILE_LIMIT = 60_000L
        /** No word from the engine for this long, and the run gives up until the next. */
        const val STALL_MS = 120_000L
    }
}
