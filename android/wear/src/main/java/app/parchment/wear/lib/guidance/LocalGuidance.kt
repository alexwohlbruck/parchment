package app.parchment.wear.lib.guidance

import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.guidance.lanesAhead
import app.parchment.lib.watch.toWatch
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.guidance.LiveChip
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.MatchWindow
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.ProgressSummary
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.TransitSegmentInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.rideRemainingSeconds
import app.parchment.lib.guidance.stageNotice
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.guidance.distanceChip
import app.parchment.lib.guidance.stageChip
import app.parchment.lib.guidance.matchToRoute
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchHandoff
import app.parchment.lib.watch.WatchLine
import app.parchment.lib.watch.WatchTransit
import app.parchment.lib.watch.watchStageId
import app.parchment.types.Coordinates

enum class BatteryLevel { Normal, Low, Critical }

/** Below 20 % the watch saves battery; below 10 % it hands guidance to a phone in reach (31k *Battery*). */
fun batteryLevel(percent: Int?): BatteryLevel = when {
    percent == null -> BatteryLevel.Normal
    percent < 10 -> BatteryLevel.Critical
    percent < 20 -> BatteryLevel.Low
    else -> BatteryLevel.Normal
}

/** The slowest fix rate a mode allows: walking every 2 s (4 s on low battery), anything faster every second. */
fun minFixIntervalMs(mode: String, battery: BatteryLevel): Long = when (canonicalMode(mode)) {
    "walking" -> if (battery == BatteryLevel.Normal) 2_000L else 4_000L
    else -> 1_000L
}

/** The watch speaker in a quiet street is rarely wanted, so voice is on only with headphones. */
fun defaultVoice(headphones: Boolean): VoiceMode = if (headphones) VoiceMode.all else VoiceMode.taps

/** Low battery drops voice to taps; silence stays silence. */
fun effectiveVoice(chosen: VoiceMode, battery: BatteryLevel): VoiceMode =
    if (battery != BatteryLevel.Normal && chosen == VoiceMode.all) VoiceMode.taps else chosen

/** *Guide on* and *Continue on this watch* default to the watch on foot and by bike; in a car or on transit, the phone. */
fun watchGuidesByDefault(mode: String): Boolean = canonicalMode(mode) in setOf("walking", "cycling")

/** The phone has been out of reach this long while it guided: the watch takes over. */
const val TAKE_OVER_AFTER_MS = 30_000L

fun takeOverDue(awaySinceMs: Long?, nowMs: Long, continueOnWatch: Boolean, holdsRoute: Boolean): Boolean =
    continueOnWatch && holdsRoute && awaySinceMs != null && nowMs - awaySinceMs >= TAKE_OVER_AFTER_MS

/** Where the route is from an off-route fix: the bearing to its nearest point ahead, and how far. */
data class BackToRoute(val bearingDeg: Double, val distanceMeters: Double)

private const val BEHIND_METERS = 50.0

fun backToRoute(route: NavRoute, position: Coordinates, progress: Double): BackToRoute? {
    val match = matchToRoute(route, position, MatchWindow(progress - BEHIND_METERS, route.length)) ?: return null
    return BackToRoute(bearingDeg(position, match.point), match.offset)
}

/** What the watch's own session knows at a tick, for [localGuidanceState]. */
data class LocalTick(
    val route: NavRoute,
    val puck: PuckState?,
    val summary: ProgressSummary?,
    val destinationName: String?,
    val voice: VoiceMode,
    val rerouting: Boolean,
    val arrived: Boolean,
    val cue: WatchCue?,
    val metric: Boolean,
    val nowMs: Long,
    val stage: TransitStage? = null,
    val ride: TransitSegmentInput? = null,
    val bar: LiveProgress? = null,
    val lanePlans: Map<Int, LanePlan> = emptyMap(),
    val handoff: WatchHandoff? = null,
    /** Each segment's planned seconds, for the arrival after a ride. */
    val durations: List<Double> = emptyList(),
    /** Metres of the trip a reroute left behind the route's start. */
    val travelled: Double = 0.0,
)

