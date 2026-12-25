package app.parchment.stores.guidance

import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.guidance.routeAhead
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.offline.streets.LocalReroute
import app.parchment.lib.offline.streets.LocalRerouteRequest
import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.streets.StreetReroute
import app.parchment.types.Coordinates
import app.parchment.types.StreetsPackage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Points sent for a corridor; the server thins them again. */
private const val CORRIDOR_POINTS = 2_000

/** A position with no drivable street this close has left the corridor. */
const val CORRIDOR_REACH_METRES = 150.0
private const val COVER_STEP_METRES = 250.0
/** How far ahead a corridor must reach before a fresh one is fetched; the server serves 80 km. */
private const val COVER_AHEAD_METRES = 60_000.0
/** A corridor fetched for this route isn't fetched again sooner, whatever gaps it has, such as a ferry. */
private const val REFETCH_METRES = 15_000.0
private const val MAX_SKIPPED_CHECKS = 9

/** The driving graph around the route being guided (14i): fetched when a drive starts, again once the route leaves it. */
class TripCorridor(
    private val scope: CoroutineScope,
    private val fetch: suspend (List<Coordinates>) -> StreetsPackage?,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    @Volatile
    var graph: StreetGraph? = null
        private set
    private var job: Job? = null
    private var fetched: Pair<NavRoute, Double>? = null
    private var failures = 0
    private var checksToSkip = 0

    /** Fetches a corridor for [route] from [s] on, when it drives anywhere and the current one doesn't cover it. */
    fun follow(route: NavRoute, s: Double) {
        if (route.segments.none { it.mode == "driving" }) return clear()
        val last = fetched?.takeIf { it.first === route }
        if (last != null && job?.isActive == true) return
        if (graph == null && checksToSkip > 0) {
            checksToSkip--
            return
        }
        if (graph != null && (last != null && s - last.second < REFETCH_METRES || covers(route, s))) return
        job?.cancel()
        fetched = route to s
        val line = routeAhead(route, s, CORRIDOR_POINTS)
        job = scope.launch {
            try {
                val fresh = fetch(line)?.let { pkg -> withContext(worker) { StreetGraph(pkg).takeIf { it.nodeCount > 0 } } }
                if (fresh == null) return@launch retryLater()
                graph = fresh
                failures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                retryLater()
            }
        }
    }

    fun clear() {
        job?.cancel()
        job = null
        graph = null
        fetched = null
        failures = 0
        checksToSkip = 0
    }

    /** Without a corridor rerouting falls back to the server alone, so each failure waits twice as long to try again. */
    private fun retryLater() {
        failures++
        checksToSkip = minOf((1 shl minOf(failures, 5)) - 2, MAX_SKIPPED_CHECKS)
    }

    private fun covers(route: NavRoute, s: Double): Boolean {
        val graph = graph ?: return false
        val end = minOf(route.length, s + COVER_AHEAD_METRES)
        var at = s
        while (at < end) {
            if (segmentAt(route, at)?.mode == "driving" && !StreetReroute.reaches(graph, pointAt(route, at), CORRIDOR_REACH_METRES)) return false
            at += COVER_STEP_METRES
        }
        return true
    }

    suspend fun reroute(request: LocalRerouteRequest): LocalReroute? {
        val graph = graph ?: return null
        return withContext(worker) { StreetReroute.reroute(graph, request) }
    }
}
