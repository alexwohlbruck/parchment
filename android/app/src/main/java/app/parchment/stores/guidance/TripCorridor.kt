package app.parchment.stores.guidance

import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.pointAt
import app.parchment.lib.guidance.routeAhead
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

/** A position with no driving node this close has left the corridor. */
const val CORRIDOR_REACH_METRES = 150.0
private const val COVER_STEP_METRES = 250.0
/** How far ahead a corridor must reach before a fresh one is fetched; the server serves 80 km. */
private const val COVER_AHEAD_METRES = 60_000.0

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

    /** Fetches a corridor for [route] from [s] on, when it drives anywhere and the current one doesn't cover it. */
    fun follow(route: NavRoute, s: Double) {
        if (route.segments.none { it.mode == "driving" }) return clear()
        if (covers(route, s)) return
        job?.cancel()
        val line = routeAhead(route, s, CORRIDOR_POINTS)
        job = scope.launch {
            try {
                val pkg = fetch(line) ?: return@launch
                graph = withContext(worker) { StreetGraph(pkg).takeIf { it.nodeCount > 0 } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No corridor: rerouting falls back to the server alone.
            }
        }
    }

    fun clear() {
        job?.cancel()
        job = null
        graph = null
    }

    fun covers(position: Coordinates): Boolean =
        graph?.nodesNear(position.lng, position.lat, CORRIDOR_REACH_METRES)?.isNotEmpty() == true

    private fun covers(route: NavRoute, s: Double): Boolean {
        if (graph == null) return false
        val end = minOf(route.length, s + COVER_AHEAD_METRES)
        var at = s
        while (at < end) {
            if (!covers(pointAt(route, at))) return false
            at += COVER_STEP_METRES
        }
        return covers(pointAt(route, end))
    }

    fun reroute(request: LocalRerouteRequest): LocalReroute? {
        val graph = graph ?: return null
        if (!covers(request.position)) return null
        return StreetReroute.reroute(graph, request)
    }
}
