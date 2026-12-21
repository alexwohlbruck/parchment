package app.parchment.wear.services.offline

import app.parchment.lib.map.StoredPack
import app.parchment.lib.map.packNeedsRefresh
import app.parchment.lib.map.packsToEvict
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.lib.offline.OFFLINE_CAP_BYTES
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.services.map.RegionDownloader
import app.parchment.wear.services.map.RegionResult
import app.parchment.wear.stores.OfflineStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How a run of [OfflineDownloads] ended. */
enum class DownloadRun { Done, Later }

/**
 * Fetches every saved area's map (31l *Downloading*) and keeps the total under the cap by dropping the oldest unused
 * areas. An area is revalidated after 60 days; the tiles it has keep drawing meanwhile.
 */
class OfflineDownloads(
    private val store: OfflineStore,
    private val regions: RegionDownloader,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val running = Mutex()

    /** Works through every area that needs fetching, one run at a time; [progress] gets the area and its percent. */
    suspend fun run(progress: (OfflineArea, Int) -> Unit = { _, _ -> }): DownloadRun = running.withLock { runAll(progress) }

    private suspend fun runAll(progress: (OfflineArea, Int) -> Unit): DownloadRun {
        while (true) {
            val next = store.areas.value.firstOrNull { it.phase == AreaPhase.Pending || it.phase == AreaPhase.Downloading }
                ?: store.areas.value.firstOrNull { it.phase == AreaPhase.Ready && packNeedsRefresh(it.downloadedAtMs, clock()) }
                ?: return DownloadRun.Done
            if (fetch(next, progress) == DownloadRun.Later) return DownloadRun.Later
        }
    }

    private suspend fun fetch(area: OfflineArea, progress: (OfflineArea, Int) -> Unit): DownloadRun {
        val refreshing = area.phase == AreaPhase.Ready
        // A pending area is new or was moved, so whatever region it had is for other bounds.
        if (area.phase == AreaPhase.Pending) regions.delete(area.id)
        if (!refreshing) store.edit(area.id) { it.copy(phase = AreaPhase.Downloading) }
        var lastPercent = -1
        val result = regions.download(area.id, area.bounds, refreshing) { fraction ->
            val percent = (fraction * 100).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                if (!refreshing) store.edit(area.id) { it.copy(progress = fraction) }
                progress(area, percent)
            }
        }
        when (result) {
            is RegionResult.Done -> {
                if (store.area(area.id) == null) {
                    regions.delete(area.id)
                    return DownloadRun.Done
                }
                store.edit(area.id) { it.copy(phase = AreaPhase.Ready, progress = 1f, bytes = result.bytes, downloadedAtMs = clock()) }
                evict(keep = area.id)
            }
            RegionResult.Later -> return DownloadRun.Later
            RegionResult.Failed -> store.edit(area.id) { if (refreshing) it.copy(downloadedAtMs = clock()) else it.copy(phase = AreaPhase.Failed) }
        }
        return DownloadRun.Done
    }

    private suspend fun evict(keep: String) {
        val ready = store.areas.value.filter { it.phase == AreaPhase.Ready }
        val drop = packsToEvict(ready.map { StoredPack(it.id, it.bytes, it.usedAtMs) }, 0, OFFLINE_CAP_BYTES, keep).toSet()
        if (drop.isEmpty()) return
        drop.forEach { regions.delete(it) }
        store.update { list -> list.filterNot { it.id in drop } }
    }
}
