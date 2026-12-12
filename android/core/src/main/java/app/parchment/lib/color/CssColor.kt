package app.parchment.lib.color

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A colour as a style JSON writes it, `#rgb`, `#rrggbb`, `#rrggbbaa`, `rgb()`, `rgba()`, `hsl()` or `hsla()`,
 * as an ARGB colour int; null for anything else.
 */
fun parseCssColor(text: String): Int? {
    val color = text.trim().lowercase()
    if (color.startsWith("#")) return parseHex(color.drop(1))
    val open = color.indexOf('(')
    if (open < 0 || !color.endsWith(")")) return null
    val args = color.substring(open + 1, color.length - 1).split(',', ' ', '/').filter { it.isNotEmpty() }
    if (args.size !in 3..4) return null
    val alpha = if (args.size == 4) number(args[3]) ?: return null else 1.0
    val rgb = when (color.substring(0, open)) {
        "rgb", "rgba" -> args.take(3).map { if (it.endsWith("%")) number(it) else it.toDoubleOrNull()?.div(255) }
        "hsl", "hsla" -> hslToRgb(
            hue = args[0].removeSuffix("deg").toDoubleOrNull() ?: return null,
            saturation = number(args[1]) ?: return null,
            lightness = number(args[2]) ?: return null,
        )
        else -> return null
    }
    if (rgb.any { it == null }) return null
    return argb(alpha, rgb[0]!!, rgb[1]!!, rgb[2]!!)
}

private fun parseHex(digits: String): Int? {
    val full = if (digits.length == 3) digits.map { "$it$it" }.joinToString("") else digits
    if (full.length != 6 && full.length != 8) return null
    val value = full.toLongOrNull(16) ?: return null
    val rgba = if (full.length == 8) value else value shl 8 or 0xFF
    return ((rgba and 0xFF) shl 24 or (rgba ushr 8)).toInt()
}

/** `50%` as 0.5; a bare number as written. */
private fun number(text: String) =
    if (text.endsWith("%")) text.dropLast(1).toDoubleOrNull()?.div(100) else text.toDoubleOrNull()

/** CSS's HSL to RGB, channels 0…1. */
private fun hslToRgb(hue: Double, saturation: Double, lightness: Double): List<Double> {
    val chroma = (1 - abs(2 * lightness - 1)) * saturation
    val h = ((hue % 360 + 360) % 360) / 60
    val x = chroma * (1 - abs(h % 2 - 1))
    val (r, g, b) = when (h.toInt()) {
        0 -> Triple(chroma, x, 0.0)
        1 -> Triple(x, chroma, 0.0)
        2 -> Triple(0.0, chroma, x)
        3 -> Triple(0.0, x, chroma)
        4 -> Triple(x, 0.0, chroma)
        else -> Triple(chroma, 0.0, x)
    }
    val m = lightness - chroma / 2
    return listOf(r + m, g + m, b + m)
}

private fun argb(alpha: Double, red: Double, green: Double, blue: Double): Int {
    fun byte(channel: Double) = (channel.coerceIn(0.0, 1.0) * 255).roundToInt()
    return (byte(alpha) shl 24) or (byte(red) shl 16) or (byte(green) shl 8) or byte(blue)
}
