package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.i18n.Translate

// The plain parts of the web's lib/guidance/instructions/instruction-text.ts; rich (premium) text arrives with 14f.

/** The road's name, else its number: the web's `streetName || streetRef`. */
val RouteInstruction.road: String?
    get() = streetName?.takeIf { it.isNotEmpty() } ?: streetRef?.takeIf { it.isNotEmpty() }

/** An action read mid-sentence: "In 500 feet, turn right". */
fun inline(text: String): String = text.replaceFirstChar { it.lowercaseChar() }

/** A step in the router's words, or in ours where merging steps left it none. */
fun stepText(instruction: RouteInstruction, t: Translate): String {
    if (instruction.text.isNotEmpty()) return instruction.text
    if (instruction.type in STATION_STEP_TYPES) return t("guidance.voice.maneuvers.${instruction.type}")
    val action = t("guidance.voice.maneuvers.${instruction.maneuverKind().id}")
    val road = instruction.road ?: return action
    return t("guidance.voice.onto", mapOf("action" to action, "road" to road))
}

/** What the banner names under the distance: the destination on arrival, else the rich title, the road or the maneuver. */
fun bannerRoad(step: RouteInstruction, kind: ManeuverKind, destination: String?, t: Translate, richTitle: String? = null): String {
    if (kind == ManeuverKind.Arrive) return destination?.takeIf { it.isNotEmpty() } ?: t("guidance.banner.arrive")
    if (richTitle != null) return richTitle
    return step.road ?: stepText(step, t)
}

/** What the banner says in place of a maneuver while there is none to give. */
fun bannerHeadline(status: String, offRoute: Boolean, t: Translate): String? = when {
    status == "arrived" -> t("guidance.banner.arrived")
    status == "away" -> t("guidance.banner.away")
    status == "rerouting" -> t("guidance.banner.rerouting")
    offRoute -> t("guidance.banner.offRoute")
    else -> null
}
