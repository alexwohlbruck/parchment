package app.parchment.lib.watch

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.guidance.Handoff
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.handoffText
import app.parchment.lib.i18n.Translate
import app.parchment.lib.guidance.TransitStage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The phone's guidance as the watch mirrors it (31c), in the banner's own words. */
@Serializable
data class WatchGuidanceState(
    val active: Boolean,
    val mode: String = "driving",
    val destinationName: String? = null,
    val headline: String,
    val road: String? = null,
    val distanceText: String? = null,
    val distanceMeters: Double? = null,
    /** A `ManeuverKind` id, drawn from the shared glyph paths. */
    val maneuverIcon: String? = null,
    /** A roundabout's exit, drawn inside its glyph. */
    val exit: Int? = null,
    /** The approach lanes once a driving turn is close, left to right. */
    val lanes: List<WatchLane>? = null,
    val nextHeadline: String? = null,
    val nextDistanceText: String? = null,
    val nextManeuverIcon: String? = null,
    val arrivalTime: String? = null,
    /** When it arrives, epoch ms, for Share arrival (31o). */
    val arrivesAt: Long? = null,
    val remainingText: String? = null,
    /** Percent travelled, 0–100. */
    val progress: Int? = null,
    val transit: WatchTransit? = null,
    /** A change of mode on the way, as 14e's handoff card words it. */
    val handoff: WatchHandoff? = null,
    /** The phone's segmented bar (23c), drawn by the watch's Live Update on Wear OS 7. */
    val bar: LiveProgress? = null,
    /** The status chip's text, when it fits whole. */
    val chip: String? = null,
    val muted: Boolean = false,
    val offRoute: Boolean = false,
    val rerouting: Boolean = false,
    val arrived: Boolean = false,
    val cue: WatchCue? = null,
    val sentAt: Long,
)

/** One approach lane, as `Lane`. */
@Serializable
data class WatchLane(val arrows: List<String>, val valid: Boolean, val recommended: Boolean = false)

fun LanePlan.toWatch(): List<WatchLane> = lanes.map { WatchLane(it.arrows, it.valid, it.recommended) }

fun List<WatchLane>.toPlan(): LanePlan = LanePlan(map { Lane(it.arrows, it.valid, it.recommended) })

/** A handoff (14e): its [kind] (`park`, `get-on-bike`, …), the mode that follows, and the card's words, also spoken. */
@Serializable
data class WatchHandoff(val kind: String, val nextMode: String, val text: String)

fun Handoff.toWatch(t: Translate): WatchHandoff = WatchHandoff(kind.id, canonicalMode(nextMode), handoffText(this, t))

/** A transit stage: [departureAt] counts down on the watch, so the phone needn't resend every minute. */
@Serializable
data class WatchTransit(
    val stage: String,
    val line: WatchLine? = null,
    val departureAt: Long? = null,
    val stopsLeft: Int? = null,
    val boardStop: String? = null,
    val alightStop: String? = null,
)

/** A stage's name on the wire: `toStop`, `wait`, `missedVehicle`, `riding` or `missedStop`. */
fun watchStageId(stage: TransitStage): String = stage::class.simpleName.orEmpty().replaceFirstChar(Char::lowercase)

@Serializable
data class WatchLine(val name: String, val colour: String? = null, val textColour: String? = null, val mode: String? = null)

@Serializable
enum class CueKind {
    @SerialName("prepare") Prepare,
    @SerialName("now") Now,
    @SerialName("arrive") Arrive,
    @SerialName("getOff") GetOff,
    @SerialName("reroute") Reroute,
}

@Serializable
enum class CueTurn {
    @SerialName("left") Left,
    @SerialName("right") Right,
    @SerialName("straight") Straight,
    @SerialName("uturn") UTurn,
    @SerialName("other") Other,
}

@Serializable
data class WatchCue(val kind: CueKind, val turn: CueTurn = CueTurn.Other, val id: String)

/**
 * The route's maneuvers and thinned `[lng, lat]` line, sent once per route on `/parchment/route` for Steps and the map;
 * with [geometry], enough for the watch to guide on it alone (31k).
 */
@Serializable
data class WatchRouteSteps(
    val routeId: String,
    val steps: List<WatchStep>,
    val route: List<List<Double>> = emptyList(),
    val planId: String? = null,
    val geometry: List<WatchGuideSegment> = emptyList(),
)

@Serializable
data class WatchGuideSegment(
    val mode: String,
    val points: List<List<Double>>,
    val instructions: List<WatchInstruction> = emptyList(),
    val duration: Double? = null,
    /** The plan's own segment without its line or steps: a ride's stops and times, a dock, where it ends. */
    val plan: JsonObject? = null,
)

@Serializable
data class WatchInstruction(
    val type: String,
    val modifier: String? = null,
    val text: String,
    val at: List<Double>? = null,
    val distance: Double = 0.0,
    val duration: Double = 0.0,
    val street: String? = null,
    val exit: Int? = null,
)

@Serializable
data class WatchStep(val maneuverIcon: String? = null, val text: String, val distanceMeters: Double? = null, val exit: Int? = null)
