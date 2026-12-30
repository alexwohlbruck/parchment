package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.transit.waitMinutes
import kotlin.math.floor
import kotlin.math.roundToInt

// The web's lib/guidance/phrases.ts: the words for an announcement.

/** Miles or kilometres as said aloud: quarters under one, halves under ten, whole beyond. */
private fun longDistance(value: Double, unit: String, t: Translate): String {
    fun u(key: String, args: Map<String, String> = emptyMap()) = t("guidance.voice.units.$key", args)
    if (value < 0.9) return u("${unit}Fraction.${(value * 4).roundToInt().coerceIn(1, 3)}")
    val whole = if (value >= 9.75) value.roundToInt().toDouble() else (value * 2).roundToInt() / 2.0
    return when {
        whole == 1.0 -> u(unit)
        whole == 1.5 -> u("${unit}AndHalf")
        whole % 1 != 0.0 -> u("${unit}sAndHalf", mapOf("value" to floor(whole).toInt().toString()))
        else -> u("${unit}s", mapOf("value" to whole.toInt().toString()))
    }
}

/** A distance as a person would say it: feet and metres as the banner shows them, "half a mile" beyond. */
fun spokenDistance(meters: Double, metric: Boolean, t: Translate): String {
    val (value, unit) = bannerDistance(meters, metric)
    return when (unit) {
        DistanceUnit.Mi -> longDistance(value.toDouble(), "mile", t)
        DistanceUnit.Km -> longDistance(value.toDouble(), "kilometer", t)
        DistanceUnit.Ft -> t("guidance.voice.units.feet", mapOf("value" to value))
        DistanceUnit.M -> t("guidance.voice.units.meters", mapOf("value" to value))
    }
}

private fun maneuverPhrase(instruction: RouteInstruction, t: Translate): String {
    val kind = instruction.maneuverKind()
    if (kind == ManeuverKind.Board) return t("guidance.voice.maneuvers.boardAt", mapOf("stop" to instruction.streetName.orEmpty()))
    if (instruction.type in STATION_STEP_TYPES) return t("guidance.voice.maneuvers.${instruction.type}")
    val exit = instruction.exitNumber
    val action = if (kind == ManeuverKind.Roundabout && exit != null && exit != 0) {
        t("guidance.voice.maneuvers.roundaboutExit", mapOf("exit" to exit.toString()))
    } else {
        t("guidance.voice.maneuvers.${kind.id}")
    }
    val road = instruction.road ?: return action
    return t("guidance.voice.onto", mapOf("action" to action, "road" to road))
}

private fun heading(cardinal: Cardinal, t: Translate) = t("guidance.voice.headings.${cardinal.id}")

/** The words on the handoff card, which are also what's spoken. */
fun handoffText(handoff: Handoff, t: Translate): String {
    val duration = formatDurationLong(handoff.nextDuration, t("directions.duration.hoursLong"), t("directions.duration.minutes"))
    val mode = t("guidance.handoff.modes.${canonicalMode(handoff.nextMode)}")
    val base = t("guidance.handoff.${handoff.kind.id}", mapOf("station" to handoff.station.orEmpty(), "mode" to mode))
    val place = handoff.nextEnd?.takeIf { it.isNotEmpty() }
    val then = if (place != null) {
        t("guidance.handoff.thenTo", mapOf("mode" to mode, "duration" to duration, "place" to place))
    } else {
        t("guidance.handoff.then", mapOf("mode" to mode, "duration" to duration))
    }
    return "$base, $then"
}

private fun chained(action: String, next: String, t: Translate) =
    t("guidance.voice.then", mapOf("action" to action, "next" to inline(next)))

private fun inDistance(meters: Double, action: String, metric: Boolean, t: Translate) =
    t("guidance.voice.in", mapOf("distance" to spokenDistance(meters, metric, t), "action" to inline(action)))

fun announcementText(announcement: Announcement, metric: Boolean, t: Translate): String = when (announcement) {
    is Announcement.Start -> startText(announcement, metric, t)
    is Announcement.Maneuver -> maneuverText(announcement, metric, t)
    Announcement.Reroute -> t("guidance.voice.rerouting")
    is Announcement.TurnAround -> {
        val heading = heading(announcement.heading, t)
        if (announcement.road != null) {
            t("guidance.voice.turnAroundOn", mapOf("heading" to heading, "road" to announcement.road))
        } else {
            t("guidance.voice.turnAround", mapOf("heading" to heading))
        }
    }
    is Announcement.Handoff -> handoffText(announcement.handoff, t)
    is Announcement.StationStep -> announcement.text
    is Announcement.Hazard -> t("guidance.voice.hazards.${announcement.hazard.kind}")
    is Announcement.Transit -> transitText(announcement, t)
    is Announcement.VehicleQuestion -> t("guidance.transit.whichVehicle.${announcement.vehicle}")
    is Announcement.Border -> t("guidance.voice.welcome", mapOf("region" to announcement.region))
    is Announcement.DockSwitch -> t("guidance.docks.voice.switched", mapOf("station" to announcement.station))
    is Announcement.Arrived -> announcement.side?.let { t("guidance.voice.arrivedSide.${it.id}") } ?: t("guidance.voice.arrived")
    is Announcement.Arrive -> {
        val args = mapOf("distance" to spokenDistance(announcement.distance, metric, t))
        announcement.side?.let { t("guidance.voice.arriveSide.${it.id}", args) } ?: t("guidance.voice.arrive", args)
    }
}

