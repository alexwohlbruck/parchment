package app.parchment.styles

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.parseColorToHsl
import app.parchment.lib.color.hslToHex
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.color.shade
import app.parchment.lib.color.contrastRatio
import androidx.compose.ui.graphics.luminance

/** The stored `app.theme.accentColor`: one of the web's accents, or Material You colours from the wallpaper. */
sealed interface AccentChoice {
    val id: String

    data object Wallpaper : AccentChoice {
        override val id = "wallpaper"
    }

    data class Accent(val color: AccentColor) : AccentChoice {
        override val id = color.id
    }

    companion object {
        val DEFAULT: AccentChoice = Accent(AccentColor.DEFAULT)
        val entries: List<AccentChoice> = listOf(Wallpaper) + AccentColor.entries.map(::Accent)

        /** Unknown values fall back to Parchment. */
        fun parse(stored: String?): AccentChoice = entries.firstOrNull { it.id == stored } ?: DEFAULT
    }
}

val AccentColor.id get() = name.lowercase()

/** The theme's scheme outside a composition: Material You from the wallpaper, or the chosen accent's tokens. */
fun AccentChoice.colorScheme(context: Context, dark: Boolean): ColorScheme = when (this) {
    AccentChoice.Wallpaper -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    is AccentChoice.Accent -> accentColorScheme(color, dark)
}

/** The theme's primary colour as ARGB, for what draws outside Compose, such as the car's map. */
fun AccentChoice.primaryArgb(context: Context, dark: Boolean): Int = colorScheme(context, dark).primary.toArgb()

/** The shade-500 palette colour the picker's dot shows. */
val AccentColor.swatch get() = Color(PaletteHue.valueOf(name).shade(500))

/** The accent's tokens as a Material colour scheme; roles with no token are derived from the tokens. */
fun accentColorScheme(accent: AccentColor, dark: Boolean): ColorScheme {
    val t = if (dark) accent.dark else accent.light
    val background = Color(t.background)
    val muted = Color(t.muted)
    val border = Color(t.border)
    val card = Color(t.card)
    val foreground = Color(t.foreground)
    val mutedForeground = Color(t.mutedForeground)
    val primary = Color(t.primary)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val surfaceContainerLow = if (dark) mix(background, card, 0.6f) else mix(background, muted, 0.5f)
    val surfaceContainer = if (dark) card else muted
    // The web's muted text sits near 4.2:1 on its light surfaces; secondary text on sheets must reach 4.5:1.
    val secondaryText = mutedForeground.atLeast(MIN_TEXT_CONTRAST, listOf(surfaceContainerLow, surfaceContainer))
    val tonal = Color(t.secondary).atLeast(MIN_TONAL_CONTRAST, listOf(surfaceContainerLow, surfaceContainer))
    return base.copy(
        primary = primary,
        onPrimary = Color(t.primaryForeground),
        primaryContainer = primary.withHsl(saturation = if (dark) 0.8 else 1.2, lightness = if (dark) 24.0 else 88.0),
        onPrimaryContainer = primary.withHsl(saturation = 1.2, lightness = if (dark) 88.0 else 18.0),
        secondary = secondaryText,
        onSecondary = background,
        secondaryContainer = tonal,
        onSecondaryContainer = Color(t.secondaryForeground).atLeast(MIN_TEXT_CONTRAST, listOf(tonal)),
        background = background,
        onBackground = foreground,
        surface = background,
        onSurface = foreground,
        surfaceVariant = muted,
        onSurfaceVariant = secondaryText,
        surfaceTint = primary,
        outline = border.withHsl(saturation = 0.65, lightness = if (dark) 31.0 else 68.6),
        outlineVariant = border,
        error = Color(t.destructive),
        onError = Color(t.destructiveForeground),
        surfaceContainerLowest = if (dark) mix(background, Color.Black, 0.3f) else card,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = if (dark) muted else mix(muted, border, 0.5f),
        surfaceContainerHighest = if (dark) mix(muted, foreground, 0.04f) else border,
    )
}

const val MIN_TEXT_CONTRAST = 4.5

/** Tonal buttons and selected chips must stand apart from the sheet they sit on. */
const val MIN_TONAL_CONTRAST = 1.25

/**
 * The scheme at the system's contrast level (`UiModeManager.getContrast()`, 0 standard to 1 high): secondary text
 * moves toward primary text and outlines darken, as Material's generated medium and high contrast schemes do.
 */
fun ColorScheme.atContrast(level: Float): ColorScheme {
    if (level <= 0f) return this
    val k = level.coerceAtMost(1f)
    return copy(
        secondary = mix(secondary, onSurface, k * 0.6f),
        onSurfaceVariant = mix(onSurfaceVariant, onSurface, k * 0.6f),
        outline = mix(outline, onSurfaceVariant, k),
        outlineVariant = mix(outlineVariant, outline, k),
    )
}

/** This colour, its lightness moved away from [backgrounds] a percent at a time until it reaches [ratio] on each. */
internal fun Color.atLeast(ratio: Double, backgrounds: List<Color>): Color {
    fun meets(c: Color) = backgrounds.all { contrastRatio(c.argb, it.argb) >= ratio }
    if (meets(this)) return this
    val hsl = parseColorToHsl("#%06x".format(toArgb() and 0xFFFFFF))!!
    val darker = backgrounds.first().luminance() > 0.5f
    var lightness = hsl.l
    while (lightness in 0.0..100.0) {
        lightness += if (darker) -1.0 else 1.0
        val candidate = Color(parseCssColor(hslToHex(hsl.h, hsl.s, lightness.coerceIn(0.0, 100.0)))!!)
        if (meets(candidate)) return candidate
    }
    return if (darker) Color.Black else Color.White
}

private val Color.argb: Long get() = toArgb().toLong() and 0xFFFFFFFFL

/** This colour's hue, its saturation scaled by [saturation], at [lightness] percent. */
private fun Color.withHsl(saturation: Double, lightness: Double): Color {
    val hsl = parseColorToHsl("#%06x".format(toArgb() and 0xFFFFFF))!!
    return Color(parseCssColor(hslToHex(hsl.h, (hsl.s * saturation).coerceAtMost(100.0), lightness))!!)
}

/** Mixes in sRGB, as the derived roles were matched against Parchment's hand-tuned colours. */
private fun mix(from: Color, to: Color, fraction: Float) = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
)
