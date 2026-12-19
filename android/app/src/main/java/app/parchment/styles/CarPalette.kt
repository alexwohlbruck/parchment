package app.parchment.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** One role for Android Auto: its day colour from the light scheme, its night colour from the dark one. */
data class CarTone(val day: Int, val night: Int) {
    fun at(dark: Boolean) = if (dark) night else day
}

/**
 * The phone theme's colours as the car uses them: accents for actions and icons, the surface the map loads on, and the
 * turn card, whose white arrow and text the host draws.
 */
data class CarPalette(val primary: CarTone, val onPrimary: CarTone, val secondary: CarTone, val surface: CarTone, val card: CarTone)

/** Accents are lifted to 3:1 on their surface, the least an icon or a line needs to read on a glanced-at screen. */
fun carPalette(light: ColorScheme, dark: ColorScheme) = CarPalette(
    primary = tone(light.primary, dark.primary, light, dark),
    onPrimary = CarTone(light.onPrimary.toArgb(), dark.onPrimary.toArgb()),
    secondary = tone(light.secondary, dark.secondary, light, dark),
    surface = CarTone(light.surface.toArgb(), dark.surface.toArgb()),
    card = CarTone(
        light.primary.atLeast(MIN_TEXT_CONTRAST, listOf(Color.White)).toArgb(),
        dark.primaryContainer.atLeast(MIN_TEXT_CONTRAST, listOf(Color.White)).toArgb(),
    ),
)

private fun tone(day: Color, night: Color, light: ColorScheme, dark: ColorScheme) = CarTone(
    day.atLeast(MIN_CAR_ACCENT_CONTRAST, listOf(light.surface)).toArgb(),
    night.atLeast(MIN_CAR_ACCENT_CONTRAST, listOf(dark.surface)).toArgb(),
)

const val MIN_CAR_ACCENT_CONTRAST = 3.0

fun AccentChoice.carPalette(context: android.content.Context): CarPalette = carPalette(colorScheme(context, dark = false), colorScheme(context, dark = true))
