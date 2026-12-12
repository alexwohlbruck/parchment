package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.geo.distanceToLine
import app.parchment.types.Coordinates

// The web's lib/guidance/start-eligibility.ts: whether a trip can be navigated from where the traveller is, or only
// previewed. Any part of the route counts, not just its start: joining a route midway is fine.

enum class StartEligibility(val id: String) { Navigate("navigate"), Preview("preview"), Unknown("unknown") }

/** [accuracy] is metres, 1σ; [at] the epoch ms the fix was taken. */
data class PositionFix(val position: Coordinates, val accuracy: Double, val at: Long = 0)

data class RouteSegment(val mode: String, val geometry: List<Coordinates> = emptyList())

val START_CORRIDOR_METERS = mapOf("walking" to 75.0, "cycling" to 100.0, "driving" to 150.0, "transit" to 150.0)

/** Poor accuracy widens the corridor, but only this far. */
private const val MAX_ACCURACY_ALLOWANCE = 100.0
const val STALE_FIX_MS = 2 * 60_000L

/** Beyond this, guidance won't plan a way onto the route. */
const val JOIN_MAX_METERS = 5_000.0
private val JOINABLE_MODES = setOf("walking", "cycling", "biking", "driving")

fun corridorMeters(mode: String, accuracy: Double): Double {
    val base = START_CORRIDOR_METERS[canonicalMode(mode)] ?: START_CORRIDOR_METERS.getValue("driving")
    return base + accuracy.coerceIn(0.0, MAX_ACCURACY_ALLOWANCE)
}

data class NearestSegment(val index: Int, val distance: Double)

/** The segment passing closest to [position], and how far it is. */
fun nearestSegment(segments: List<RouteSegment>, position: Coordinates): NearestSegment? {
    var best: NearestSegment? = null
    segments.forEachIndexed { index, segment ->
        if (segment.geometry.isEmpty()) return@forEachIndexed
        val distance = distanceToLine(segment.geometry.map { listOf(it.lng, it.lat) }, position.lat, position.lng)
        if (best == null || distance < best!!.distance) best = NearestSegment(index, distance)
    }
    return best
}

/** Within the corridor of any segment, each sized for its own mode. */
private fun withinCorridor(segments: List<RouteSegment>, fix: PositionFix): Boolean = segments.any { segment ->
    val near = nearestSegment(listOf(segment), fix.position)
    near != null && near.distance <= corridorMeters(segment.mode, fix.accuracy)
}

fun startEligibility(segments: List<RouteSegment>, fix: PositionFix?, nowMs: Long): StartEligibility {
    if (fix == null || nowMs - fix.at > STALE_FIX_MS) return StartEligibility.Unknown
    if (segments.none { it.geometry.isNotEmpty() }) return StartEligibility.Unknown
    return if (withinCorridor(segments, fix)) StartEligibility.Navigate else StartEligibility.Preview
}

/** What guidance does with a first fix: follow, plan a way onto the route, or wait. */
sealed interface JoinPlan {
    data object OnRoute : JoinPlan

    data class Join(val segmentIndex: Int) : JoinPlan

    data class Away(val distance: Double) : JoinPlan
}

fun joinPlan(segments: List<RouteSegment>, fix: PositionFix): JoinPlan {
    if (withinCorridor(segments, fix)) return JoinPlan.OnRoute
    val near = nearestSegment(segments, fix.position) ?: return JoinPlan.OnRoute
    val joinable = segments[near.index].mode in JOINABLE_MODES && near.distance <= JOIN_MAX_METERS
    return if (joinable) JoinPlan.Join(near.index) else JoinPlan.Away(near.distance)
}
