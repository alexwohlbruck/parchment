package app.parchment.wear.services.map

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.RasterManifest
import app.parchment.lib.map.TileId
import app.parchment.lib.map.TilePyramid
import app.parchment.lib.map.tileCacheKey
import app.parchment.lib.map.tileStem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** A decoded tile and when it arrived, for the fade-in. */
class LoadedTile(val image: ImageBitmap, val atMs: Long, val stale: Boolean)

/** What one map wants this moment (31i *Tile loading* steps 3–5). */
data class TileWants(val order: List<TileId>, val decode: Set<TileId>, val keep: Set<TileId>, val camera: WorldCamera, val z: Int)

/**
 * Fetches, caches and decodes tiles for whichever map is on screen. Decoded tiles live in a 24-tile memory LRU;
 * the ring beyond the viewport is only fetched to disk. Four requests at once, decoding off the main thread.
 * Offline packs and the route corridor are read first, and the last manifest is kept so the map opens offline.
 */
class TileLoader(
    private val source: TileSource,
    private val disk: TileDiskCache,
    private val scope: CoroutineScope,
    private val offline: OfflineTiles? = null,
    private val manifestFile: File? = null,
) {
    private val manifestJson = Json { ignoreUnknownKeys = true }
    private val _manifest = MutableStateFlow<RasterManifest?>(null)
    val manifest: StateFlow<RasterManifest?> = _manifest

    private val _updates = MutableStateFlow(0)
    /** Bumps whenever a tile is decoded, so a still map redraws once. */
    val updates: StateFlow<Int> = _updates

    private val memory = LruCache<TileId, LoadedTile>(MEMORY_TILES)
    private val inFlight = HashMap<TileId, Job>()
    private val failures = HashMap<TileId, Int>()
    private val permits = Semaphore(TileSource.CONCURRENT)
    private val manifestLock = Mutex()
    /** The camera's latest ask, replayed when the style is set and when the map is shown again after [trim]. */
    private var lastWants: TileWants? = null
    private var current: Pair<String, Int>? = null
    private var sweptAt: WorldCamera? = null
    @Volatile private var pausedUntilMs = 0L

    fun tile(id: TileId): LoadedTile? = memory.get(id)

    fun decoded(id: TileId): Boolean = memory.get(id) != null

    suspend fun loadManifest(): RasterManifest? = manifestLock.withLock {
        _manifest.value ?: (runCatching { source.manifest() }.onFailure { Log.i(TAG, "No manifest: ${it.message}") }.getOrNull()?.also(::keepManifest) ?: keptManifest())
            ?.also { _manifest.value = it }
    }

    /** The style the map draws in now, for saving the area on screen. */
    val style: Pair<String, Int>? get() = current

    private fun keepManifest(manifest: RasterManifest) {
        val file = manifestFile ?: return
        runCatching { file.parentFile?.mkdirs(); file.writeText(manifestJson.encodeToString(RasterManifest.serializer(), manifest)) }
    }

    private fun keptManifest(): RasterManifest? = manifestFile?.takeIf { it.exists() }?.let { file ->
        runCatching { manifestJson.decodeFromString(RasterManifest.serializer(), file.readText()) }.getOrNull()
    }

    /**
     * Whether the screen's middle draws with no network: a decoded tile or ancestor the map scales up, or the tile or
     * its parent in a pack or the corridor, which are the levels the map asks for.
     */
    fun offlineCovers(tile: TileId): Boolean {
        val (variant, scale) = current ?: return false
        val decoded = (0..minOf(TilePyramid.MAX_ANCESTOR_LEVELS, tile.z)).any { memory.get(tile.parent(it)) != null }
        return decoded || listOfNotNull(tile, tile.takeIf { it.z > 0 }?.parent()).any { offline?.covers(variant, scale, it) == true }
    }

    /** Switches variant or scale; decoded tiles of the old style are dropped. */
    fun use(variant: String, scale: Int) {
        if (current == variant to scale) return
        current = variant to scale
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        failures.clear()
        memory.evictAll()
        refresh()
    }

    fun refresh() {
        lastWants?.let(::request)
    }

    fun request(wants: TileWants) {
        lastWants = wants
        val manifest = _manifest.value ?: return
        val (variant, scale) = current ?: return
        val swept = sweptAt
        if (swept == null || TilePyramid.movedTiles(swept, wants.camera, wants.z) > CANCEL_AFTER_TILES) {
            sweptAt = wants.camera
            inFlight.keys.filter { it !in wants.keep }.forEach { inFlight.remove(it)?.cancel() }
            failures.entries.removeAll { it.value >= MAX_ATTEMPTS }
        }
        wants.order.forEach { id ->
            if (id in inFlight || (failures[id] ?: 0) >= MAX_ATTEMPTS) return@forEach
            val decode = id in wants.decode
            val loaded = memory.get(id)
            if (loaded != null && !loaded.stale) return@forEach
            val key = tileCacheKey(manifest.version, variant, scale, id)
            if (!decode && (disk.has(key) || offline?.covers(variant, scale, id) == true)) return@forEach
            inFlight[id] = scope.launch {
                try {
                    load(manifest, variant, scale, id, key, decode)
                } finally {
                    inFlight.remove(id)
                }
            }
        }
    }

    private suspend fun load(manifest: RasterManifest, variant: String, scale: Int, id: TileId, key: String, decode: Boolean) {
        withContext(Dispatchers.IO) { offline?.tile(variant, scale, id) ?: disk.read(key) }?.let { bytes ->
            if (decode) show(id, bytes, stale = false)
            return
        }
        if (decode && memory.get(id) == null) {
            withContext(Dispatchers.IO) { disk.readStale(manifest.version, tileStem(variant, scale, id)) }?.let { show(id, it, stale = true) }
        }
        while (true) {
            val wait = pausedUntilMs - SystemClock.uptimeMillis()
            if (wait > 0) delay(wait)
            val response = permits.withPermit { source.tile(manifest, variant, scale, id) }
            when (response) {
                is TileResponse.Fresh -> {
                    withContext(Dispatchers.IO) { disk.write(key, response.bytes) }
                    failures.remove(id)
                    if (decode) show(id, response.bytes, stale = false)
                    return
                }
                is TileResponse.Busy -> pausedUntilMs = SystemClock.uptimeMillis() + response.retryAfterMs
                TileResponse.Failed -> {
                    val attempts = (failures[id] ?: 0) + 1
                    failures[id] = attempts
                    if (attempts >= MAX_ATTEMPTS) return
                    delay(RETRY_MS)
                }
            }
        }
    }

    private suspend fun show(id: TileId, bytes: ByteArray, stale: Boolean) {
        val image = try {
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return
        memory.put(id, LoadedTile(image, SystemClock.uptimeMillis(), stale))
        _updates.value++
    }

    /** A memory warning: drop every decoded tile; the map redraws from disk as it needs them. */
    fun trim() {
        memory.evictAll()
        _updates.value++
    }

    /** Sign-out: nothing of the map stays. */
    fun wipe() {
        trim()
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        _manifest.value = null
        scope.launch(Dispatchers.IO) {
            disk.clear()
            manifestFile?.delete()
        }
    }

    private companion object {
        const val TAG = "TileLoader"
        const val MEMORY_TILES = 24
        const val CANCEL_AFTER_TILES = 2.0
        const val MAX_ATTEMPTS = 2
        const val RETRY_MS = 2_000L
    }
}
