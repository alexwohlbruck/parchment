package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.Announcement
import app.parchment.lib.guidance.AnnouncementPhase
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.announcementText
import app.parchment.lib.guidance.inline
import app.parchment.lib.guidance.laneHint
import app.parchment.lib.guidance.road
import app.parchment.lib.guidance.spokenDistance
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.i18n.Translate

// The web's lib/guidance/instructions/rich-announcement.ts: rich words for the prompts the announcer raises, where the
// route has more to say than the standard phrasing; null hands back to the standard phrasing.

data class RichSource(
    val route: NavRoute,
    /** The traveller's route distance and speed when the prompt is spoken. */
    val from: Double,
    val speed: Double,
    val lanes: Map<Int, LanePlan> = emptyMap(),
    /** The destination is the traveller's saved home. */
    val home: Boolean = false,
    val destinationSide: RoadSide? = null,
)

private fun instructionFor(source: RichSource, step: NavStep, then: NavStep?): RichInstruction {
    val first = richInstruction(source.route, step, InstructionContext(source.from, source.speed, source.lanes[step.index], source.destinationSide))
    if (then == null) return first
    val next = richInstruction(source.route, then, InstructionContext(step.startDistance, source.speed, source.lanes[then.index]))
    return chained(first, next, then.startDistance - step.startDistance, source.speed)
}

/** Actions at something the traveller can see, which places them as a landmark would. */
private val Action.seen
    get() = this is Action.Crosswalk || this is Action.Stairs || this is Action.Escalator || this is Action.Elevator ||
        this is Action.Station || this is Action.Passage || this is Action.Ramp

/** A landmark already says where the action is, so a distance on top of it only repeats that. */
private fun placed(instruction: RichInstruction) = instruction.anchor != null || instruction.action.seen || instruction.crossing?.first == true

private fun walking(source: RichSource, step: NavStep) = travelModeAt(source.route, step.startDistance) == "walking"

/** One distance per prompt: how far to push the bike is said only where the lead distance isn't. */
private fun ahead(source: RichSource, instruction: RichInstruction, step: NavStep, distance: Double, metric: Boolean, t: Translate): String {
    if (placed(instruction)) return voiceText(instruction, t, distance = { spokenDistance(it, metric, t) })
    val text = inline(voiceText(instruction, t))
    val blocks = if (walking(source, step)) blocksTo(source.route, step.startDistance - distance, step) else null
    if (blocks != null) return t("guidance.rich.inBlocks", mapOf("n" to blocks.toString(), "action" to text))
    return t("guidance.voice.in", mapOf("distance" to spokenDistance(distance, metric, t), "action" to text))
}

/** On foot, "Continue on Sterling Place for 6 blocks", or the distance where blocks can't be counted. */
private fun continueText(source: RichSource, step: NavStep, distance: Double, metric: Boolean, t: Translate): String? {
    if (!walking(source, step)) return null
    val road = source.route.steps.getOrNull(step.index - 1)?.instruction?.road
    val blocks = blocksTo(source.route, step.startDistance - distance, step)
    if (blocks != null) {
        val n = blocks.toString()
        return road?.let { t("guidance.rich.continueBlocks", mapOf("road" to it, "n" to n)) } ?: t("guidance.rich.continueBlocksUnnamed", mapOf("n" to n))
    }
    val length = spokenDistance(distance, metric, t)
    return road?.let { t("guidance.voice.continueOn", mapOf("road" to it, "distance" to length)) } ?: t("guidance.voice.continue", mapOf("distance" to length))
}

