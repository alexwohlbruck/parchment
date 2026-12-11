package app.parchment.lib.directions

// The web's lib/directions/maneuver-icon.ts: turn arrows for a 24×24 box, travelling up; left kinds mirror the right ones.

private val PATHS = mapOf(
    "straight" to "M12 21V4M8 8l4-4 4 4",
    "slight-right" to "M9 21v-6.5l7.5-7.5M11 7h5.5v5.5",
    "right" to "M7 21v-8a4 4 0 0 1 4-4h9M15 4l5 5-5 5",
    "sharp-right" to "M6 21V9a3 3 0 0 1 5.1-2.1L18.5 14.3M18.5 8.3v6h-6",
    "keep-right" to "M9 21v-6.5l7.5-7.5M11 7h5.5v5.5",
    "uturn" to "M16 21V10a5 5 0 0 0-10 0v6M2.5 13 6 16.5 9.5 13",
    "roundabout" to "M16 10a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM12 21v-7M15.5 7.5 20 3M16 3h4v4",
    "arrive" to "M6 21V4M6 4h10l-2 4 2 4H6",
    "board" to "M8 3h8a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3ZM5 10h14M9 21l1.5-4M15 21l-1.5-4",
)

/** The way not taken at a fork, drawn faintly behind the arrow. */
private val FAINT = mapOf("keep-right" to "M9 14.5V4")

const val MANEUVER_ICON_SIZE = 24f
const val MANEUVER_ICON_STROKE = 2.4f
const val MANEUVER_FAINT_OPACITY = 0.3f

data class ManeuverGlyph(val d: String, val faint: String? = null, val mirrored: Boolean)

/** The path for a maneuver's arrow, any faint branch behind it, and whether it's drawn mirrored. */
fun maneuverIcon(kind: ManeuverKind): ManeuverGlyph {
    val mirrored = kind == ManeuverKind.Left || kind.id.endsWith("-left")
    val key = if (kind == ManeuverKind.Left) "right" else kind.id.replace("-left", "-right")
    return ManeuverGlyph(PATHS[key] ?: PATHS.getValue("straight"), FAINT[key], mirrored)
}
