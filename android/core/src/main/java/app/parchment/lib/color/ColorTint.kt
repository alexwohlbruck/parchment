package app.parchment.lib.color

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The web's `lib/color/color-tint.ts`: an arbitrary colour tinted into a background and foreground pair. */
data class Hsl(val h: Double, val s: Double, val l: Double)

data class ColorTint(val background: String?, val foreground: String, val ring: String?)

enum class TintVariant { Solid, Ghost, Dot }

private val HSL_PATTERN = Regex(
    """^hsla?\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)%?\s*,\s*(\d+(?:\.\d+)?)%?""",
    RegexOption.IGNORE_CASE,
)

/** `hsl()`, `hsla()`, and three- or six-digit hex. */
fun parseColorToHsl(input: String): Hsl? {
    HSL_PATTERN.find(input)?.let { match ->
        val (hue, saturation, lightness) = match.destructured
        val h = ((hue.toDouble() % 360) + 360) % 360
        return Hsl(h, saturation.toDouble(), lightness.toDouble())
    }
    var hex = input.trim().removePrefix("#")
    if (hex.length == 3) hex = hex.map { "$it$it" }.joinToString("")
    if (hex.length != 6) return null
    val channels = (0..2).map { hex.substring(it * 2, it * 2 + 2).toIntOrNull(16) ?: return null }
    val (r, g, b) = channels.map { it / 255.0 }
    val high = max(r, max(g, b))
    val low = min(r, min(g, b))
    val l = (high + low) / 2
    var h = 0.0
    var s = 0.0
    if (high != low) {
        val d = high - low
        s = if (l > 0.5) d / (2 - high - low) else d / (high + low)
        h = when (high) {
            r -> (g - b) / d + (if (g < b) 6 else 0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        }
        h *= 60
    }
    return Hsl(h, s * 100, l * 100)
}

fun hslToHex(hue: Double, saturation: Double, lightness: Double): String {
    val h = hue / 360
    val s = saturation / 100
    val l = lightness / 100
    fun hueToRgb(p: Double, q: Double, t0: Double): Double {
        var t = t0
        if (t < 0) t += 1
        if (t > 1) t -= 1
        if (t < 1.0 / 6) return p + (q - p) * 6 * t
        if (t < 1.0 / 2) return q
        if (t < 2.0 / 3) return p + (q - p) * (2.0 / 3 - t) * 6
        return p
    }
    val (r, g, b) = if (s == 0.0) {
        Triple(l, l, l)
    } else {
        val q = if (l < 0.5) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        Triple(hueToRgb(p, q, h + 1.0 / 3), hueToRgb(p, q, h), hueToRgb(p, q, h - 1.0 / 3))
    }
    return "#" + listOf(r, g, b).joinToString("") { (it * 255).roundToInt().toString(16).padStart(2, '0') }
}

/** [hex] with its HSL lightness moved by [delta] points, clamped to 0–100; an unreadable colour comes back as it was. */
fun adjustLightness(hex: String, delta: Double): String {
    val (h, s, l) = parseColorToHsl(hex) ?: return hex
    return hslToHex(h, s, (l + delta).coerceIn(0.0, 100.0))
}

private data class TintTarget(val l: Double, val s: Double)

private data class TintTargets(val bg: TintTarget?, val fg: TintTarget, val ring: TintTarget?)

private val COLOR_TINTS = mapOf(
    TintVariant.Solid to (
        TintTargets(TintTarget(88.0, 0.7), TintTarget(30.0, 0.95), TintTarget(30.0, 0.95)) to
            TintTargets(TintTarget(30.0, 0.75), TintTarget(88.0, 0.8), TintTarget(21.0, 0.75))
        ),
    TintVariant.Ghost to (
        TintTargets(null, TintTarget(42.0, 1.0), null) to
            TintTargets(null, TintTarget(80.0, 0.85), null)
        ),
    TintVariant.Dot to (
        TintTargets(TintTarget(88.0, 0.7), TintTarget(30.0, 0.95), null) to
            TintTargets(TintTarget(21.0, 0.75), TintTarget(42.0, 0.8), null)
        ),
)

/** Null when [color] can't be parsed. A ghost tint leaves the background to the caller. */
fun getCustomColorTint(color: String, variant: TintVariant, isDark: Boolean): ColorTint? {
    val hsl = parseColorToHsl(color) ?: return null
    val (light, dark) = COLOR_TINTS.getValue(variant)
    val target = if (isDark) dark else light
    fun shade(t: TintTarget) = hslToHex(hsl.h, min(100.0, hsl.s * t.s), t.l)
    return ColorTint(target.bg?.let(::shade), shade(target.fg), target.ring?.let(::shade))
}
