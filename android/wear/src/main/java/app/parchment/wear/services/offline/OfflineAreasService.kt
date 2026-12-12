package app.parchment.wear.services.offline

import android.content.Context
import app.parchment.lib.api.ApiClient
import app.parchment.lib.i18n.Translate
import app.parchment.lib.map.GeoBounds
import app.parchment.lib.watch.WatchOfflineArea
import app.parchment.wear.lib.offline.AreaSource
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.lib.offline.syncPhoneAreas
import app.parchment.wear.services.map.OfflineTiles
import app.parchment.wear.stores.OfflineStore
import java.util.UUID
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** Adds, removes and syncs saved areas, then leaves the fetching to [PackDownloadWorker]. */
class OfflineAreasService(
    private val context: Context,
    private val api: ApiClient,
    private val store: OfflineStore,
    private val tiles: OfflineTiles,
    private val t: Translate,
) {
    /** *Save this area*: the bounds named after their middle, as the phone names a new area. */
    suspend fun save(bounds: GeoBounds, variant: String, scale: Int, nowMs: Long = System.currentTimeMillis()): OfflineArea {
        val name = withTimeoutOrNull(NAME_TIMEOUT_MS) { placeName((bounds.south + bounds.north) / 2, (bounds.west + bounds.east) / 2) }
            ?: t("offlineMaps.new.defaultName")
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

    @Serializable private data class Reverse(val results: List<ReversePlace> = emptyList())
    @Serializable private data class ReversePlace(val address: ReverseAddress? = null)
    @Serializable private data class ReverseAddress(val value: ReverseParts? = null)
    @Serializable private data class ReverseParts(val locality: String? = null, val neighborhood: String? = null, val region: String? = null)

    private suspend fun placeName(lat: Double, lng: Double): String? = runCatching {
        val address = api.get<Reverse>("/geocoding/reverse?lat=$lat&lng=$lng&limit=1").results.firstOrNull()?.address?.value
        listOf(address?.locality, address?.neighborhood, address?.region).firstOrNull { !it.isNullOrBlank() }
    }.getOrNull()

    private companion object {
        const val NAME_TIMEOUT_MS = 4_000L
    }
}
