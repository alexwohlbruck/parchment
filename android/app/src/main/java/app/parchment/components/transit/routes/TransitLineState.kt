package app.parchment.components.transit.routes

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.api.ApiException
import app.parchment.lib.transit.tripDirection
import app.parchment.services.transit.TransitRoutesService
import app.parchment.types.RouteDetail
import app.parchment.types.TripStopTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How long a linked run waits for its line to load before the page stops trying to follow it. */
private const val FOLLOW_GIVE_UP_MS = 30_000L

enum class LinePhase { Loading, Loaded, NotFound, Unavailable, Offline }

/**
 * One line page's state, as `transit-route.store.ts` holds the open line: the route, which stops' boards name which
 * lines, the chosen direction and the followed run's calls. Alerts come from the shared alerts store; vehicles are
 * 15d's. A stale answer is dropped by generation.
 */
@Stable
class TransitLineState(
    val feedId: String,
    val routeId: String,
    direction: String?,
    trip: String?,
    private val service: TransitRoutesService,
    private val scope: CoroutineScope,
    private val onLoaded: (RouteDetail) -> Unit,
) {
    var phase by mutableStateOf(LinePhase.Loading)
        private set
    var route by mutableStateOf<RouteDetail?>(null)
        private set
    var selectedDirection by mutableStateOf(direction)
        private set
    var followedTrip by mutableStateOf(trip)
        private set
    var tripCalls by mutableStateOf<List<TripStopTime>>(emptyList())
        private set
    var feedOnestopId by mutableStateOf<String?>(null)
        private set
    var runningAt by mutableStateOf<Map<String, Set<String>>>(emptyMap())
        private set
    var boardsRead by mutableStateOf<Set<String>>(emptySet())
        private set

    private var generation = 0
    private val openedAt = System.currentTimeMillis()
    private var tripJob: Job? = null

    /** `openRoute`, then the stops' service and the run being followed, turned to face its way. */
    suspend fun load(directionsOf: (RouteDetail) -> List<String>) {
        val opening = ++generation
        phase = LinePhase.Loading
        val detail = try {
            service.routeDetail(feedId, routeId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (opening == generation) phase = when { e !is ApiException -> LinePhase.Offline; e.status == 404 -> LinePhase.NotFound; else -> LinePhase.Unavailable }
            return
        }
        if (opening != generation) return
        route = detail
        phase = LinePhase.Loaded
        onLoaded(detail)
        val trip = followedTrip
        if (trip != null && System.currentTimeMillis() - openedAt < FOLLOW_GIVE_UP_MS) {
            follow(trip) { calls -> tripDirection(calls, detail.stops, directionsOf(detail)) }
        }
        loadStopService(detail, opening)
    }

    /** One request for every stop on the full list: asking only about drawn ones would narrow the next answer. */
    private suspend fun loadStopService(detail: RouteDetail, opening: Int) {
        val ids = detail.stops.map { it.stopId }
        if (ids.isEmpty()) return
        val answer = try {
            service.serviceAtStops(feedId, ids)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (opening != generation) return
        runningAt = answer.running.mapValues { it.value.toSet() }
        boardsRead = answer.running.keys
        answer.feedOnestopId?.let { feedOnestopId = it }
    }

    fun setDirection(direction: String) {
        selectedDirection = direction
    }

    /** Follows [trip], or stops following with null; [orient] picks the direction its calls run in, once. */
    fun follow(trip: String?, orient: ((List<TripStopTime>) -> String?)? = null) {
        followedTrip = trip
        tripCalls = emptyList()
        tripJob?.cancel()
        trip ?: return
        tripJob = scope.launch {
            val calls = try {
                service.tripStops(feedId, trip)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (followedTrip != trip || calls.isEmpty()) return@launch
            tripCalls = calls
            orient?.invoke(calls)?.let { selectedDirection = it }
        }
    }
}
