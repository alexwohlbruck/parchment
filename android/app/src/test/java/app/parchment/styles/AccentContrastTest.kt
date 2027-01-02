package app.parchment.styles

import app.parchment.components.ui.floatingContainer
import app.parchment.components.ui.onFloatingContainer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.lib.color.contrastRatio
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentContrastTest {
    private fun ratio(a: Color, b: Color) = contrastRatio(a.toArgb().toLong() and 0xFFFFFFFFL, b.toArgb().toLong() and 0xFFFFFFFFL)

    private val schemes: List<Pair<String, ColorScheme>> =
        AccentColor.entries.flatMap { listOf("$it light" to accentColorScheme(it, false), "$it dark" to accentColorScheme(it, true)) } +
            listOf("baseline light" to lightColorScheme(), "baseline dark" to darkColorScheme())

    private fun assertAtLeast(min: Double, check: String, pick: (ColorScheme) -> Pair<Color, Color>) {
        val failing = schemes.mapNotNull { (name, scheme) ->
            val (fg, bg) = pick(scheme)
            ratio(fg, bg).takeIf { it < min }?.let { "$name: %.2f".format(it) }
        }
        assertTrue("$check below $min:1 in $failing", failing.isEmpty())
    }

    @Test fun filledButtonTextReachesAA() = assertAtLeast(4.5, "filled button text") { it.onPrimary to it.primary }

    @Test fun secondaryTextOnSheetsReachesAA() {
        assertAtLeast(4.5, "secondary text on sheets") { it.onSurfaceVariant to it.surfaceContainerLow }
        assertAtLeast(4.5, "secondary text on controls") { it.onSurfaceVariant to it.surfaceContainer }
    }

    @Test fun tonalButtonsStandApartFromTheSheet() {
        val failing = AccentColor.entries.flatMap { listOf(accentColorScheme(it, false), accentColorScheme(it, true)).map { s -> it to s } }
            .filter { (_, s) -> ratio(s.secondaryContainer, s.surfaceContainerLow) < MIN_TONAL_CONTRAST || ratio(s.onSecondaryContainer, s.secondaryContainer) < 4.5 }
            .map { it.first }
        assertTrue("tonal containers blend into sheets in $failing", failing.isEmpty())
    }

    @Test fun mapControlGlyphsReachTextContrast() = assertAtLeast(4.5, "map control glyphs") { it.onFloatingContainer to it.floatingContainer }

    @Test fun highContrastRaisesSecondaryText() {
        AccentColor.entries.forEach { accent ->
            listOf(false, true).forEach { dark ->
                val standard = accentColorScheme(accent, dark)
                val high = standard.atContrast(1f)
                assertTrue("$accent dark=$dark", ratio(high.onSurfaceVariant, high.surfaceContainerLow) >= 7.0)
                assertTrue(ratio(high.outlineVariant, high.surface) > ratio(standard.outlineVariant, standard.surface))
            }
        }
    }
}
