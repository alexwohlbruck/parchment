package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.guidance.instructions.BorderCrossing
import app.parchment.lib.guidance.instructions.borderCrossings
import app.parchment.lib.transit.BoardingTarget
import app.parchment.types.Coordinates
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// The web's lib/guidance/announcements.ts: when to speak. Each maneuver gets up to three prompts whose lead distances
// grow with speed, so a highway exit is announced a mile out and a footpath turn a few steps before it.

enum class AnnouncementPhase(val id: String) { Prepare("prepare"), Approach("approach"), Now("now"), Continue("continue") }

sealed interface Announcement {
    data class Maneuver(
        val phase: AnnouncementPhase,
        val step: NavStep,
        val distance: Double,
        val then: NavStep? = null,
        /** A crosswalk on the road being turned onto. */
        val pedestrians: Boolean = false,
    ) : Announcement

    data class Arrive(val distance: Double, val side: RoadSide?) : Announcement

    data class Arrived(val side: RoadSide?) : Announcement

    data class Start(val heading: Cardinal, val road: String?, val step: NavStep?, val then: NavStep? = null) : Announcement

    data object Reroute : Announcement

    data class TurnAround(val heading: Cardinal, val road: String?) : Announcement

    data class Handoff(val handoff: app.parchment.lib.guidance.Handoff) : Announcement

    data class Hazard(val hazard: NavHazard, val distance: Double) : Announcement

    /** A step inside a station, read as its card words it. */
    data class StationStep(val text: String) : Announcement

    data class Transit(
        val event: TransitEvent,
        val line: String,
        val headsign: String? = null,
        val direction: String? = null,
        val stop: String,
        val boarding: BoardingCue? = null,
    ) : Announcement

    /** [vehicle] names the mode, as in "Which train are you on?". */
    data class VehicleQuestion(val vehicle: String) : Announcement

    /** Entering another country or state: "Welcome to Canada". */
    data class Border(val region: String) : Announcement

    data class DockSwitch(val station: String) : Announcement

    /** Turn prompts, station steps and border welcomes are guidance; everything else is an alert, spoken in "alerts only" too. */
    val isAlert: Boolean get() = this !is Maneuver && this !is StationStep && this !is Border
}

/** Where to stand for the ride being waited for, and the time to walk there first. */
data class BoardingCue(val section: String, val target: BoardingTarget?, val waitSeconds: Double?)

data class LeadDistances(
    /** Null on foot, where a turn a couple of minutes off isn't worth mentioning. */
    val prepare: Double?,
    val approach: Double,
    val now: Double,
)

private const val PREPARE_SEC = 115.0
private const val APPROACH_SEC = 22.0
private const val MIN_NOW_METERS = 12.0
private const val CONTINUE_OVER_METERS = 2000.0
/** On foot a long block or two already earns a "continue for N blocks". */
private const val WALK_CONTINUE_OVER_METERS = 400.0
/** Early prompts wait this long after the previous maneuver, so they don't talk over it. */
private const val MIN_GAP_SEC = 8.0
/** A border passed further back than this goes unwelcomed, as after a reroute. */
private const val BORDER_WINDOW_METERS = 300.0

fun leadDistances(mode: String, speed: Double): LeadDistances {
    val v = max(modeProfile(mode).baseSpeed, speed)
    return LeadDistances(
        prepare = if (mode == "walking") null else v * PREPARE_SEC,
        approach = v * APPROACH_SEC,
        now = max(MIN_NOW_METERS, v * min(sqrt(3.6 * v), 8.0)),
    )
}

/** Which side of the road the destination is on, from the route's last bearing. */
fun destinationSide(route: NavRoute, destination: Coordinates?): RoadSide? {
    if (destination == null || route.points.size < 2) return null
    val end = pointAt(route, route.length)
    val offset = angleDelta(bearingAt(route, route.length), bearingDeg(end, destination))
    if (abs(offset) < 20 || abs(offset) > 160) return null
    return if (offset > 0) RoadSide.Right else RoadSide.Left
}

/** Seconds an announcement takes to say, given the seconds available when known. */
typealias SpeechSeconds = (announcement: Announcement, availableSeconds: Double?) -> Double

/** Names a country from its alpha-3 code. */
typealias RegionName = (country: String) -> String?

