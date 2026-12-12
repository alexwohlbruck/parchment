package app.parchment.wear.services.offline

import app.parchment.lib.map.PMTilesReader
import app.parchment.lib.map.RasterManifest
import app.parchment.lib.map.StoredPack
import app.parchment.lib.map.packNeedsRefresh
import app.parchment.lib.map.packsToEvict
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.lib.offline.OFFLINE_CAP_BYTES
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.services.map.OfflineTiles
import app.parchment.wear.stores.OfflineStore
import javax.net.SocketFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How a run of [OfflineDownloads] ended. */
enum class DownloadRun { Done, Later }

/**
 * Makes and fetches every saved area's pack (31l *Downloading*): asks the server for it, polls every 10 s while it
 * renders, downloads it with resume, and keeps the total under the cap by dropping the oldest unused areas. A pack
 * from an older map is refreshed after 60 days, the old one in use until the new one is whole.
 */
class OfflineDownloads(
    private val store: OfflineStore,
    private val tiles: OfflineTiles,
    private val client: PackClient,
    private val manifest: suspend () -> RasterManifest?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val pollMs: Long = POLL_MS,
) {
    private val running = Mutex()

    /** Works through every area that needs a pack, one run at a time; [progress] gets the area and its overall percent. */
    suspend fun run(socketFactory: SocketFactory? = null, progress: (OfflineArea, Int) -> Unit = { _, _ -> }): DownloadRun =
        running.withLock { runAll(socketFactory, progress) }

    private suspend fun runAll(socketFactory: SocketFactory?, progress: (OfflineArea, Int) -> Unit): DownloadRun {
        val current = manifest()?.version
        while (true) {
            val next = store.areas.value.firstOrNull { it.phase != AreaPhase.Ready && it.phase != AreaPhase.Failed }
                ?: store.areas.value.firstOrNull { it.phase == AreaPhase.Ready && packNeedsRefresh(it.version.orEmpty(), current, it.downloadedAtMs, clock()) }
                ?: return DownloadRun.Done
            if (fetch(next, socketFactory, progress) == DownloadRun.Later) return DownloadRun.Later
        }
    }

    private suspend fun fetch(area: OfflineArea, socketFactory: SocketFactory?, progress: (OfflineArea, Int) -> Unit): DownloadRun {
        val refreshing = area.phase == AreaPhase.Ready
        var packId = area.packId.takeUnless { refreshing }
        if (packId == null) {
            when (val created = client.create(PackCreate(PackBounds(area.west, area.south, area.east, area.north), area.variant, area.scale), socketFactory)) {
                is PackAnswer.Ok -> packId = created.value.packId.also { id ->
                    if (!refreshing) store.edit(area.id) { it.copy(packId = id, estimatedBytes = created.value.estimatedBytes, phase = AreaPhase.Rendering, progress = 0f) }
                }
                is PackAnswer.Later -> return later(created.afterMs)
                PackAnswer.Refused -> return failed(area, refreshing)
            }
        }
        val id = packId!!
        var ready: PackState? = null
        var retried = false
        while (ready == null) {
            if (store.area(area.id) == null) return DownloadRun.Done
            when (val state = client.status(id, socketFactory)) {
                is PackAnswer.Ok -> when (state.value.status) {
                    "ready" -> ready = state.value
                    "failed" -> {
                        if (retried || refreshing) return failed(area, refreshing)
                        retried = true
                        store.edit(area.id) { it.copy(packId = null) }
                        return fetch(store.area(area.id) ?: return DownloadRun.Done, socketFactory, progress)
                    }
                    else -> {
                        if (!refreshing) store.edit(area.id) { it.copy(phase = AreaPhase.Rendering, progress = state.value.progress.toFloat()) }
                        progress(area, (state.value.progress * 50).toInt())
                        delay(pollMs)
                    }
                }
                is PackAnswer.Later -> return later(state.afterMs)
                PackAnswer.Refused -> {
                    if (refreshing) return failed(area, true)
                    store.edit(area.id) { it.copy(packId = null, phase = AreaPhase.Pending) }
                    return DownloadRun.Later
                }
            }
        }
        val incoming = ready.bytes ?: area.estimatedBytes
        evictFor(area.id, incoming)
        if (!refreshing) store.edit(area.id) { it.copy(phase = AreaPhase.Downloading, progress = 0f) }
        val part = tiles.partFile(id)
        var lastPercent = -1
        val downloaded = client.download(id, part, socketFactory) { written, total ->
            val fraction = written.toFloat() / total
            val percent = (50 + fraction * 50).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                if (!refreshing) store.edit(area.id) { it.copy(progress = fraction) }
                progress(area, percent)
            }
        }
        val bytes = when (downloaded) {
            is PackAnswer.Ok -> downloaded.value
            is PackAnswer.Later -> return later(downloaded.afterMs)
            PackAnswer.Refused -> {
                store.edit(area.id) { it.copy(packId = null, phase = AreaPhase.Pending) }
                return DownloadRun.Later
            }
        }
        val file = tiles.packFile(id)
        if (!part.renameTo(file) || runCatching { PMTilesReader(file).close() }.isFailure) {
            tiles.delete(id)
            return failed(area, refreshing)
        }
        val old = store.area(area.id)?.packId?.takeIf { it != id }
        if (store.area(area.id) == null) {
            tiles.delete(id)
            return DownloadRun.Done
        }
        store.edit(area.id) {
            it.copy(phase = AreaPhase.Ready, packId = id, progress = 1f, bytes = bytes, version = ready.version, downloadedAtMs = clock())
        }
        old?.let(tiles::delete)
        tiles.use(store.areas.value)
        return DownloadRun.Done
    }

    private fun evictFor(keep: String, incoming: Long) {
        val ready = store.areas.value.filter { it.phase == AreaPhase.Ready }
        val drop = packsToEvict(ready.map { StoredPack(it.id, it.bytes, it.usedAtMs) }, incoming, OFFLINE_CAP_BYTES, keep).toSet()
        if (drop.isEmpty()) return
        store.areas.value.filter { it.id in drop }.forEach { area -> area.packId?.let(tiles::delete) }
        store.update { list -> list.filterNot { it.id in drop } }
        tiles.use(store.areas.value)
    }

    private fun failed(area: OfflineArea, refreshing: Boolean): DownloadRun {
        if (!refreshing) store.edit(area.id) { it.copy(phase = AreaPhase.Failed) }
        else store.edit(area.id) { it.copy(downloadedAtMs = clock()) }
        return DownloadRun.Done
    }

    private suspend fun later(afterMs: Long): DownloadRun {
        if (afterMs in 1..MAX_WAIT_MS) {
            delay(afterMs)
            return DownloadRun.Done
        }
        return DownloadRun.Later
    }

    private companion object {
        const val POLL_MS = 10_000L
        const val MAX_WAIT_MS = 30_000L
    }
}
