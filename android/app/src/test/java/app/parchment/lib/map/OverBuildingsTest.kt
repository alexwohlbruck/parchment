package app.parchment.lib.map

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

class OverBuildingsTest {
    @Test
    fun `writes one ground-level run per line, deltas after the first point`() {
        assertEquals(
            "~-735000000,402500000,0,1,2,0",
            groundProfile(listOf(listOf(Coordinates(40.25, -73.5), Coordinates(40.2500002, -73.4999999)))),
        )
    }

    @Test
    fun `gives each ring its own run and skips what has no length`() {
        val ring = listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 0.0000001), Coordinates(0.0, 0.0))
        assertEquals(2, groundProfile(listOf(ring, ring)).split(';').size)
        assertEquals("", groundProfile(listOf(listOf(Coordinates(0.0, 0.0)))))
    }
}
