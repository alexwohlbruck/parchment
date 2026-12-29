package app.parchment.stores.guidance

import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.guidance.GuidanceEngine
import app.parchment.lib.guidance.HazardWatch
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.horizonSegment
import app.parchment.lib.guidance.horizonTarget
import app.parchment.lib.guidance.navSegmentInput
import app.parchment.lib.guidance.needsHorizon
import app.parchment.lib.guidance.odometerAdvance
import app.parchment.lib.guidance.puckOrigin
import app.parchment.lib.guidance.roamDestination
import app.parchment.lib.guidance.roamProgress
import app.parchment.lib.guidance.roamSegment
import app.parchment.lib.guidance.roamTrip
import app.parchment.lib.guidance.straightSegment
import app.parchment.types.Coordinates
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Guidance with no destination: the mode, when it started and how far it has gone. */
data class Roam(val mode: FreeMode, val startedAt: Long, val travelledMeters: Double = 0.0)

data class RoamOrigin(val position: Coordinates, val heading: Double?, val speed: Double?)

/** What free roam reaches into the guidance store for. */
internal interface RoamHost {
    val state: GuidanceState
    val engine: GuidanceEngine?
    val lastFix: Fix?
    fun update(transform: (GuidanceState) -> GuidanceState)
    /** Follows [line] as the route, starting the engine on it if there's none yet. */
    fun follow(line: NavRoute)
    fun announce(announcement: Announcement, s: Double)
    suspend fun reroute(from: RoamOrigin, destination: Coordinates, mode: FreeMode): JsonObject?
    /** Guides [trip] as a route, remembering that it began as a roam in [mode]. */
    fun guide(trip: TripOption, mode: FreeMode)
}

private const val HORIZON_GAP_MS = 3_000L
private const val HORIZON_RETRY_MS = 10_000L

/**
 * The web's `guidance.store` free roam: follows a path planned a little way ahead, replanned near its end or once off it,
 * with only hazards spoken. Where to? turns it into guidance to a place.
 */
class RoamSession internal constructor(
    private val scope: CoroutineScope,
    private val host: RoamHost,
    private val now: () -> Long,
    private val rememberMode: (FreeMode) -> Unit,
) {
    private var hazards = HazardWatch()
    private var lastPosition: Coordinates? = null
    private var pending = false
    private var nextHorizonAt = 0L

    internal fun begin(mode: FreeMode) {
        rememberMode(mode)
        hazards = HazardWatch()
        lastPosition = null
        nextHorizonAt = 0L
        extend()
    }

    fun setMode(mode: FreeMode) {
        val roam = host.state.roam ?: return
        if (roam.mode == mode) return
        rememberMode(mode)
        host.update { it.copy(roam = it.roam?.copy(mode = mode)) }
        nextHorizonAt = 0L
        extend()
    }

    /** Turns the roam into guidance to [stop]; false when there's no way there. */
    suspend fun headTo(stop: AddedStop, placeId: String? = null): Boolean {
        val mode = host.state.roam?.mode ?: return false
        val from = origin() ?: return false
        val fresh = quietly { host.reroute(from, stop.location, mode) } ?: return false
        if (host.state.roam == null) return false
        val at = Instant.ofEpochMilli(now())
        host.guide(roamTrip(listOf(roamSegment(fresh, mode, at, roamDestination(stop, placeId))), mode, at), mode)
        return true
    }

    internal fun refresh() {
        val roam = host.state.roam ?: return
        val puck = host.engine?.sample(now() / 1000.0)
        if (puck?.estimated != true && needsHorizon(host.state.route, puck, roam.mode)) extend()
        val line = host.state.route ?: return
        if (puck == null) return
        val travelled = roam.travelledMeters + odometerAdvance(lastPosition, puck.position, puck.speed)
        lastPosition = puck.position
        host.update { it.copy(progress = GuidanceProgress(puck, roamProgress(line, puck), null), roam = it.roam?.copy(travelledMeters = travelled)) }
        if (puck.estimated) return
        hazards.update(line, puck)?.let { host.announce(Announcement.Hazard(it.hazard, it.distance), puck.s) }
    }

    private fun origin(): RoamOrigin? {
        host.engine?.sample(now() / 1000.0)?.let { puck ->
            val origin = puckOrigin(puck)
            return RoamOrigin(origin.position, origin.heading, origin.speed)
        }
        return host.lastFix?.let { RoamOrigin(it.position, it.heading, it.speed) }
    }

    /** Plans the path ahead toward a point straight on, or a straight line when there's no road to plan along. */
    private fun extend() {
        if (pending || now() < nextHorizonAt) return
        val mode = host.state.roam?.mode ?: return
        val from = origin() ?: return
        val heading = from.heading ?: 0.0
        pending = true
        nextHorizonAt = now() + HORIZON_GAP_MS
        scope.launch {
            val segment = try {
                host.reroute(from, horizonTarget(from.position, heading, mode), mode)
                    ?.let { horizonSegment(navSegmentInput(roamSegment(it, mode, Instant.ofEpochMilli(now()))), mode) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                nextHorizonAt = now() + HORIZON_RETRY_MS
                null
            } finally {
                pending = false
            }
            if (host.state.roam?.mode != mode || host.engine?.isLost(now() / 1000.0) == true) return@launch
            if (segment == null && host.state.route?.segments?.firstOrNull()?.mode == mode.id) return@launch
            host.follow(buildNavRoute(listOf(segment ?: straightSegment(from.position, heading, mode))))
        }
    }
}
