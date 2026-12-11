package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceLayoutTest {
    @Test
    fun `returns to the menu from a panel opened there`() {
        assertEquals("menu", panelAfterClose("steps", "menu", "menu"))
    }

    @Test
    fun `closes a panel opened straight from the map`() {
        assertNull(panelAfterClose("search", null, "menu"))
    }

    @Test
    fun `closes the menu itself`() {
        assertNull(panelAfterClose("menu", "menu", "menu"))
    }

    @Test
    fun `is not aboard walking to the stop or with no transit at all`() {
        assertFalse(isAboard(null))
        assertFalse(isAboard("to-stop"))
    }

    @Test
    fun `is aboard waiting for and missing a vehicle`() {
        assertTrue(isAboard("wait"))
        assertTrue(isAboard("missed-vehicle"))
    }
}
