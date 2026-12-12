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
import app.parchment.wear.services.map.OfflineTiles
import app.parchment.wear.stores.OfflineStore
import java.util.UUID

/** Adds, removes and syncs saved areas, then leaves the fetching to [PackDownloadWorker]. */
class OfflineAreasService(
    private val context: Context,
    api: ApiClient,
    private val store: OfflineStore,
    private val tiles: OfflineTiles,
    t: Translate,
) {
    private val namer = OfflineAreaNamer(api, t)

    /** *Save this area*: the bounds named after their middle, as the phone names a new area. */
    suspend fun save(bounds: GeoBounds, variant: String, scale: Int, nowMs: Long = System.currentTimeMillis()): OfflineArea {
        val centre = Coordinates((bounds.south + bounds.north) / 2, (bounds.west + bounds.east) / 2)
        val name = namer.name(centre, store.areas.value.map { it.name }, nowMs)
        val area = OfflineArea(UUID.randomUUID().toString(), name, bounds.west, bounds.south, bounds.east, bounds.north, AreaSource.Watch, variant, scale, usedAtMs = nowMs)
        store.update { it + area }
        PackDownloadWorker.schedule(context)
        return area
    }

    fun delete(id: String) {
        store.area(id)?.packId?.let(tiles::delete)
        store.update { list -> list.filterNot { it.id == id } }
        tiles.use(store.areas.value)
    }

    /** The phone's list arrived: follow it, fetching what's new. */
    fun syncFromPhone(areas: List<WatchOfflineArea>, variant: String, scale: Int) {
        val (next, removed) = syncPhoneAreas(store.areas.value, areas, variant, scale, System.currentTimeMillis())
        if (next == store.areas.value) return
        removed.forEach { area -> area.packId?.let(tiles::delete) }
        store.update { next }
        tiles.use(next)
        PackDownloadWorker.schedule(context)
    }

    /** A pack's area was drawn on the map: it is the last to go when space runs out. */
    fun touch(ids: Collection<String>, nowMs: Long = System.currentTimeMillis()) {
        if (ids.isEmpty()) return
        store.update { list -> list.map { if (it.id in ids) it.copy(usedAtMs = nowMs) else it } }
    }
}
