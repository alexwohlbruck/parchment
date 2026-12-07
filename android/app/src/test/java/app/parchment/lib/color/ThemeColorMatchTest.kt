package app.parchment.lib.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeColorMatchTest {
    @Test fun `snaps a colour to the nearest hue on the wheel`() {
        assertEquals(ThemeColor.Cobalt, closestThemeColor("hsl(238, 80%, 50%)"))
        assertEquals(ThemeColor.Magenta, closestThemeColor("hsl(355, 70%, 50%)"))
        assertEquals(ThemeColor.Compass, closestThemeColor("hsl(20, 70%, 50%)"))
        assertEquals(ThemeColor.Forest, closestThemeColor("#16a34a"))
    }

    @Test fun `greys match by saturation`() {
        assertEquals(ThemeColor.Parchment, closestThemeColor("#808080"))
        assertEquals(ThemeColor.Ink, closestThemeColor("hsl(200, 15%, 50%)"))
    }

    @Test fun `unparseable or missing input is cobalt`() {
        assertEquals(ThemeColor.Cobalt, closestThemeColor(null))
        assertEquals(ThemeColor.Cobalt, closestThemeColor(""))
        assertEquals(ThemeColor.Cobalt, closestThemeColor("oklch(0.5 0.1 200)"))
    }
}