/** Without [regionName], borders, state ones too, pass unannounced. */
class Announcer(
    route: NavRoute,
    private val destination: Coordinates?,
    private val speechSeconds: SpeechSeconds = { _, _ -> 4.0 },
    private val regionName: RegionName? = null,
) {
    var route: NavRoute = route
        private set
    private val fired = mutableSetOf<String>()
    private var lastStepIndex = -1
    private var speechUntil = 0.0
    private var borders: List<BorderCrossing> = if (regionName != null) borderCrossings(route) else emptyList()

    fun setRoute(route: NavRoute) {
        this.route = route
        borders = if (regionName != null) borderCrossings(route) else emptyList()
        fired.clear()
        lastStepIndex = -1
        speechUntil = 0.0
    }

    private fun once(key: String): Boolean = fired.add(key)

    /** The opening instruction, said straight away and once per route. */
    fun start(): Announcement? {
        if (route.points.size < 2 || !once("start")) return null
        val step = route.steps.firstOrNull { it.startDistance <= MIN_NOW_METERS }
        route.steps.getOrNull(1)?.let { fired.add("continue:${it.index}") }
        val initial = Announcement.Start(
            heading = cardinal(bearingAt(route, 0.0)),
            road = step?.let { (roadPastTurn(route, it) as? RoadLabel.Named)?.name },
            step = step,
        )
        return combine(initial, 0.0, modeProfile(travelModeAt(route, 0.0)).baseSpeed)
    }

    private fun cover(step: NavStep) {
        for (phase in AnnouncementPhase.entries) fired.add("${phase.id}:${step.index}")
    }

    /** Chains a following maneuver that comes up before this prompt could finish, and holds early prompts until it has. */
    private fun combine(announcement: Announcement, s: Double, speed: Double): Announcement {
        val (own, early) = when (announcement) {
            is Announcement.Start -> announcement.step to false
            is Announcement.Maneuver -> announcement.step to (announcement.phase != AnnouncementPhase.Now)
            else -> return announcement
        }
        val mode = travelModeAt(route, s)
        val v = if (speed > 0.5) speed else modeProfile(mode).baseSpeed
        val next = route.steps.getOrNull((own?.index ?: 0) + 1)
        val deadline = if (early) own else next
        val seconds = speechSeconds(announcement, deadline?.let { (it.startDistance - s) / v }) + 2
        var result = announcement
        if (!early && next != null && next.kind != ManeuverKind.Arrive && next.segmentIndex == own?.segmentIndex &&
            next.startDistance - s - leadDistances(mode, v).now <= v * seconds
        ) {
            result = when (announcement) {
                is Announcement.Start -> announcement.copy(then = next)
                is Announcement.Maneuver -> announcement.copy(then = next)
                else -> announcement
            }
            cover(next)
        }
        speechUntil = s + v * (speechSeconds(result, null) + 2)
        return result
    }

    /** Prompts due at this puck position, in speaking order. */
    fun update(puck: PuckState): List<Announcement> = maneuvers(puck) + listOfNotNull(border(puck), hazard(puck))

    private fun border(puck: PuckState): Announcement? {
        val border = borders.firstOrNull { puck.s >= it.s && puck.s - it.s <= BORDER_WINDOW_METERS } ?: return null
        val region = when (border) {
            is BorderCrossing.State -> border.name
            is BorderCrossing.Country -> regionName?.invoke(border.code)
        } ?: return null
        return if (once("border:${border.s.roundToInt()}")) Announcement.Border(region) else null
    }

    private fun hazard(puck: PuckState): Announcement? {
        val ahead = upcomingHazard(route, puck.s, puck.speed) ?: return null
        if (!once("hazard:${ahead.hazard.kind}:${ahead.hazard.startDistance.roundToInt()}")) return null
        return Announcement.Hazard(ahead.hazard, ahead.distance)
    }

    private fun maneuvers(puck: PuckState): List<Announcement> {
        val due = mutableListOf<Announcement>()
        val mode = travelModeAt(route, puck.s)
        val lead = leadDistances(mode, puck.speed)
        val side = destinationSide(route, destination)

        if (route.length - puck.s <= MIN_NOW_METERS * 2) {
            if (once("arrived")) due += Announcement.Arrived(side)
            return due
        }

        val next = route.steps.getOrNull(puck.stepIndex + 1) ?: return due
        val distance = next.startDistance - puck.s
        val arriving = next.kind == ManeuverKind.Arrive
        val stepStart = route.steps.getOrNull(puck.stepIndex)?.startDistance ?: 0.0
        val stepLength = next.startDistance - stepStart
        val settled = puck.s - stepStart >= min(MIN_GAP_SEC * max(1.0, puck.speed), stepLength / 3)

        if (puck.stepIndex != lastStepIndex) {
            lastStepIndex = puck.stepIndex
            val longStep = if (mode == "walking") WALK_CONTINUE_OVER_METERS else CONTINUE_OVER_METERS
            if (distance > longStep && once("continue:${next.index}")) {
                due += Announcement.Maneuver(AnnouncementPhase.Continue, next, distance)
            }
        }

        val phases = listOf(AnnouncementPhase.Prepare to lead.prepare, AnnouncementPhase.Approach to lead.approach, AnnouncementPhase.Now to lead.now)
        // Only the nearest due phase speaks; skipped earlier ones are marked spent.
        for (i in phases.indices.reversed()) {
            val (phase, at) = phases[i]
            if (at == null || distance > at) continue
            if (phase != AnnouncementPhase.Now && (!settled || puck.s < speechUntil)) continue
            for ((earlier) in phases.subList(0, i)) fired.add("${earlier.id}:${next.index}")
            if (!once("${phase.id}:${next.index}")) break
            if (arriving) {
                if (phase != AnnouncementPhase.Now) due += Announcement.Arrive(distance, side)
            } else {
                val pedestrians = phase == AnnouncementPhase.Now && mode == "driving" && crosswalkAfter(route, next) != null
                due += combine(Announcement.Maneuver(phase, next, distance, pedestrians = pedestrians), puck.s, puck.speed)
            }
            break
        }
        return due
    }
}
