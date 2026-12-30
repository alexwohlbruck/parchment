package app.parchment.wear.services.offline

import android.content.Context
import app.parchment.lib.api.ApiClient
import app.parchment.lib.i18n.Translate
import app.parchment.lib.map.GeoBounds
import app.parchment.lib.watch.WatchOfflineArea
import app.parchment.services.map.OfflineAreaNamer
import app.parchment.types.Coordinates
import app.parchment.wear.lib.offline.AreaSource
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.lib.offline.syncPhoneAreas
import app.parchment.wear.services.map.RegionDownloader
import app.parchment.wear.stores.OfflineStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Adds, removes and syncs saved areas, then leaves the fetching to [PackDownloadWorker]. */
class OfflineAreasService(
    private val context: Context,
    api: ApiClient,
    private val store: OfflineStore,
    private val regions: RegionDownloader,
    private val scope: CoroutineScope,
    t: Translate,
) {
    private val namer = OfflineAreaNamer(api, t)

    /** *Save this area*: the bounds named after their middle, as the phone names a new area. */
    suspend fun save(bounds: GeoBounds, nowMs: Long = System.currentTimeMillis()): OfflineArea {
        val centre = Coordinates((bounds.south + bounds.north) / 2, (bounds.west + bounds.east) / 2)
        val name = namer.name(centre, store.areas.value.map { it.name }, nowMs)
        val area = OfflineArea(UUID.randomUUID().toString(), name, bounds.west, bounds.south, bounds.east, bounds.north, AreaSource.Watch, usedAtMs = nowMs)
        store.update { it + area }
        PackDownloadWorker.schedule(context)
        return area
    }

    fun delete(id: String) {
        store.update { list -> list.filterNot { it.id == id } }
        scope.launch { regions.delete(id) }
    }

    /** The phone's list arrived: follow it, fetching what's new. */
    fun syncFromPhone(areas: List<WatchOfflineArea>) {
        val (next, removed) = syncPhoneAreas(store.areas.value, areas, System.currentTimeMillis())
        if (next == store.areas.value) return
        store.update { next }
        scope.launch { removed.forEach { regions.delete(it.id) } }
        PackDownloadWorker.schedule(context)
    }

    /** An area was drawn on the map: it is the last to go when space runs out. */
    fun touch(ids: Collection<String>, nowMs: Long = System.currentTimeMillis()) {
        if (ids.isEmpty()) return
        store.update { list -> list.map { if (it.id in ids) it.copy(usedAtMs = nowMs) else it } }
    }
}
