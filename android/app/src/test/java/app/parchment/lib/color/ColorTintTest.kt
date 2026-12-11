package app.parchment.lib.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

private fun luminance(hex: String): Double {
    val channels = listOf(1, 3, 5).map {
        val c = hex.substring(it, it + 2).toInt(16) / 255.0
        if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
}

private fun contrast(a: String, b: String): Double {
    val (high, low) = listOf(luminance(a), luminance(b)).sortedDescending()
    return (high + 0.05) / (low + 0.05)
}

private fun hsl(hex: String) = parseColorToHsl(hex)!!

private val CATEGORY_COLORS = listOf(
    Triple("food_and_drink", "#FF9933", "#FBCB6A"),
    Triple("education", "hsl(30, 50%, 38%)", "hsl(30, 50%, 70%)"),
    Triple("medical", "hsl(0, 90%, 60%)", "hsl(0, 70%, 70%)"),
    Triple("sport_and_leisure", "hsl(190, 75%, 38%)", "hsl(190, 60%, 70%)"),
    Triple("store", "hsl(210, 75%, 53%)", "hsl(210, 70%, 75%)"),
    Triple("arts_and_entertainment", "hsl(320, 85%, 60%)", "hsl(320, 70%, 75%)"),
    Triple("commercial_services", "hsl(250, 75%, 60%)", "hsl(260, 70%, 75%)"),
    Triple("park", "hsl(110, 70%, 28%)", "hsl(110, 55%, 65%)"),
    Triple("default", "hsl(210, 20%, 43%)", "hsl(210, 20%, 70%)"),
)

class ColorTintTest {
    @Test
    fun `accepts both colour notations the palette emits`() {
        assertNotNull(getCustomColorTint("#FF9933", TintVariant.Solid, false))
        assertNotNull(getCustomColorTint("hsl(210, 75%, 53%)", TintVariant.Solid, false))
    }

    @Test
    fun `returns null for a colour it cannot parse`() {
        assertNull(getCustomColorTint("rebeccapurple", TintVariant.Solid, false))
        assertNull(getCustomColorTint("", TintVariant.Solid, false))
    }

    @Test
    fun `keeps the source hue`() {
        val source = hsl("#1975d8")
        val tint = getCustomColorTint("#1975d8", TintVariant.Solid, false)!!
        assertTrue(abs(hsl(tint.background!!).h - source.h) < 2)
        assertTrue(abs(hsl(tint.foreground).h - source.h) < 2)
    }

    @Test
    fun `gives a light background and dark glyph, inverting in dark mode`() {
        val light = getCustomColorTint("hsl(210, 75%, 53%)", TintVariant.Solid, false)!!
        val dark = getCustomColorTint("hsl(210, 70%, 75%)", TintVariant.Solid, true)!!
        assertTrue(hsl(light.background!!).l > hsl(light.foreground).l)
        assertTrue(hsl(dark.background!!).l < hsl(dark.foreground).l)
    }

    @Test
    fun `normalises wildly different source lightnesses onto one ramp`() {
        val park = getCustomColorTint("hsl(110, 70%, 28%)", TintVariant.Solid, false)!!
        val store = getCustomColorTint("hsl(210, 75%, 53%)", TintVariant.Solid, false)!!
        assertEquals(hsl(park.background!!).l, hsl(store.background!!).l, 0.5)
    }

    @Test
    fun `leaves the ghost background to the caller`() {
        val tint = getCustomColorTint("#FF9933", TintVariant.Ghost, false)!!
        assertNull(tint.background)
        assertTrue(tint.foreground.matches(Regex("^#[0-9a-f]{6}$")))
    }

    @Test
    fun `every category colour clears the 3 to 1 non-text contrast floor in both schemes`() {
        for ((id, lightColor, darkColor) in CATEGORY_COLORS) {
            val light = getCustomColorTint(lightColor, TintVariant.Solid, false)!!
            val dark = getCustomColorTint(darkColor, TintVariant.Solid, true)!!
            assertTrue("$id light", contrast(light.background!!, light.foreground) > 3)
            assertTrue("$id dark", contrast(dark.background!!, dark.foreground) > 3)
        }
    }
}
