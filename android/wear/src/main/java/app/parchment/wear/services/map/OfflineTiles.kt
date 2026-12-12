package app.parchment.wear.services.map

import app.parchment.lib.map.PMTilesReader
import app.parchment.lib.map.TileId
import app.parchment.lib.map.tileStem
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.lib.offline.OfflineArea
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Tiles the watch keeps for no connection (31l): ready packs, read before the cache and never evicted by it, and the
 * corridor along the current route, kept until the trip ends.
 */
class OfflineTiles(root: File) {
    private val packs = File(root, "packs").apply { mkdirs() }
    val corridor = TileDiskCache(File(root, "corridor"), CORRIDOR_MAX_BYTES)
    private val readers = ConcurrentHashMap<String, PMTilesReader>()
    @Volatile private var ready: List<OfflineArea> = emptyList()

    fun packFile(packId: String) = File(packs, "$packId.pmtiles")

    fun partFile(packId: String) = File(packs, "$packId.pmtiles.part")

    /** Opens the ready packs and closes ones no longer listed. */
    fun use(areas: List<OfflineArea>) {
        ready = areas.filter { it.phase == AreaPhase.Ready && it.packId != null }
        val live = ready.mapNotNull { it.packId }.toSet()
        readers.keys.filter { it !in live }.forEach { id -> readers.remove(id)?.close() }
    }

    /** A pack holds [tile] for this style: its own variant first, then any pack at the same scale. */
    fun tile(variant: String, scale: Int, tile: TileId): ByteArray? {
        val candidates = ready.filter { it.scale == scale && it.bounds.overlaps(tile) }.sortedByDescending { it.variant == variant }
        for (area in candidates) {
            val bytes = reader(area.packId!!)?.tile(tile.z, tile.x, tile.y)
            if (bytes != null) return bytes
        }
        return corridor.read(tileStem(variant, scale, tile))
    }

    /** Cheaply, whether a pack or the corridor could answer [tile] without the network. */
    fun covers(variant: String, scale: Int, tile: TileId): Boolean =
        ready.any { it.scale == scale && it.bounds.overlaps(tile) && tile.z in (reader(it.packId!!)?.let { r -> r.minZoom..r.maxZoom } ?: IntRange.EMPTY) } ||
            corridor.has(tileStem(variant, scale, tile))

    fun delete(packId: String) {
        readers.remove(packId)?.close()
        packFile(packId).delete()
        partFile(packId).delete()
        File(partFile(packId).path + ".etag").delete()
    }

    fun clear() {
        readers.values.forEach { it.close() }
        readers.clear()
        ready = emptyList()
        packs.deleteRecursively()
        packs.mkdirs()
        corridor.clear()
    }

    private fun reader(packId: String): PMTilesReader? = readers[packId] ?: runCatching { PMTilesReader(packFile(packId)) }.getOrNull()?.let { opened ->
        readers.putIfAbsent(packId, opened)?.also { opened.close() } ?: opened
    }

    companion object {
        const val CORRIDOR_MAX_BYTES = 40L * 1024 * 1024
    }
}
