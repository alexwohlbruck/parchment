package app.parchment.lib.directions

import app.parchment.types.Coordinates
import app.parchment.types.Waypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaypointsTest {
    private val filled = Waypoint(Coordinates(1.0, 2.0))
    private val empty = Waypoint()

    @Test fun `fills the first empty stop, else appends one`() {
        assertEquals(0, stopToFill(listOf(empty, empty)))
        assertEquals(1, stopToFill(listOf(filled, empty, filled)))
        assertEquals(2, stopToFill(listOf(filled, filled)))
    }

    @Test fun `is multistop with more than two stops or two filled`() {
        assertFalse(isMultistop(listOf(filled, empty)))
        assertTrue(isMultistop(listOf(filled, filled)))
        assertTrue(isMultistop(listOf(empty, empty, empty)))
    }
}
