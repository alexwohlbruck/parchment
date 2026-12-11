package app.parchment.lib.directions

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's trip-strip tests. */
class TripStripTest {
    private fun t(minute: Int) = Instant.parse("2026-11-11T15:00:00Z").plusSeconds(minute * 60L)
    private fun line(from: Double, to: Double, points: Int = 10) =
        (0 until points).map { i -> StripPoint(35 + i * 0.001, -80.0, from + (to - from) * i / (points - 1)) }

    private val ride = StripSegment("cycling", t(0), t(10), 600.0, distance = 1000.0, totalElevationGain = 30.0, geometry = line(200.0, 230.0))
    private val train = StripSegment("transit", t(10), t(40), 1800.0, waitSeconds = 300.0, distance = 15000.0, geometry = line(200.0, 300.0))
    private val walk = StripSegment("walking", t(40), t(50), 600.0, distance = 500.0, totalElevationGain = 5.0, geometry = line(220.0, 225.0))

    private fun assertFractions(expected: List<Double>, actual: List<Double>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertEquals(e, a, 1e-9) }
    }

    @Test
    fun `lays legs out by time, with the wait split off the end`() {
        val legs = tripStrip(listOf(ride, train, walk)).legs
        assertFractions(listOf(0.0, 0.2, 0.2, 0.2, 0.7, 0.8, 0.8, 1.0, 1.0), legs.flatMap { listOf(it.x0, it.x1, it.xEnd) })
    }

    @Test
    fun `spans the earliest start to the latest end when re-timing leaves legs out of order`() {
        val late = walk.copy(startTime = t(50), endTime = t(50))
        assertFractions(listOf(1.0, 0.0, 0.2), tripStrip(listOf(late, ride, train)).legs.map { it.x0 })
    }

    @Test
    fun `draws elevation only for the legs the traveller powers, against the same ground`() {
        val profiles = tripStrip(listOf(ride, train, walk)).profiles
        assertEquals(listOf(0, 2), profiles.map { it.index })
        val top = profiles.flatMap { p -> p.points.map { it.second } }.max()
        assertEquals(1.0, top, 0.05)
        assertTrue(profiles[1].points.maxOf { it.second } < top)
    }

    @Test
    fun `skips a walk too short to have a hill, and leaves the profile out when there's nothing to climb`() {
        val toPlatform = walk.copy(startTime = t(0), endTime = t(2), duration = 120.0, totalElevationGain = 20.0)
        val profiles = tripStrip(listOf(toPlatform, train.copy(startTime = t(2)), walk.copy(totalElevationGain = 15.0))).profiles
        assertEquals(listOf(2), profiles.map { it.index })
        assertEquals(emptyList<StripProfile>(), tripStrip(listOf(ride.copy(totalElevationGain = 3.0))).profiles)
    }

    @Test
    fun `places a hazard where it falls along its leg`() {
        val hazards = listOf(RouteHazard("steps", "high", 250.0))
        val markers = tripStrip(listOf(ride, train, walk.copy(hazards = hazards))).markers
        assertEquals(1, markers.size)
        assertEquals(2, markers[0].index)
        assertEquals("steps", markers[0].kind)
        assertEquals(0.9, markers[0].x, 0.01)
    }

    @Test
    fun `stripX follows a traveller along a leg`() {
        val segments = listOf(ride, train, walk)
        assertEquals(0.1, stripX(tripStrip(segments), segments, 0, 500.0), 1e-9)
    }

    private fun edge(start: Double, end: Double, facility: String) = RouteEdgeSegment(start, end, bikeFacility = facility)
    private val scoredRide = ride.copy(edgeSegments = listOf(edge(0.0, 300.0, "path"), edge(300.0, 500.0, "path"), edge(500.0, 1000.0, "none")))
    private val scoredWalk = walk.copy(edgeSegments = listOf(edge(0.0, 500.0, "none")))

    @Test
    fun `offers the profiles some leg of the trip can be coloured by`() {
        val all = listOf(RouteProfileType.Stress, RouteProfileType.Infrastructure, RouteProfileType.Surface, RouteProfileType.Incline)
        assertEquals(all, tripProfiles(listOf(scoredRide, train)))
        assertEquals(listOf(RouteProfileType.Surface, RouteProfileType.Incline), tripProfiles(listOf(train, scoredWalk)))
        assertEquals(emptyList<RouteProfileType>(), tripProfiles(listOf(ride, train)))
    }

    @Test
    fun `splits a leg into runs of one colour along its share of the strip`() {
        val legs = tripStrip(listOf(scoredRide, train, scoredWalk)).legs
        val runs = colorRuns(scoredRide, legs[0], RouteProfileType.Infrastructure)
        assertFractions(listOf(0.0, 0.1, 0.1, 0.2), runs.flatMap { listOf(it.x0, it.x1) })
        assertNotEquals(runs[0].color, runs[1].color)
        assertEquals(emptyList<ColorRun>(), colorRuns(scoredWalk, legs[2], RouteProfileType.Infrastructure))
    }
}

class BadgeLeadingTest {
    @Test
    fun `stays at boarding when the marker is elsewhere`() {
        assertEquals(10.0, badgeLeading(10.0, 200.0, 36.0, null)!!, 0.0)
        assertEquals(10.0, badgeLeading(10.0, 200.0, 36.0, 120.0)!!, 0.0)
    }

    @Test
    fun `slides past the marker riding it`() {
        assertEquals(20.0 + MARKER_CLEARANCE, badgeLeading(10.0, 200.0, 36.0, 20.0)!!, 0.0)
    }

    @Test
    fun `slides past a marker just short of boarding`() {
        assertEquals(5.0 + MARKER_CLEARANCE, badgeLeading(10.0, 200.0, 36.0, 5.0)!!, 0.0)
    }

    @Test
    fun `hides when the ride is too short for either side`() {
        assertEquals(null, badgeLeading(10.0, 40.0, 36.0, 25.0))
    }
}
