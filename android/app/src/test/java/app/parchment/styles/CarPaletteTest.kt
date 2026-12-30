package app.parchment.styles

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.lib.color.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPaletteTest {
    @Test
    fun `day takes the light scheme and night the dark one`() {
        val light = accentColorScheme(AccentColor.Cobalt, dark = false)
        val dark = accentColorScheme(AccentColor.Cobalt, dark = true)
        val palette = carPalette(light, dark)
        assertEquals(CarTone(light.primary.toArgb(), dark.primary.toArgb()), palette.primary)
        assertEquals(CarTone(light.surface.toArgb(), dark.surface.toArgb()), palette.surface)
        assertEquals(dark.primary.toArgb(), palette.primary.at(dark = true))
        assertEquals(Color(AccentColor.Cobalt.light.primary).toArgb(), palette.primary.at(dark = false))
    }

    @Test
    fun `an accent too faint on its surface is lifted to 3 to 1`() {
        val light = accentColorScheme(AccentColor.Coral, dark = false)
        val palette = carPalette(light, accentColorScheme(AccentColor.Coral, dark = true))
        assertTrue(palette.primary.day != light.primary.toArgb())
    }

    @Test
    fun `every accent's primary stands out from its own surface by day and night`() {
        AccentColor.entries.forEach { accent ->
            val palette = carPalette(accentColorScheme(accent, dark = false), accentColorScheme(accent, dark = true))
            for (dark in listOf(false, true)) {
                val ratio = contrastRatio(palette.primary.at(dark).toLong() and 0xFFFFFFFFL, palette.surface.at(dark).toLong() and 0xFFFFFFFFL)
                assertTrue("$accent dark=$dark: $ratio", ratio >= MIN_CAR_ACCENT_CONTRAST)
            }
        }
    }

    @Test
    fun `the turn card keeps white text readable by day and night`() {
        (AccentColor.entries.map { carPalette(accentColorScheme(it, dark = false), accentColorScheme(it, dark = true)) }).forEach { palette ->
            for (dark in listOf(false, true)) {
                val ratio = contrastRatio(palette.card.at(dark).toLong() and 0xFFFFFFFFL, 0xFFFFFFFFL)
                assertTrue("$palette dark=$dark: $ratio", ratio >= MIN_TEXT_CONTRAST)
            }
        }
    }
}
