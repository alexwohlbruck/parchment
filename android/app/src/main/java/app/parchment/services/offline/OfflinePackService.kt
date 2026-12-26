package app.parchment.services.offline

import android.content.Context
import android.util.Log
import app.parchment.lib.offline.OfflineProgress
import app.parchment.lib.offline.RegionStyle
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflinePart
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.maplibre.android.geometry.LatLngBounds
import app.parchment.services.map.MapLibreStart
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

/**
 * The engine's offline regions behind the areas: one per part, tagged with the area in its metadata, plus the ambient
 * cache's size. Changes are reported at most every 250 ms per area. Main thread only, as the engine's callbacks are.
 */
class OfflinePackService(
    private val context: Context,
    private val scope: CoroutineScope,
    private val online: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    data class PackContext(val v: Int = 1, val area: String, val part: OfflinePart)

    private class Pack(val region: OfflineRegion, val context: PackContext) {
        var status: OfflineRegionStatus? = null
        var active = false
    }

    /** Called with an area whose packs moved. */
    var onChange: ((String) -> Unit)? = null

    private val manager by lazy {
        MapLibreStart.ensure(context)
        OfflineManager.getInstance(context)
    }
    private val packs = mutableListOf<Pack>()
    private val loaded = CompletableDeferred<Unit>()
    private val lastError = HashMap<String, Long>()
    private val lastProgress = HashMap<String, Pair<Long, Long>>()
    private val pending = mutableSetOf<String>()
    private var flush: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        manager.setMaximumAmbientCacheSize(AMBIENT_CACHE_BYTES, object : OfflineManager.FileSourceCallback {
            override fun onSuccess() = Unit
            override fun onError(message: String) = Log.w(TAG, "Ambient cache size not set: $message").let {}
        })
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions.orEmpty().forEach { region -> contextOf(region)?.let { adopt(region, it) } ?: region.delete(noopDelete) }
                loaded.complete(Unit)
            }

            override fun onError(error: String) {
                Log.w(TAG, "Couldn't list offline regions: $error")
                loaded.complete(Unit)
            }
        })
    }

    suspend fun awaitLoaded() = loaded.await()

    /** Debug: only the packs are left, to check an area draws from them alone. */
    fun clearAmbientCache() = manager.clearAmbientCache(object : OfflineManager.FileSourceCallback {
        override fun onSuccess() = Unit
        override fun onError(message: String) = Unit
    })

    private fun contextOf(region: OfflineRegion): PackContext? = runCatching { json.decodeFromString<PackContext>(region.metadata.decodeToString()) }.getOrNull()

    private fun adopt(region: OfflineRegion, context: PackContext): Pack {
        val pack = Pack(region, context)
        packs += pack
        region.setDeliverInactiveMessages(true)
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                pack.status = status
                val area = context.area
                val completed = packsOf(area).sumOf { it.status?.completedResourceCount ?: 0 }
                if (completed != lastProgress[area]?.first) lastProgress[area] = completed to clock()
                report(area)
            }

            override fun onError(error: OfflineRegionError) {
                if (error.reason == OfflineRegionError.REASON_CONNECTION) return
                Log.w(TAG, "Offline region error ${error.reason}: ${error.message}")
                lastError[context.area] = clock()
                report(context.area)
                scope.launch {
                    delay(OfflineProgress.FAIL_AFTER_MS + 1_000)
                    report(context.area)
                }
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) = Unit
        })
        region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
            override fun onStatus(status: OfflineRegionStatus?) {
                pack.status = status
                report(context.area)
            }

            override fun onError(error: String?) = Unit
        })
        return pack
    }

    /** The newest pack of each part for [area]. */
    private fun current(area: String): Map<OfflinePart, Pack> =
        packsOf(area).groupBy { it.context.part }.mapValues { (_, list) -> list.maxBy { it.region.id } }

    private fun packsOf(area: String) = packs.filter { it.context.area == area }

    fun parts(area: String): Set<OfflinePart> = current(area).keys

    val areasWithPacks: Set<String> get() = packs.map { it.context.area }.toSet()

    suspend fun create(area: String, part: OfflinePart, bounds: OfflineBounds, pixelRatio: Float): Boolean = suspendCancellableCoroutine { done ->
        val definition = OfflineTilePyramidRegionDefinition(
            RegionStyle.url(area, part),
            LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west),
            part.minZoom,
            part.maxZoom,
            pixelRatio,
            false,
        )
        val metadata = json.encodeToString(PackContext.serializer(), PackContext(area = area, part = part)).encodeToByteArray()
        manager.createOfflineRegion(definition, metadata, object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                adopt(offlineRegion, PackContext(area = area, part = part))
                done.resume(true)
            }

            override fun onError(error: String) {
                Log.w(TAG, "Couldn't create the $part pack: $error")
                done.resume(false)
            }
        })
    }

    fun resume(area: String) {
        lastProgress[area] = (lastProgress[area]?.first ?: 0L) to clock()
        for (pack in current(area).values) if (pack.status?.isComplete != true && !pack.active) {
            pack.region.setDownloadState(OfflineRegion.STATE_ACTIVE)
            pack.active = true
        }
    }

    fun suspend(area: String) = packsOf(area).forEach(::deactivate)

    fun suspendAll() = packs.forEach(::deactivate)

    private fun deactivate(pack: Pack) {
        if (!pack.active) return
        pack.region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        pack.active = false
    }

    fun isActive(area: String) = packsOf(area).any { it.active }

    /** Every resource is revalidated on the next download, so unchanged tiles cost a 304. */
    suspend fun invalidate(area: String) {
        for (pack in current(area).values) suspendCancellableCoroutine { done ->
            pack.region.invalidate(object : OfflineRegion.OfflineRegionInvalidateCallback {
                override fun onInvalidate() {
                    pack.status = null
                    done.resume(Unit)
                }

                override fun onError(error: String) = done.resume(Unit)
            })
        }
    }

    private suspend fun remove(pack: Pack) {
        deactivate(pack)
        pack.region.setObserver(null)
        packs -= pack
        suspendCancellableCoroutine { done ->
            pack.region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() = done.resume(Unit)
                override fun onError(error: String) = done.resume(Unit)
            })
        }
    }

    suspend fun remove(area: String) {
        packsOf(area).forEach { remove(it) }
        lastError -= area
        lastProgress -= area
    }

    /** Once the newest tiles pack is complete, the packs an edit replaced, and those of parts it dropped, go. */
    suspend fun removeSuperseded(area: String, keeping: Set<OfflinePart>) {
        val current = current(area)
        if (current[OfflinePart.Tiles]?.status?.isComplete != true) return
        val keep = current.filterKeys { it in keeping }.values.map { it.region.id }.toSet()
        packsOf(area).filter { it.region.id !in keep }.forEach { remove(it) }
    }

    /** Each pack's progress, or null until the engine has reported every one's status. */
    fun progress(area: String): List<OfflineProgress.Pack>? {
        if (current(area).values.any { it.status == null }) return null
        val failed = OfflineProgress.isFailed(lastError[area], lastProgress[area]?.second ?: 0L, clock(), online())
        return current(area).map { (part, pack) ->
            val status = pack.status
            OfflineProgress.Pack(
                part = part,
                completed = status?.completedResourceCount ?: 0,
                expected = status?.requiredResourceCount ?: 0,
                precise = status?.isRequiredResourceCountPrecise ?: false,
                bytes = status?.completedResourceSize ?: 0,
                complete = status?.isComplete ?: false,
                failed = failed && status?.isComplete != true,
            )
        }
    }

    private fun report(area: String) {
        pending += area
        if (flush != null) return
        flush = scope.launch {
            delay(PROGRESS_INTERVAL_MS)
            val areas = pending.toList()
            pending.clear()
            flush = null
            areas.forEach { onChange?.invoke(it) }
        }
    }

    companion object {
        /** The web's `map-tiles` cache holds about this much; the engine's default holds less than half. */
        const val AMBIENT_CACHE_BYTES = 128L * 1024 * 1024
        private const val PROGRESS_INTERVAL_MS = 250L
        private const val TAG = "OfflinePacks"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val noopDelete = object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() = Unit
            override fun onError(error: String) = Unit
        }
    }
}