fun richAnnouncementText(announcement: Announcement, source: RichSource, metric: Boolean, t: Translate): String? {
    val words: DistanceWords = { spokenDistance(it, metric, t) }
    return when (announcement) {
        is Announcement.Maneuver -> {
            val step = announcement.step
            if (announcement.phase == AnnouncementPhase.Continue) return continueText(source, step, announcement.distance, metric, t)
            val instruction = instructionFor(source, step, announcement.then)
            if (announcement.phase != AnnouncementPhase.Now) return ahead(source, instruction, step, announcement.distance, metric, t)
            val text = voiceText(instruction, t, lanes = false, distance = words)
            if (announcement.pedestrians) t("guidance.voice.watchPedestrians", mapOf("action" to text)) else text
        }
        is Announcement.Start -> {
            val step = announcement.step
            val turns = step != null && step.kind != ManeuverKind.Straight
            val first = if (turns) instructionFor(source, step!!, null) else departure(source.route, step)
            val text = voiceText(first, t, lanes = false, distance = words)
            val then = announcement.then ?: return text
            val later = ahead(source, instructionFor(source, then, null), then, then.startDistance, metric, t)
            t("guidance.voice.then", mapOf("action" to text, "next" to inline(later)))
        }
        is Announcement.Hazard -> {
            val hazard = announcement.hazard
            val dismount = if (hazard.kind == "dismount") dismountAt(source.route, hazard.startDistance - 1, hazard.startDistance + 1) else null
            dismount?.let { dismountText(it, t, words) }
        }
        is Announcement.Arrived ->
            if (source.home) voiceText(RichInstruction(Action.Arrive(announcement.side, home = true), ManeuverKind.Arrive), t) else null
        is Announcement.TurnAround -> {
            val heading = t("guidance.voice.headings.${announcement.heading.id}")
            announcement.road?.let { t("guidance.rich.turnAroundAlong", mapOf("heading" to heading, "road" to it)) }
                ?: t("guidance.rich.turnAround", mapOf("heading" to heading))
        }
        else -> null
    }
}

/** The standard phrasing, with the lanes to use ahead of a turn. */
private fun standardText(announcement: Announcement, lanes: Map<Int, LanePlan>, metric: Boolean, t: Translate): String {
    val text = announcementText(announcement, metric, t)
    val plan = (announcement as? Announcement.Maneuver)?.takeIf { it.phase != AnnouncementPhase.Now }?.let { lanes[it.step.index] }
    val hint = plan?.let(::laneHint) ?: return text
    val which = t("guidance.voice.lanes.${hint.side.id}${if (hint.count > 1) "Many" else ""}", mapOf("n" to hint.count.toString()))
    return t("guidance.voice.useLanes", mapOf("lanes" to which, "action" to text))
}

/** What to say: rich guidance for premium travellers where it has more to say, else the standard phrasing. */
fun speechFor(announcement: Announcement, source: RichSource, premium: Boolean, metric: Boolean, t: Translate): String {
    // An unnamed path often inherits a parallel road's name. Keep both
    // decisions but name only the path actually reached by the two turns.
    if (announcement is Announcement.Maneuver && announcement.phase == AnnouncementPhase.Now && !announcement.pedestrians) {
        val step = announcement.step
        val then = announcement.then
        val route = source.route
        val road = then?.instruction?.streetName
        if (then != null && !road.isNullOrBlank() && route.segments.getOrNull(step.segmentIndex)?.mode in setOf("cycling", "biking") &&
            step.segmentIndex == then.segmentIndex && step.kind in setOf(ManeuverKind.Left, ManeuverKind.Right) && step.kind == then.kind &&
            step.instruction.streetNameSource == "geometry" && then.instruction.streetNameSource == null &&
            step.instruction.destination == null && then.instruction.destination == null && step.crossing == null && then.crossing == null
        ) {
            val a = step.startDistance
            val b = then.startDistance
            if (b > a && b - a <= 25 && route.hazards.none { it.startDistance >= a - 1 && it.startDistance <= b + 2 }) {
                val edges = route.edges.filter { it.startDistance < b + 2 && it.endDistance > a + 0.5 }
                if (edges.isNotEmpty() && edges.all {
                        it.roadClass in setOf("cycleway", "path", "footway") && it.getOffBike != true &&
                            it.passage == null && (it.crossing == null || it.crossing == "missing")
                    }
                ) return t("guidance.rich.pathTurns.${step.kind.id}", mapOf("road" to road))
            }
        }
    }
    return (if (premium) richAnnouncementText(announcement, source, metric, t)?.ifEmpty { null } else null)
        ?: standardText(announcement, source.lanes, metric, t)
}
