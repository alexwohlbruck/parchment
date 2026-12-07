package app.parchment.stores.guidance

import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.parkAndWalk
import app.parchment.lib.guidance.parkingDestination
import app.parchment.lib.guidance.puckOrigin
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.splitAtStop
import app.parchment.services.guidance.canReroute
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject

/** What [GuidanceStops] needs from the store. */
internal interface StopsHost {
    val state: GuidanceState
    fun samplePuck(): PuckState?
    suspend fun reroute(from: Coordinates, heading: Double?, speed: Double?, to: Coordinates, mode: String): JsonObject?
    /** Guides [segments] in place of the leg's, with [continuation] left to follow once they end. */
    fun replace(segments: List<TimelineSegment>, continuation: List<TimelineSegment>?)
}

/** The web store's `addStop` and `parkAt`: joining a place to the route mid-trip. */
class GuidanceStops internal constructor(private val host: StopsHost) {
    /** Heads to [stop] first; the rest of the segment, and of the leg, follows once it's reached. */
    suspend fun addStop(stop: AddedStop): Boolean {
        val before = host.state
        val route = before.route ?: return false
        val puck = host.samplePuck() ?: return false
        val index = segmentAt(route, puck.s)?.index ?: return false
        val segment = before.segments.getOrNull(index) ?: return false
        val end = segment.geometry.lastOrNull() ?: return false
        if (!canReroute(segment.mode)) return false
        val origin = puckOrigin(puck)
        val (toStop, fromStop) = both(
            { host.reroute(origin.position, origin.heading, origin.speed, stop.location, segment.mode) },
            { host.reroute(stop.location, null, null, end, segment.mode) },
        ) ?: return false
        if (host.state.route !== route) return false
        val split = splitAtStop(before.segments, index, toStop, fromStop, stop) ?: return false
        host.replace(split.leg, split.continuation + before.continuation.orEmpty())
        return true
    }

    /** Ends the ride under way at [lot] and walks the rest of the way. */
    suspend fun parkAt(lot: AddedStop): Boolean {
        val before = host.state
        val route = before.route ?: return false
        val puck = host.samplePuck() ?: return false
        val index = segmentAt(route, puck.s)?.index ?: return false
        val target = parkingDestination(before.segments, index) ?: return false
        val origin = puckOrigin(puck)
        val (toLot, walk) = both(
            { host.reroute(origin.position, origin.heading, origin.speed, lot.location, target.vehicle.rideMode) },
            { host.reroute(lot.location, null, null, target.location, "walking") },
        ) ?: return false
        if (host.state.route !== route) return false
        host.replace(parkAndWalk(before.segments, index, toLot, walk, lot), before.continuation)
        return true
    }

    private suspend fun both(first: suspend () -> JsonObject?, second: suspend () -> JsonObject?): Pair<JsonObject, JsonObject>? = try {
        coroutineScope {
            val a = async { first() }
            val b = async { second() }
            val one = a.await() ?: return@coroutineScope null
            val two = b.await() ?: return@coroutineScope null
            one to two
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
