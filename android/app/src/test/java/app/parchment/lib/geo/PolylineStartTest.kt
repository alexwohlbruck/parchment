package app.parchment.lib.geo

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

class PolylineStartTest {
    @Test fun keepsTheVerticesWithinTheDistance() {
        val line = (0..10).map { Coordinates(35.0 + it * 0.01, -80.0) }
        assertEquals(line.take(5), polylineStart(line, 4_500.0))
        assertEquals(listOf(line.first()), polylineStart(line, 0.0))
        assertEquals(emptyList<Coordinates>(), polylineStart(emptyList(), 1_000.0))
    }
}
