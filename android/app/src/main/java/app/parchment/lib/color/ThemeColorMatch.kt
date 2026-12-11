package app.parchment.lib.color

import kotlin.math.abs
import kotlin.math.min

// `closestThemeColor` from the web's lib/color/theme-color.ts.

/** Reference hue per chromatic theme colour; the neutrals are matched by saturation instead. */
private val THEME_COLOR_HUES = listOf(
    ThemeColor.Compass to 31.0,
    ThemeColor.Coral to 40.0,
    ThemeColor.Amber to 60.0,
    ThemeColor.Peach to 75.0,
    ThemeColor.Citrine to 95.0,
    ThemeColor.Olive to 120.0,
    ThemeColor.Forest to 135.0,
    ThemeColor.Moss to 150.0,
    ThemeColor.Teal to 195.0,
    ThemeColor.Sky to 220.0,
    ThemeColor.Cobalt to 240.0,
    ThemeColor.Periwinkle to 260.0,
    ThemeColor.Indigo to 275.0,
    ThemeColor.Violet to 285.0,
    ThemeColor.Iris to 320.0,
    ThemeColor.Magenta to 340.0,
)

/**
 * Snaps a hex or hsl colour, such as a place's category colour, to the nearest theme colour a bookmark can store:
 * under 8% saturation is Parchment, under 20% Ink, otherwise the nearest hue. Cobalt when it won't parse.
 */
fun closestThemeColor(input: String?): ThemeColor {
    if (input.isNullOrEmpty()) return ThemeColor.Cobalt
    val hsl = parseColorToHsl(input) ?: return ThemeColor.Cobalt
    if (hsl.s < 8) return ThemeColor.Parchment
    if (hsl.s < 20) return ThemeColor.Ink
    return THEME_COLOR_HUES.minBy { (_, hue) ->
        val diff = abs(hsl.h - hue)
        min(diff, 360 - diff)
    }.first
}
