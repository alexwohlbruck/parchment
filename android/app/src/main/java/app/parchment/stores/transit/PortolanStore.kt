package app.parchment.stores.transit

import app.parchment.lib.transit.PortolanBullet
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.lib.transit.RouteIndex
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.StopIndex
import app.parchment.lib.transit.bulletFor
import app.parchment.lib.transit.boardingPoint
import app.parchment.lib.transit.feedsAt
import app.parchment.lib.transit.osmForStop
import app.parchment.lib.transit.withCuratedLineColors
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.transit.PortolanService
import app.parchment.types.Coordinates
import app.parchment.types.TransitRoute
import app.parchment.types.TripOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The state behind `portolan-bullets.service.ts` and `portolan-stops.service.ts`: the pyramid index, fetched once,
 * and each feed's route and stop indexes, fetched once per feed, in memory only. [version] moves when an index lands,
 * so a bullet drawn in the feed's own colours redraws in its curated ones. Everything resets on a server change and
 * on sign-out. Runs on the main thread, as the container's scope does.
 */
class PortolanStore(private val scope: CoroutineScope, private val service: PortolanService, server: Flow<String>) : AccountScoped {
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private var regions: List<PortolanIndexEntry> = emptyList()
    private var regionsLoad: Deferred<Unit>? = null
    private val routeIndexes = mutableMapOf<String, RouteIndex?>()
    private val stopIndexes = mutableMapOf<String, StopIndex?>()
    private val pending = mutableMapOf<String, Deferred<Unit>>()
    private var generation = 0

    init {
        scope.launch { server.distinctUntilChanged().drop(1).collect { reset() } }
    }

    override suspend fun open(account: AccountSession) {}

    override fun close() = reset()

    fun feedsAt(point: Coordinates): List<String> = feedsAt(regions, point.lat, point.lng)

    /** Loads what lettering bullets at [point] needs. Safe to call on every appearance. */
    suspend fun ensureBulletsAt(point: Coordinates?) = ensureAt(point, Kind.Routes)

    /** Loads what resolving stops near [point] needs. */
    suspend fun ensureStopIndexAt(point: Coordinates?) = ensureAt(point, Kind.Stops)

    /** The curated bullet for a route seen from [at], or null for the feed's own name and colours. */
    fun bullet(routeId: String, at: Coordinates?, type: RouteTypeValue? = null, names: List<String?> = emptyList()): PortolanBullet? =
        bulletFor(routeId, at?.let(::feedsAt) ?: routeIndexes.keys.toList(), routeIndexes, type, names)

    fun bullet(route: TransitRoute, at: Coordinates?): PortolanBullet? =
        bullet(route.id, at, route.type?.let(RouteTypeValue::Gtfs), listOf(route.shortName, route.longName))

    /** The OSM object a GTFS stop is, as `node/123`. */
    fun osmForStop(feedOnestopId: String?, stopId: String?, at: Coordinates?): String? =
        osmForStop(feedOnestopId, stopId, at?.let(::feedsAt) ?: stopIndexes.keys.toList(), stopIndexes)

    /** `withCuratedTripColors`: trips with their lines in the map's colours, once the indexes covering them load. */
    suspend fun withCuratedTripColors(trips: List<TripOption>): List<TripOption> {
        coroutineScope { trips.flatMap { it.segments }.mapNotNull(::boardingPoint).distinct().map { async { ensureBulletsAt(it) } }.awaitAll() }
        return trips.map { trip -> withCuratedLineColors(trip) { id, at, type, names -> bullet(id, at, type, names) } }
    }

    /** Test seam: install regions and indexes without fetching. */
    internal fun install(regions: List<PortolanIndexEntry>, routes: Map<String, RouteIndex?> = emptyMap(), stops: Map<String, StopIndex?> = emptyMap()) {
        this.regions = regions
        regionsLoad = scope.async {}
        routeIndexes.putAll(routes)
        stopIndexes.putAll(stops)
        _version.value++
    }

    private enum class Kind { Routes, Stops }

    private suspend fun ensureAt(point: Coordinates?, kind: Kind) {
        point ?: return
        hydrateRegions()
        coroutineScope { feedsAt(point).map { feed -> async { ensure(feed, kind) } }.awaitAll() }
    }

    private suspend fun hydrateRegions() {
        val load = regionsLoad ?: run {
            val opening = generation
            scope.async {
                val list = service.regions()
                if (generation == opening) {
                    regions = list
                    _version.value++
                }
            }.also { regionsLoad = it }
        }
        load.await()
    }

    private suspend fun ensure(feed: String, kind: Kind) {
        val key = "$kind:$feed"
        pending[key]?.let { return it.await() }
        val loaded = if (kind == Kind.Routes) routeIndexes else stopIndexes
        if (feed in loaded) return
        val opening = generation
        val load = scope.async {
            when (kind) {
                Kind.Routes -> service.routeIndex(feed).let { if (generation == opening) routeIndexes[feed] = it }
                Kind.Stops -> service.stopIndex(feed).let { if (generation == opening) stopIndexes[feed] = it }
            }
            if (generation == opening) {
                pending.remove(key)
                _version.value++
            }
        }
        pending[key] = load
        load.await()
    }

    private fun reset() {
        generation++
        regionsLoad = null
        pending.clear()
        regions = emptyList()
        routeIndexes.clear()
        stopIndexes.clear()
        _version.value++
    }
}