/** The watch's own guidance in 31c's shape, worded by the same formatters as the phone's banner, so the screens don't change. */
fun localGuidanceState(tick: LocalTick, t: Translate, clock: (Long) -> String): WatchGuidanceState {
    val puck = tick.puck
    val summary = tick.summary
    val next = summary?.next
    val road = next?.let { bannerRoad(it.instruction, it.kind, tick.destinationName, t) }
    val then = summary?.then
    val distance = summary?.distanceToNext?.takeIf { next != null }?.let { bannerDistance(it, tick.metric) }
    val unit = distance?.let { t("guidance.units.${it.unit.id}") }
    val distanceText = distance?.let { "${it.value} $unit" }
    val stage = tick.stage
    val remaining = stage?.let { rideRemainingSeconds(it, tick.ride?.endMs, tick.durations, tick.nowMs.toDouble()) } ?: summary?.remainingSeconds
    val notice = stage?.let { stageNotice(it, tick.ride?.lineName, tick.nowMs.toDouble(), t) }
    return WatchGuidanceState(
        active = !tick.arrived,
        mode = puck?.let { travelModeAt(tick.route, it.s) } ?: tick.route.segments.firstOrNull()?.mode ?: "walking",
        destinationName = tick.destinationName,
        headline = notice?.first ?: tick.handoff?.text ?: road ?: if (puck == null) t("guidance.waitingForLocation") else tick.destinationName.orEmpty(),
        road = notice?.second ?: road,
        distanceText = distanceText,
        distanceMeters = summary?.distanceToNext,
        maneuverIcon = next?.kind?.id,
        exit = next?.instruction?.exitNumber?.takeIf { next.kind == ManeuverKind.Roundabout },
        lanes = puck?.let { lanesAhead(tick.lanePlans, next, summary?.distanceToNext, it.speed) }?.toWatch(),
        nextHeadline = then?.let { bannerRoad(it.instruction, it.kind, tick.destinationName, t) },
        nextManeuverIcon = then?.kind?.id,
        arrivalTime = remaining?.let { t("guidance.background.eta", mapOf("time" to clock(tick.nowMs + (it * 1000).toLong()))) },
        arrivesAt = remaining?.let { tick.nowMs + (it * 1000).toLong() },
        remainingText = remaining?.let { formatDurationLong(it, t("directions.duration.hoursLong"), t("directions.duration.minutes")) },
        progress = puck?.let { tripPercent(tick.travelled, it.s, tick.route.length) },
        transit = stage?.let { localTransit(it, tick.ride) },
        handoff = tick.handoff,
        bar = tick.bar,
        chip = if (stage != null) (stageChip(stage, t) as? LiveChip.Text)?.text else distance?.let { distanceChip(it.value, unit!!) },
        muted = tick.voice == VoiceMode.off,
        offRoute = puck != null && !puck.snapped,
        rerouting = tick.rerouting,
        arrived = tick.arrived,
        cue = tick.cue,
        sentAt = tick.nowMs,
    )
}

/** How far along the whole trip, in percent: what a reroute left behind counts as travelled. */
fun tripPercent(travelled: Double, along: Double, length: Double): Int? {
    val total = travelled + length
    if (total <= 0) return null
    return (((travelled + along) / total) * 100).toInt().coerceIn(0, 100)
}

/** 31c's transit stage, from the watch's own: the countdown runs to the boarding run's departure. */
fun localTransit(stage: TransitStage, ride: TransitSegmentInput?): WatchTransit = WatchTransit(
    stage = watchStageId(stage),
    line = ride?.lineName?.let { WatchLine(it, ride.lineColor, ride.lineTextColor, ride.routeType) },
    departureAt = (stage as? TransitStage.Boarding)?.departureMs?.toLong(),
    stopsLeft = (stage as? TransitStage.Riding)?.stopsLeft,
    boardStop = (stage as? TransitStage.Boarding)?.stop,
    alightStop = (stage as? TransitStage.Riding)?.alight,
)

/** The steps list while guiding: from the next maneuver on, or every step when the phone guides and the watch can't tell. */
fun <T> remainingSteps(steps: List<T>, stepIndex: Int?): List<T> =
    if (stepIndex == null) steps else steps.drop(stepIndex + 1).ifEmpty { steps.takeLast(1) }