/** "Board near the front for the Canal St exit", or the walk there while the train is a few minutes off. */
fun boardingCueText(cue: BoardingCue, t: Translate): String {
    val section = t("directions.station.section.${cue.section}")
    val target = cue.target?.let { t("guidance.transit.voice.target.${it.kind}", mapOf("name" to it.name)) }
    val wait = cue.waitSeconds
    if (wait != null) {
        val duration = formatDurationLong(waitMinutes(wait) * 60.0, t("directions.duration.hoursLong"), t("directions.duration.minutes"))
        return if (target != null) {
            t("guidance.transit.voice.waitWalkFor", mapOf("duration" to duration, "section" to section, "target" to target))
        } else {
            t("guidance.transit.voice.waitWalk", mapOf("duration" to duration, "section" to section))
        }
    }
    return if (target != null) {
        t("guidance.transit.voice.boardNearFor", mapOf("section" to section, "target" to target))
    } else {
        t("guidance.transit.voice.boardNear", mapOf("section" to section))
    }
}

private fun transitText(announcement: Announcement.Transit, t: Translate): String {
    val line = announcement.line
    if (announcement.event != TransitEvent.Wait) return t("guidance.transit.voice.${announcement.event.id}", mapOf("line" to line, "stop" to announcement.stop))
    val direction = announcement.direction?.ifEmpty { null }
    val headsign = announcement.headsign?.ifEmpty { null }
    val board = when {
        direction != null -> t("guidance.transit.voice.boardSigned", mapOf("line" to line, "direction" to direction))
        headsign != null -> t("guidance.transit.voice.boardToward", mapOf("line" to line, "headsign" to headsign))
        else -> t("guidance.transit.voice.board", mapOf("line" to line))
    }
    return announcement.boarding?.let { "$board. ${boardingCueText(it, t)}" } ?: board
}

private fun startText(start: Announcement.Start, metric: Boolean, t: Translate): String {
    val step = start.step
    val action = when {
        step != null && step.kind != ManeuverKind.Straight -> maneuverPhrase(step.instruction, t)
        start.road != null -> t("guidance.voice.headOn", mapOf("heading" to heading(start.heading, t), "road" to start.road))
        else -> t("guidance.voice.head", mapOf("heading" to heading(start.heading, t)))
    }
    val next = start.then ?: return action
    return chained(action, inDistance(next.startDistance, maneuverPhrase(next.instruction, t), metric, t), t)
}

private fun maneuverText(prompt: Announcement.Maneuver, metric: Boolean, t: Translate): String {
    if (prompt.phase == AnnouncementPhase.Continue) {
        val length = spokenDistance(prompt.distance, metric, t)
        val road = prompt.step.instruction.road ?: return t("guidance.voice.continue", mapOf("distance" to length))
        return t("guidance.voice.continueOn", mapOf("road" to road, "distance" to length))
    }
    val action = maneuverPhrase(prompt.step.instruction, t)
    if (prompt.phase != AnnouncementPhase.Now) return inDistance(prompt.distance, action, metric, t)
    val spoken = prompt.then?.let { chained(action, maneuverPhrase(it.instruction, t), t) } ?: action
    return if (prompt.pedestrians) t("guidance.voice.watchPedestrians", mapOf("action" to spoken)) else spoken
}

private val TURN_KINDS = setOf(
    ManeuverKind.Left, ManeuverKind.Right, ManeuverKind.SlightLeft, ManeuverKind.SlightRight, ManeuverKind.SharpLeft,
    ManeuverKind.SharpRight, ManeuverKind.UTurn, ManeuverKind.KeepLeft, ManeuverKind.KeepRight,
)

/**
 * The prompt at a maneuver minus what the warning before it already said: the bare turn ("Turn left") in place of the
 * sentence heard, or null for nothing. [own] is the prompt without the maneuver chained after it.
 */
fun unrepeated(text: String, own: String, said: String?, kind: ManeuverKind, t: Translate): String? {
    if (said == null || !said.lowercase().contains(inline(own).lowercase())) return text
    if (!text.startsWith(own)) return text
    val rest = text.substring(own.length)
    val bare = if (kind in TURN_KINDS) t("guidance.voice.maneuvers.${kind.id}") else null
    if (bare != null && bare != own) return bare + rest
    // A chained maneuver can't be said without the one before it.
    return if (rest.isNotEmpty()) text else null
}
