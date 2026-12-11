package app.parchment.lib.guidance

import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade

// The web's lib/guidance/hazard-signs.ts: lights, stop and yield signs and rail crossings drawn as small signs on the
// route, as SVG paths in logical pixels. Colours are ARGB.

data class SignStroke(val d: String, val fill: Long? = null, val stroke: Long? = null, val width: Double? = null)

/** [strokes] are painted in order, so outlines go first. */
data class HazardSign(val width: Double, val height: Double, val strokes: List<SignStroke>)

private const val OCTAGON = "M6.6 1h6.8L19 6.6v6.8L13.4 19H6.6L1 13.4V6.6Z"
private const val WHITE = 0xFFFFFFFFL
private val RED = PaletteHue.Compass.shade(500)

private fun lamp(cy: String, fill: Long) = SignStroke("M4.6 ${cy}a2.4 2.4 0 1 0 4.8 0 2.4 2.4 0 1 0-4.8 0Z", fill = fill)

val HAZARD_SIGNS: Map<HazardSignKind, HazardSign> = mapOf(
    HazardSignKind.TrafficSignals to HazardSign(
        14.0, 26.0,
        listOf(
            SignStroke(
                "M4 1h6a3 3 0 0 1 3 3v18a3 3 0 0 1-3 3H4a3 3 0 0 1-3-3V4a3 3 0 0 1 3-3Z",
                fill = PaletteHue.Ink.shade(950), stroke = WHITE, width = 1.5,
            ),
            lamp("6.5", 0xFFF0533FL),
            lamp("13", 0xFFF5B52EL),
            lamp("19.5", 0xFF3CBA6AL),
        ),
    ),
    HazardSignKind.Stop to HazardSign(
        20.0, 20.0,
        listOf(
            SignStroke(OCTAGON, fill = RED, stroke = WHITE, width = 1.5),
            SignStroke("M7.4 3h5.2L17 7.4v5.2L12.6 17H7.4L3 12.6V7.4Z", stroke = WHITE, width = 0.9),
        ),
    ),
    HazardSignKind.GiveWay to HazardSign(
        22.0, 20.0,
        listOf(
            SignStroke("M2.5 2.5h17L11 17.5Z", stroke = WHITE, width = 5.0),
            SignStroke("M2.5 2.5h17L11 17.5Z", fill = WHITE, stroke = RED, width = 2.5),
        ),
    ),
    HazardSignKind.RailCrossing to HazardSign(
        22.0, 22.0,
        listOf(
            SignStroke("M2.6 2.6l16.8 16.8M19.4 2.6 2.6 19.4", stroke = WHITE, width = 8.0),
            SignStroke("M3.5 3.5l15 15M18.5 3.5l-15 15", stroke = RED, width = 5.5),
            SignStroke("M4.5 4.5l13 13M17.5 4.5l-13 13", stroke = WHITE, width = 2.5),
        ),
    ),
)
