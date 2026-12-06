package app.parchment.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AccentSchemeTest {
    @Test
    fun `stored values parse`() {
        assertEquals(AccentChoice.Accent(AccentColor.Cobalt), AccentChoice.parse("cobalt"))
        assertEquals(AccentChoice.Wallpaper, AccentChoice.parse("wallpaper"))
        AccentColor.entries.forEach { assertEquals(AccentChoice.Accent(it), AccentChoice.parse(it.id)) }
    }

    @Test
    fun `unknown values fall back to parchment`() {
        listOf("zinc", "Cobalt", "", null).forEach {
            assertEquals(AccentChoice.Accent(AccentColor.Parchment), AccentChoice.parse(it))
        }
    }

    @Test
    fun `wallpaper comes first`() {
        assertEquals(AccentChoice.Wallpaper, AccentChoice.entries.first())
        assertEquals(AccentColor.entries.size + 1, AccentChoice.entries.size)
    }

    /** The hand-written Parchment scheme the app shipped before accents, per role; null where 09b maps a different token. */
    private val previousLight = mapOf<String, Long>(
        "primary" to 0xFF896734, "onPrimary" to 0xFFFBF6EF, "primaryContainer" to 0xFFF0E3D1, "onPrimaryContainer" to 0xFF473315,
        "secondary" to 0xFF7A7671, "background" to 0xFFF9F8F6, "onBackground" to 0xFF161512,
        "surface" to 0xFFF9F8F6, "onSurface" to 0xFF161512, "onSurfaceVariant" to 0xFF7A7671,
        "surfaceContainerLowest" to 0xFFFDFDFC, "surfaceContainerLow" to 0xFFF7F5F3, "surfaceContainer" to 0xFFF3F1EF,
        "surfaceContainerHigh" to 0xFFEBE9E5, "surfaceContainerHighest" to 0xFFE4E1DD,
        "outline" to 0xFFB5B0A9, "outlineVariant" to 0xFFE4E1DD,
    )

    private val previousDark = mapOf<String, Long>(
        "primary" to 0xFFC69853, "primaryContainer" to 0xFF564225, "onPrimaryContainer" to 0xFFF3E4CE,
        "secondary" to 0xFFA7A4A0, "background" to 0xFF110F0C, "onBackground" to 0xFFFAFAF9,
        "surface" to 0xFF110F0C, "onSurface" to 0xFFFAFAF9, "onSurfaceVariant" to 0xFFA7A4A0,
        "surfaceContainerLowest" to 0xFF0C0B09, "surfaceContainerLow" to 0xFF161410, "surfaceContainer" to 0xFF191613,
        "surfaceContainerHigh" to 0xFF28251F, "surfaceContainerHighest" to 0xFF302C27,
        "outline" to 0xFF55504A, "outlineVariant" to 0xFF2D2A25,
    )

    @Test
    fun `parchment matches the previous light colours`() = assertMatches(previousLight, accentColorScheme(AccentColor.Parchment, dark = false))

    @Test
    fun `parchment matches the previous dark colours`() = assertMatches(previousDark, accentColorScheme(AccentColor.Parchment, dark = true))

    @Test
    fun `cobalt tints surfaces blue`() {
        val scheme = accentColorScheme(AccentColor.Cobalt, dark = false)
        assertEquals(Color(0xFF2563EB), scheme.primary)
        assertEquals(Color(0xFFF6F7F9), scheme.background)
        assertEquals(Color(0xFFFCFCFD), scheme.surfaceContainerLowest)
    }

    @Test
    fun `dark uses the dark tokens`() {
        assertEquals(Color(0xFF3B82F6), accentColorScheme(AccentColor.Cobalt, dark = true).primary)
        assertEquals(Color(0xFF0B0D11), accentColorScheme(AccentColor.Cobalt, dark = true).background)
    }

    /** Token roles match exactly; derived roles within 2 per channel, which no one can see. */
    private fun assertMatches(previous: Map<String, Long>, scheme: ColorScheme) {
        val roles = mapOf(
            "primary" to scheme.primary, "onPrimary" to scheme.onPrimary,
            "primaryContainer" to scheme.primaryContainer, "onPrimaryContainer" to scheme.onPrimaryContainer,
            "secondary" to scheme.secondary, "background" to scheme.background, "onBackground" to scheme.onBackground,
            "surface" to scheme.surface, "onSurface" to scheme.onSurface, "onSurfaceVariant" to scheme.onSurfaceVariant,
            "surfaceContainerLowest" to scheme.surfaceContainerLowest, "surfaceContainerLow" to scheme.surfaceContainerLow,
            "surfaceContainer" to scheme.surfaceContainer, "surfaceContainerHigh" to scheme.surfaceContainerHigh,
            "surfaceContainerHighest" to scheme.surfaceContainerHighest,
            "outline" to scheme.outline, "outlineVariant" to scheme.outlineVariant,
        )
        for ((role, expected) in previous) {
            val actual = roles.getValue(role).toArgb()
            val distance = (0..16 step 8).maxOf { abs((actual shr it and 0xFF) - (expected.toInt() shr it and 0xFF)) }
            assertTrue("$role: ${"%08X".format(actual)} vs ${"%08X".format(expected)}", distance <= 2)
        }
    }
}
