package app.parchment.wear.services.glance

import android.content.Context
import app.parchment.lib.i18n.Translate
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.nearbyStations
import app.parchment.lib.widgets.rankDestinations
import app.parchment.types.Coordinates
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.transit.leaveByCandidates
import app.parchment.wear.lib.transit.leavePlanOf
import app.parchment.wear.lib.transit.routeBullet
import app.parchment.wear.services.directions.WatchDirectionsService
import app.parchment.wear.services.library.WatchLibraryService
import app.parchment.wear.services.location.Here
import app.parchment.wear.services.location.WatchLocation
import app.parchment.wear.services.transit.WatchTransitService
import app.parchment.wear.stores.GlanceStore
import app.parchment.wear.stores.GlanceTime
import app.parchment.wear.stores.WatchStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Fills [GlanceStore] for the tiles and complications from the watch's own session: departures, Leave by and the time home. */
class GlanceRefresh(
    private val context: Context,
    private val store: WatchStore,
    private val glance: GlanceStore,
    private val location: WatchLocation,
    private val transit: WatchTransitService,
    private val directions: WatchDirectionsService,
    private val library: WatchLibraryService,
    private val t: Translate,
) {
    private val mutex = Mutex()

    suspend fun refresh(nowMs: Long = System.currentTimeMillis()) = mutex.withLock {
        library.refresh(maxAgeMs = WatchLibraryService.GLANCE_MAX_AGE_MS)
        val here = location.current()
        val at = here?.let { Coordinates(it.lat, it.lng) }
        val nearby = at?.let { point ->
            attempt { transit.boards(point, WatchTransitService.NEARBY_RADIUS_M, nowMs) }?.let { boards ->
                val index = transit.bullets(point)
                NearbyCache(nowMs, nearbyStations(boards, point, nowMs, t("place.transit.unknownDirection"), runs = 3) { route, at -> routeBullet(route, at, t, index) })
            }
        }
        val leaveBy = here?.let { leaveBy(it, nowMs) }
        val home = store.context.value?.frequents?.let { all -> all.firstOrNull { it.kind == "home" } ?: all.firstOrNull() }
        val homeTime = if (here != null && home != null) {
            val mode = TravelMode.of(store.context.value?.lastModes?.get(home.id)) ?: TravelMode.Driving
            attempt { directions.estimate(here, Here(home.lat, home.lng), mode) }?.let { home.id to GlanceTime(it, mode.id, nowMs) }
        } else null
        glance.update { data ->
            data.copy(
                nearby = nearby ?: data.nearby,
                leaveBy = leaveBy ?: data.leaveBy,
                times = homeTime?.let { data.times + it } ?: data.times,
            )
        }
        GlanceSurfaces.updateAll(context)
    }

    /** 23i's Leave by on the watch: the likeliest destination now, planned by transit unless trip memory says otherwise. */
    private suspend fun leaveBy(here: Here, nowMs: Long): LeaveByCache? {
        val watchContext = store.context.value ?: return null
        val (frequents, trips) = leaveByCandidates(watchContext)
        val ranked = rankDestinations(nowMs, Coordinates(here.lat, here.lng), frequents, trips = trips)
        val shown = ranked.firstOrNull() ?: return LeaveByCache(nowMs, ranked, mode = TravelMode.Transit.id)
        val mode = TravelMode.of(watchContext.lastModes[shown.id]) ?: TravelMode.Transit
        val plan = attempt { directions.plan(here, Here(shown.lat, shown.lng), shown.name, mode) }
        return LeaveByCache(nowMs, ranked, shown.id, mode.id, listOfNotNull(plan?.let { leavePlanOf(it, mode.id) }))
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
