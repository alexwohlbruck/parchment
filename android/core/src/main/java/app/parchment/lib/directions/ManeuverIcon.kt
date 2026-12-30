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

/**
 * The path for a maneuver's arrow, any faint branch behind it, and whether it's drawn mirrored. A U-turn swings across
 * the road toward the middle: left where traffic keeps right, right where it keeps left.
 */
fun maneuverIcon(kind: ManeuverKind, drivingSide: DrivingSide = DrivingSide.Right): ManeuverGlyph {
    val mirrored = kind == ManeuverKind.Left || kind.id.endsWith("-left") || (kind == ManeuverKind.UTurn && drivingSide == DrivingSide.Left)
    val key = if (kind == ManeuverKind.Left) "right" else kind.id.replace("-left", "-right")
    return ManeuverGlyph(PATHS[key] ?: PATHS.getValue("straight"), FAINT[key], mirrored)
}

/** The ring of [roundaboutIcon], where the exit number is written. */
const val ROUNDABOUT_CENTER_X = 12f
const val ROUNDABOUT_CENTER_Y = 10f
private const val RING = 4.5
private const val ARM = 9.5
private const val HEAD = 3.2
private const val HEAD_SPREAD = 40.0
/** A full lap draws just short of the entry, so the arc stays an arc. */
private const val MAX_SWEEP = 340.0

/**
 * A roundabout drawn as driven: in from the bottom, round the ring [exitAngle] degrees (clockwise where traffic keeps
 * left), out along the exit arm to an arrowhead; the rest of the ring faint behind it.
 */
fun roundaboutIcon(exitAngle: Double, clockwise: Boolean): ManeuverGlyph {
    val sweep = exitAngle.coerceIn(1.0, MAX_SWEEP)
    val exitAt = if (clockwise) 180 + sweep else 180 - sweep
    val entry = ringPoint(180.0, RING)
    val leave = ringPoint(exitAt, RING)
    val tip = ringPoint(exitAt, ARM)
    val back = (exitAt + 180) % 360
    val left = offset(tip, back - HEAD_SPREAD, HEAD)
    val right = offset(tip, back + HEAD_SPREAD, HEAD)
    val large = if (sweep > 180) 1 else 0
    val sweepFlag = if (clockwise) 1 else 0
    val d = "M12 22V${n(entry.second)}" +
        "A$RING $RING 0 $large $sweepFlag ${n(leave.first)} ${n(leave.second)}" +
        "L${n(tip.first)} ${n(tip.second)}" +
        "M${n(left.first)} ${n(left.second)}L${n(tip.first)} ${n(tip.second)}L${n(right.first)} ${n(right.second)}"
    val c = ROUNDABOUT_CENTER_Y
    val ring = "M${n(ROUNDABOUT_CENTER_X - RING)} ${n(c.toDouble())}a$RING $RING 0 1 0 ${n(2 * RING)} 0a$RING $RING 0 1 0 ${n(-2 * RING)} 0"
    return ManeuverGlyph(d, faint = ring, mirrored = false)
}

/** A point on a circle round the ring's centre, at compass [bearing] (0 up, 90 right) in the icon's y-down box. */
private fun ringPoint(bearing: Double, radius: Double): Pair<Double, Double> {
    val rad = Math.toRadians(bearing)
    return (ROUNDABOUT_CENTER_X + radius * kotlin.math.sin(rad)) to (ROUNDABOUT_CENTER_Y - radius * kotlin.math.cos(rad))
}

private fun offset(from: Pair<Double, Double>, bearing: Double, length: Double): Pair<Double, Double> {
    val rad = Math.toRadians(bearing)
    return (from.first + length * kotlin.math.sin(rad)) to (from.second - length * kotlin.math.cos(rad))
}

private fun n(value: Double) = "%.2f".format(java.util.Locale.ROOT, value)
