package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.directions.CURRENT_LOCATION_ID
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.SelectedMode
import app.parchment.types.Waypoint
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeRoamTest {
    private fun puckAt(s: Double, snapped: Boolean = true, speed: Double = 12.0) =
        PuckState(Coordinates(0.0, 0.0), bearing = 0.0, s = s, speed = speed, snapped = snapped, stepIndex = 0, estimated = false)

    @Test
    fun `maps street modes and rejects the rest`() {
        assertEquals(FreeMode.Cycling, freeModeFor("biking"))
        assertEquals(FreeMode.Walking, freeModeFor("walking"))
        assertNull(freeModeFor("transit"))
    }

    @Test
    fun `looks further ahead the faster the mode`() {
        val from = Coordinates(35.0, -80.0)
        assertEquals(3000.0, distanceMeters(from, horizonTarget(from, 90.0, FreeMode.Driving)), 10.0)
        assertEquals(500.0, distanceMeters(from, horizonTarget(from, 90.0, FreeMode.Walking)), 10.0)
    }

    @Test
    fun `the path's turns no longer pull the camera in`() {
        val planned = buildNavRoute(listOf(cityDrive()))
        val ahead = buildNavRoute(listOf(horizonSegment(cityDrive(), FreeMode.Driving)))
        fun frame(route: NavRoute) =
            frameCamera(FramingInput(route, puckAt(560.0), CameraMode.Follow3d, BearingMode.Straight, "driving", visibleHeight = 800.0))
        assertTrue(frame(planned).secondsToManeuver < Double.POSITIVE_INFINITY)
        assertEquals(Double.POSITIVE_INFINITY, frame(ahead).secondsToManeuver, 0.0)
        assertEquals(planned.steps.size, ahead.steps.size)
    }

    private val horizon = buildNavRoute(listOf(cityDrive()))

    @Test
    fun `replans near the end of the path or once off it`() {
        assertFalse(needsHorizon(horizon, puckAt(200.0), FreeMode.Driving))
        assertTrue(needsHorizon(horizon, puckAt(600.0), FreeMode.Driving))
        assertTrue(needsHorizon(horizon, puckAt(200.0, snapped = false), FreeMode.Driving))
        assertTrue(needsHorizon(null, null, FreeMode.Driving))
    }

    @Test
    fun `replans when the mode changes`() {
        assertTrue(needsHorizon(horizon, puckAt(200.0), FreeMode.Walking))
    }

    @Test
    fun `builds a followable line with no road on it`() {
        val route = buildNavRoute(listOf(straightSegment(Coordinates(35.0, -80.0), 0.0, FreeMode.Walking)))
        assertEquals(500.0, route.length, 10.0)
        assertEquals(emptyList<NavStep>(), route.steps)
    }

    @Test
    fun `carries the speed limit and nothing about an end`() {
        val progress = roamProgress(horizon, puckAt(100.0))
        assertEquals(50.0, progress.speedLimitKmh)
        assertNull(progress.next)
        assertEquals(0.0, progress.remainingMeters, 0.0)
        assertNull(roamProgress(horizon, puckAt(100.0, snapped = false)).speedLimitKmh)
    }

    private fun crossing(startDistance: Double) = RouteHazard("rail_crossing", "high", startDistance, coordinate = Coordinates(35.23, -80.84))

    @Test
    fun `raises a hazard once even when the path is replanned`() {
        val watch = HazardWatch()
        val first = buildNavRoute(listOf(cityDrive().copy(hazards = listOf(crossing(250.0)))))
        val replanned = buildNavRoute(listOf(cityDrive().copy(hazards = listOf(crossing(150.0)))))
        assertEquals("rail_crossing", watch.update(first, puckAt(200.0))?.hazard?.kind)
        assertNull(watch.update(first, puckAt(210.0)))
        assertNull(watch.update(replanned, puckAt(100.0)))
    }

    @Test
    fun `stays quiet off the path`() {
        val route = buildNavRoute(listOf(cityDrive().copy(hazards = listOf(crossing(250.0)))))
        assertNull(HazardWatch().update(route, puckAt(200.0, snapped = false)))
    }

    private val from = Coordinates(40.7, -73.99)
    private val to = Coordinates(40.7005, -73.99)

    @Test
    fun `counts the distance moved while under way`() {
        assertEquals(distanceMeters(from, to), odometerAdvance(from, to, 5.0), 1e-9)
    }

    @Test
    fun `counts nothing while idling or before the first position`() {
        assertEquals(0.0, odometerAdvance(from, to, 0.5), 0.0)
        assertEquals(0.0, odometerAdvance(null, to, 5.0), 0.0)
    }

    private val here = Waypoint(from, Place(id = CURRENT_LOCATION_ID))

    @Test
    fun `offers free roam from the current location with nothing else set`() {
        assertEquals(FreeMode.Cycling, freeRoamMode(listOf(here, Waypoint()), "cycling"))
        assertEquals(FreeMode.Driving, freeRoamMode(listOf(here, Waypoint()), SelectedMode.MULTI))
        assertNull(freeRoamMode(listOf(here, Waypoint(to)), "walking"))
        assertNull(freeRoamMode(listOf(Waypoint(from), Waypoint()), "walking"))
        assertNull(freeRoamMode(listOf(here, Waypoint()), "transit"))
    }

    private val at = Instant.parse("2026-12-07T12:00:00Z")
    private val fresh = buildJsonObject {
        put("mode", "driving")
        put("duration", 120.0)
        put("distance", 900.0)
        putJsonArray("geometry") {
            addJsonObject { put("lat", from.lat); put("lng", from.lng) }
            addJsonObject { put("lat", to.lat); put("lng", to.lng) }
        }
    }

    @Test
    fun `a picked place becomes a one-leg trip ending there`() {
        val end = roamDestination(AddedStop("Cafe", to), placeId = "node/1")
        val segment = roamSegment(fresh, FreeMode.Cycling, at, end)
        assertEquals("cycling", segment.mode)
        assertEquals(listOf(from, to), segment.geometry)
        assertEquals(at.plusSeconds(120), segment.endTime)
        assertEquals("Cafe", legDestination(listOf(segment)))
        assertEquals("node/1", ((segment.end?.get("place") as JsonObject)["id"] as JsonPrimitive).content)
        val trip = roamTrip(listOf(segment), FreeMode.Cycling, at)
        assertEquals(listOf(segment), legSegments(trip, 0))
        assertEquals(900.0, trip.totalDistance, 0.0)
    }

    @Test
    fun `a destination without a place leaves the place out`() {
        assertNull(roamDestination(AddedStop("Dropped pin", to), placeId = null)["place"])
    }
}
