package app.parchment.services.offline

import android.util.Log
import app.parchment.lib.offline.OfflineTrips
import app.parchment.lib.offline.search.PackagePlaces
import app.parchment.lib.offline.search.PlaceIndex
import app.parchment.lib.offline.search.approxMeters
import app.parchment.types.Place
import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.transit.OfflineStopBoard
import app.parchment.lib.offline.transit.Timetable
import app.parchment.types.Coordinates
import app.parchment.types.OFFLINE_PACKAGE_VERSION
import app.parchment.types.PackagePlace
import app.parchment.types.PlacesPackage
import app.parchment.types.StreetsPackage
import app.parchment.types.TimetablePackage
import app.parchment.types.TransitStopInfo
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromStream

/**
 * Search, departures and trip planning over the saved areas' packages (`offline-engine.service.ts` and its worker),
 * off the main thread. Packages load on the first query after the areas change.
 */
class OfflineEngine {
    /** [savedAt] changes whenever the area's packages are saved again, so they reload. */
    data class Region(val id: String, val savedAt: String, val places: File?, val timetable: File?, val streets: File?) {
        val key: String get() = "$id@$savedAt"
    }

    private class Loaded(val key: String, val places: List<PackagePlace>, val trips: OfflineTrips.Region)

    private val lock = Mutex()
    private var regions: List<Region> = emptyList()
    private var loaded: Map<String, Loaded> = emptyMap()
    private var synced = false
    private var index: PlaceIndex? = null

    @Volatile private var hasRegionsNow = false
    private val published = CompletableDeferred<Unit>()

    /** Whether any area answers, once the saved areas have first been published (briefly waited for at launch). */
    suspend fun hasRegions(): Boolean {
        if (!published.isCompleted) withTimeoutOrNull(PUBLISH_WAIT_MS) { published.await() }
        return hasRegionsNow
    }

    suspend fun setRegions(next: List<Region>) = lock.withLock {
        hasRegionsNow = next.isNotEmpty()
        published.complete(Unit)
        if (next.map { it.key } == regions.map { it.key }) return@withLock
        regions = next
        synced = false
        if (next.isEmpty()) {
            loaded = emptyMap()
            index = null
        }
    }

    suspend fun search(query: String, near: Coordinates?, limit: Int = 20): List<PackagePlace> = query { placeIndex().search(query, near, limit) } ?: emptyList()

    suspend fun place(id: String): PackagePlace? = query { placeIndex().byId[id] }

    /**
     * A place page from the saved areas (`seedPlaceFromOffline`): the area's row for [id], else the seed with the
     * departures of a stop within 150 m of it under the same name.
     */
    suspend fun placeFor(id: String?, seed: Place?): Place? {
        if (!hasRegions()) return null
        id?.let(PackagePlaces::rowId)?.let { place(it) }?.let { return PackagePlaces.place(it) }
        val name = seed?.name?.value ?: return null
        val center = seed.geometry?.value?.center ?: return null
        val stop = search(name, center, SAME_STOP_CANDIDATES).firstOrNull { row ->
            PackagePlaces.isTransit(row) && approxMeters(center.lng, center.lat, row.lng, row.lat) <= SAME_STOP_METRES
        } ?: return null
        return seed.copy(widgets = PackagePlaces.place(stop).widgets)
    }

    suspend fun departures(stop: OfflineStopBoard.Query, afterEpochSeconds: Long = System.currentTimeMillis() / 1000): TransitStopInfo? = query {
        loaded.values.firstNotNullOfOrNull { region ->
            region.trips.timetable?.let { tt -> OfflineStopBoard.findStop(tt, stop)?.let { OfflineStopBoard.board(tt, it, afterEpochSeconds) } }
        }
    }

    /** The planner's JSON, its instructions still unworded; null when no area covers both ends or finds no trip. */
    suspend fun plan(request: OfflineTrips.Request): JsonObject? = query {
        OfflineTrips.plan(regions.mapNotNull { loaded[it.id]?.trips }, request)?.takeIf { (it["trips"] as? JsonArray)?.isNotEmpty() == true }
    }

    private suspend fun <T> query(block: () -> T?): T? {
        if (!hasRegions()) return null
        return withContext(Dispatchers.Default) {
            lock.withLock {
                if (!sync()) return@withLock null
                runCatching(block).onFailure { Log.w(TAG, "Offline query failed", it) }.getOrNull()
            }
        }
    }

    private fun sync(): Boolean {
        if (regions.isEmpty()) return false
        if (synced) return true
        val next = regions.associate { region -> region.id to (loaded[region.id]?.takeIf { it.key == region.key } ?: load(region)) }
        val changed = next.size != loaded.size || next.any { (id, value) -> loaded[id]?.key != value.key }
        loaded = next
        if (changed) index = null
        synced = true
        return true
    }

    private fun placeIndex(): PlaceIndex = index ?: PlaceIndex(regions.mapNotNull { loaded[it.id] }.flatMap { it.places }).also { index = it }

    companion object {
        private const val TAG = "OfflineEngine"
        private const val SAME_STOP_METRES = 150.0
        private const val PUBLISH_WAIT_MS = 3_000L
        private const val SAME_STOP_CANDIDATES = 5
        private val json = Json { ignoreUnknownKeys = true }

        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        private fun <T> read(strategy: DeserializationStrategy<T>, file: File?): T? {
            if (file == null || !file.isFile) return null
            return try {
                file.inputStream().buffered().use { json.decodeFromStream(strategy, it) }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read ${file.name}", e)
                null
            }
        }

        private fun load(region: Region): Loaded {
            val places = read(PlacesPackage.serializer(), region.places)?.takeIf { it.version == OFFLINE_PACKAGE_VERSION }?.places.orEmpty()
            val graph = read(StreetsPackage.serializer(), region.streets)?.takeIf { it.version == OFFLINE_PACKAGE_VERSION }?.let(::StreetGraph)
            val timetable = read(TimetablePackage.serializer(), region.timetable)
                ?.takeIf { it.version == OFFLINE_PACKAGE_VERSION && it.trips.isNotEmpty() }?.let(::Timetable)
            val stopNodes = if (graph != null && timetable != null) OfflineTrips.stopNodes(graph, timetable) else null
            return Loaded(region.key, places, OfflineTrips.Region(region.id, graph, timetable, stopNodes))
        }
    }
}
