package app.parchment.lib.directions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's mode-selection.test.ts. */
class ModeSelectionTest {
    @Test
    fun `turns a mode on, then off again back to every mode`() {
        val transit = toggleMode(emptyList(), "transit")
        assertEquals(listOf("transit"), transit)
        assertEquals(emptyList<String>(), toggleMode(transit, "transit"))
    }

    @Test
    fun `keeps the modes in a fixed order whatever order they were tapped in`() {
        assertEquals(listOf("biking", "transit"), toggleMode(listOf("transit"), "biking"))
    }

    @Test
    fun `plans one mode as itself and several as every mode`() {
        assertEquals("multi", plannedMode(emptyList()))
        assertEquals("biking", plannedMode(listOf("biking")))
        assertEquals("multi", plannedMode(listOf("biking", "transit")))
    }

    @Test
    fun `leaves the standing exclusions alone for every mode or a single one`() {
        assertEquals(listOf("driving"), excludedFor(emptyList(), listOf("driving")))
        assertEquals(listOf("driving"), excludedFor(listOf("transit"), listOf("driving")))
    }

    @Test
    fun `leaves out every mode not picked, bike share with the bike`() {
        assertEquals(listOf("driving"), excludedFor(listOf("biking", "transit"), emptyList()))
        assertEquals(listOf("bikeshare", "biking", "transit"), excludedFor(listOf("walking", "driving"), emptyList()).sorted())
        assertEquals(listOf("bikeshare", "biking", "driving"), excludedFor(listOf("walking", "transit"), emptyList()).sorted())
    }

    @Test
    fun `lets a pick override a standing exclusion`() {
        assertEquals(listOf("bikeshare", "biking", "rideshare"), excludedFor(listOf("driving", "transit"), listOf("driving", "rideshare")).sorted())
    }

    @Test
    fun `drops a walk the whole way unless walking was picked`() {
        assertFalse(fitsSelection(listOf("biking", "transit"), listOf("walking")))
        assertTrue(fitsSelection(listOf("biking", "transit"), listOf("walking", "transit")))
        assertTrue(fitsSelection(listOf("walking", "transit"), listOf("walking")))
        assertFalse(fitsSelection(listOf("transit", "driving"), listOf("walking")))
    }

    @Test
    fun `reads the selection from the stored mode and mix`() {
        assertEquals(listOf("walking", "transit"), modeSelection("multi", listOf("walking", "transit")))
        assertEquals(listOf("driving"), modeSelection("driving", emptyList()))
        assertEquals(emptyList<String>(), modeSelection("multi", emptyList()))
    }
}
