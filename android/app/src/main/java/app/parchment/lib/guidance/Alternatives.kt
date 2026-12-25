package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.types.Coordinates
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/guidance/alternatives.ts: whether another way to finish the segment is worth offering mid-trip.

/** The server's lib/directions/route-metrics.ts `RouteMetrics`. */
data class RouteMetrics(
    val duration: Double,
    val distance: Double,
    val turns: Int,
    val protectedShare: Double,
    val majorRoadShare: Double,
    val crossings: Int,
    val via: String? = null,
)

/** [overlap] is the share of the candidate that runs along the route being followed. */
data class AlternativeCandidate<T>(val route: T, val metrics: RouteMetrics, val overlap: Double)

enum class OfferReason(val id: String) { Faster("faster"), Protected("protected"), Quieter("quieter") }

/** [saved] is seconds saved; negative when the gain is not time. */
data class AlternativeOffer<T>(val route: T, val reason: OfferReason, val saved: Double, val via: String?)

/** What an offer gains, as the phone's card and the car's alert headline it. */
fun offerHeadline(reason: OfferReason, saved: Double, t: Translate): String = when (reason) {
    OfferReason.Faster -> t("guidance.alternatives.faster", mapOf("duration" to formatDurationCompact(saved)))
    else -> t("guidance.alternatives.${reason.id}")
}

private const val ON_ROUTE_METERS = 25.0
private const val SAMPLE_METERS = 40.0

/** A candidate this much along the current route is the current route. */
private const val SAME_ROUTE = 0.7
private const val MIN_SAVING_SEC = 120.0
private const val MIN_SAVING_SHARE = 0.1
private const val MAX_PENALTY_SEC = 60.0
private const val PROTECTED_GAIN = 0.2
private const val MAJOR_ROAD_CUT = 0.2
private const val CROSSINGS_CUT = 0.8

const val ALTERNATIVES_CHECK_INTERVAL_MS = 120_000L
private const val MIN_REMAINING_SEC = 600.0
private const val MIN_TO_MANEUVER_SEC = 70.0

/** Check only on a long stretch with no turn coming up. */
fun shouldCheckAlternatives(remainingSec: Double, toManeuverSec: Double): Boolean =
    remainingSec > MIN_REMAINING_SEC && toManeuverSec > MIN_TO_MANEUVER_SEC

fun overlapShare(geometry: List<Coordinates>, route: NavRoute, fromS: Double): Double {
    val samples = mutableListOf<Coordinates>()
    var since = Double.POSITIVE_INFINITY
    geometry.forEachIndexed { i, p ->
        if (i > 0) since += distanceMeters(geometry[i - 1], p)
        if (since >= SAMPLE_METERS) {
            samples += p
            since = 0.0
        }
    }
    if (samples.isEmpty()) return 0.0
    val near = samples.count { distanceMeters(it, pointAt(route, distanceAlong(route, it, fromS))) <= ON_ROUTE_METERS }
    return near.toDouble() / samples.size
}

/** The candidate that is the route already being followed, if one is. */
fun <T> currentCandidate(candidates: List<AlternativeCandidate<T>>): AlternativeCandidate<T>? =
    candidates.maxByOrNull { it.overlap }?.takeIf { it.overlap >= SAME_ROUTE }

/** The best candidate that beats the current route by enough to interrupt for. */
fun <T> chooseOffer(candidates: List<AlternativeCandidate<T>>, mode: String, remainingSec: Double): AlternativeOffer<T>? {
    val current = currentCandidate(candidates)
    val baseline = current?.metrics
    val baselineDuration = baseline?.duration ?: remainingSec
    return candidates.filter { it !== current }.mapNotNull { c ->
        val saved = baselineDuration - c.metrics.duration
        val offer = { reason: OfferReason -> AlternativeOffer(c.route, reason, saved, c.metrics.via) }
        if (saved >= max(MIN_SAVING_SEC, MIN_SAVING_SHARE * baselineDuration)) return@mapNotNull offer(OfferReason.Faster)
        if (saved < -MAX_PENALTY_SEC || baseline == null) return@mapNotNull null
        if ((mode == "cycling" || mode == "biking") && c.metrics.protectedShare >= baseline.protectedShare + PROTECTED_GAIN) {
            return@mapNotNull offer(OfferReason.Protected)
        }
        val quieter = c.metrics.majorRoadShare <= baseline.majorRoadShare - MAJOR_ROAD_CUT ||
            c.metrics.crossings < baseline.crossings * CROSSINGS_CUT
        if (mode == "walking" && quieter) offer(OfferReason.Quieter) else null
    }.maxByOrNull { it.saved }
}

/** One of `POST /directions/alternatives`' segments as a candidate against [route] from [fromS]; null without metrics. */
fun alternativeCandidate(segment: JsonObject, route: NavRoute, fromS: Double): AlternativeCandidate<JsonObject>? {
    val metrics = segment["metrics"] as? JsonObject ?: return null
    fun num(key: String) = (metrics[key] as? JsonPrimitive)?.doubleOrNull ?: 0.0
    val geometry = (segment["geometry"] as? JsonArray)?.let(::coordinates).orEmpty()
    return AlternativeCandidate(
        route = segment,
        metrics = RouteMetrics(
            duration = num("duration"),
            distance = num("distance"),
            turns = num("turns").toInt(),
            protectedShare = num("protectedShare"),
            majorRoadShare = num("majorRoadShare"),
            crossings = num("crossings").toInt(),
            via = (metrics["via"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
        ),
        overlap = overlapShare(geometry, route, fromS),
    )
}

/** How a route compares with the one followed, for the Routes panel. */
sealed interface RouteChoiceDelta {
    data object Same : RouteChoiceDelta
    data class Faster(val seconds: Double) : RouteChoiceDelta
    data class Slower(val seconds: Double) : RouteChoiceDelta
}

private const val SAME_TIME_SEC = 30.0

/** A route choice's headline beside the one followed: the current route, the same time, or how much faster or slower. */
fun routeChoiceHeadline(duration: Double, baseline: Double, current: Boolean, t: Translate): String = when {
    current -> t("guidance.alternatives.current")
    else -> when (val delta = routeChoiceDelta(duration, baseline)) {
        RouteChoiceDelta.Same -> t("guidance.alternatives.sameTime")
        is RouteChoiceDelta.Faster -> t("guidance.alternatives.faster", mapOf("duration" to formatDurationCompact(delta.seconds)))
        is RouteChoiceDelta.Slower -> t("guidance.alternatives.slower", mapOf("duration" to formatDurationCompact(delta.seconds)))
    }
}

fun routeChoiceDelta(duration: Double, baseline: Double): RouteChoiceDelta {
    val delta = duration - baseline
    return when {
        kotlin.math.abs(delta) < SAME_TIME_SEC -> RouteChoiceDelta.Same
        delta < 0 -> RouteChoiceDelta.Faster(-delta)
        else -> RouteChoiceDelta.Slower(delta)
    }
}
