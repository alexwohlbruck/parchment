package app.parchment.lib.timeline

import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.LocationHistorySegment
import app.parchment.types.LocationHistoryStation
import app.parchment.types.LocationHistoryTransitLeg
import app.parchment.types.LocationHistoryTransitLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineRideTest {
    private val a = Coordinates(40.684, -73.9776)
    private val b = Coordinates(40.6773, -73.9831)
    private val c = Coordinates(40.6604, -73.998)

    private fun leg(line: String, color: String?, from: String, to: String, geometry: List<Coordinates>) = LocationHistoryTransitLeg(
        LocationHistoryTransitLine(line, color, null, "subway"),
        LocationHistoryStation(from, geometry.first()),
        LocationHistoryStation(to, geometry.last()),
        "s",
        "e",
        geometry,
    )

    private fun segment(legs: List<LocationHistoryTransitLeg>) =
        LocationHistorySegment("g", "transit", "s", "e", 60.0, 1000.0, listOf(a, b, c), transitLegs = legs)

    @Test
    fun `runs from the first boarding stop to the last alighting stop`() {
        val ride = TimelineRide.of(segment(listOf(leg("R", "FCCC0A", "Atlantic Av", "Union St", listOf(a, b)), leg("D", null, "Union St", "25 St", listOf(b, c)))))!!
        assertEquals("Atlantic Av", ride.from)
        assertEquals("25 St", ride.to)
        assertEquals("R, D", ride.lineNames)
    }

    @Test
    fun `a trip without legs is no ride`() {
        assertNull(TimelineRide.of(segment(emptyList())))
    }

    @Test
    fun `the drawing has one ride per leg in its line's colour`() {
        val legs = listOf(leg("R", "FCCC0A", "x", "y", listOf(a, b)), leg("D", null, "y", "z", listOf(c)))
        val drawing = TimelineDrawing.of(listOf(LocationHistoryEntry.Segment(segment(legs))))
        assertEquals(listOf(TimelineDrawing.Ride("FCCC0A", listOf(a, b))), drawing.rides)
    }
}
