package app.parchment.lib.directions

import app.parchment.lib.text.isFuzzyMatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The permissive match that decides whether Current location heads a stop's suggestions. */
class WaypointMatchTest {
    @Test
    fun `matches the letters of a query in order`() {
        assertTrue(isFuzzyMatch("cur", "Current location"))
        assertTrue(isFuzzyMatch("cur loc", "Current location"))
        assertTrue(isFuzzyMatch("CL", "Current location"))
        assertFalse(isFuzzyMatch("bank", "Current location"))
        assertFalse(isFuzzyMatch("loc cur", "Current location"))
    }
}
