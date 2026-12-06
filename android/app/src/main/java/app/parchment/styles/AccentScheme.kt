package app.parchment.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.parseColorToHsl
import app.parchment.lib.color.hslToHex
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.color.shade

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
    return base.copy(
        primary = primary,
        onPrimary = Color(t.primaryForeground),
        primaryContainer = primary.withHsl(saturation = if (dark) 0.8 else 1.2, lightness = if (dark) 24.0 else 88.0),
        onPrimaryContainer = primary.withHsl(saturation = 1.2, lightness = if (dark) 88.0 else 18.0),
        secondary = mutedForeground,
        onSecondary = background,
        secondaryContainer = Color(t.secondary),
        onSecondaryContainer = Color(t.secondaryForeground),
        background = background,
        onBackground = foreground,
        surface = background,
        onSurface = foreground,
        surfaceVariant = muted,
        onSurfaceVariant = mutedForeground,
        surfaceTint = primary,
        outline = border.withHsl(saturation = 0.65, lightness = if (dark) 31.0 else 68.6),
        outlineVariant = border,
        error = Color(t.destructive),
        onError = Color(t.destructiveForeground),
        surfaceContainerLowest = if (dark) mix(background, Color.Black, 0.3f) else card,
        surfaceContainerLow = if (dark) mix(background, card, 0.6f) else mix(background, muted, 0.5f),
        surfaceContainer = if (dark) card else muted,
        surfaceContainerHigh = if (dark) muted else mix(muted, border, 0.5f),
        surfaceContainerHighest = if (dark) mix(muted, foreground, 0.04f) else border,
    )
}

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
