package app.parchment.lib.directions

import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.adjustLightness
import app.parchment.lib.transit.routeHex

// The web's travel-mode.ts, travel-mode-colors.ts and segment-colors.ts.

/** The planner says `biking`; everything client-side says `cycling`. */
fun canonicalMode(mode: String): String = if (mode == "biking") "cycling" else mode

private fun hex(argb: Long) = "#%06x".format(argb and 0xFFFFFF)

private fun ramp(hue: PaletteHue) = hex(hue.ramp[4]) to hex(hue.ramp[6])

/** Main (400) and case (600) colours per mode. */
private val TRAVEL_MODE_COLORS = mapOf(
    "walking" to ramp(PaletteHue.Cobalt),
    "driving" to ramp(PaletteHue.Violet),
    "cycling" to ramp(PaletteHue.Forest),
    "biking" to ramp(PaletteHue.Forest),
    "transit" to ramp(PaletteHue.Parchment),
    "motorcycle" to ramp(PaletteHue.Coral),
    "truck" to ramp(PaletteHue.Compass),
    "flight" to ramp(PaletteHue.Sky),
)

private val DEFAULT_COLORS = ramp(PaletteHue.Parchment)

fun getTravelModeColor(mode: String): String = (TRAVEL_MODE_COLORS[mode] ?: DEFAULT_COLORS).first

fun getTravelModeCaseColor(mode: String): String = (TRAVEL_MODE_COLORS[mode] ?: DEFAULT_COLORS).second

fun getSegmentColor(mode: String, lineColor: String?): String =
    lineColor?.takeIf { it.isNotEmpty() }?.let(::routeHex) ?: getTravelModeColor(mode)

fun getSegmentCaseColor(mode: String, lineColor: String?): String =
    if (!lineColor.isNullOrEmpty()) adjustLightness(getSegmentColor(mode, lineColor), -12.0) else getTravelModeCaseColor(mode)

data class SegmentColors(val main: String, val case: String)

/** A segment's line and case; [accent] stands in for the driving colour on a screen that follows the theme. */
fun segmentColors(mode: String, lineColor: String?, accent: String? = null): SegmentColors =
    if (accent != null && lineColor.isNullOrEmpty() && mode == "driving") SegmentColors(accent, adjustLightness(accent, -25.0))
    else SegmentColors(getSegmentColor(mode, lineColor), getSegmentCaseColor(mode, lineColor))
