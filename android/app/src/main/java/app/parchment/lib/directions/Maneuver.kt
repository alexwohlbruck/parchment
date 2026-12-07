package app.parchment.lib.directions

// The web's lib/directions/maneuver.ts.

enum class ManeuverKind(val id: String) {
    Straight("straight"), SlightLeft("slight-left"), SlightRight("slight-right"), Left("left"), Right("right"),
    SharpLeft("sharp-left"), SharpRight("sharp-right"), KeepLeft("keep-left"), KeepRight("keep-right"),
    UTurn("uturn"), Roundabout("roundabout"), Arrive("arrive"), Board("board");

    companion object {
        fun of(id: String) = entries.first { it.id == id }
    }
}

/** The type says what a maneuver is and the modifier which way; a keep is a slight `continue`. */
fun maneuverKind(type: String, modifier: String?): ManeuverKind {
    if (type == "board") return ManeuverKind.Board
    if (type == "destination") return ManeuverKind.Arrive
    if (type == "roundabout") return ManeuverKind.Roundabout
    if (modifier == "u-turn") return ManeuverKind.UTurn
    val m = modifier ?: return ManeuverKind.Straight
    val side = when {
        "left" in m -> "left"
        "right" in m -> "right"
        else -> return ManeuverKind.Straight
    }
    return ManeuverKind.of(
        when {
            type == "continue" && m.startsWith("slight") -> "keep-$side"
            m.startsWith("sharp") -> "sharp-$side"
            m.startsWith("slight") -> "slight-$side"
            else -> side
        },
    )
}

fun RouteInstruction.maneuverKind() = maneuverKind(type, modifier)
