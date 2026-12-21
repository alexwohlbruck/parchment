package app.parchment.wear.lib.guidance

import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.NavRouteFixtures
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceCameraTest {
    private val route = buildNavRoute(listOf(NavRouteFixtures.cityDrive().copy(mode = "walking", edgeSegments = emptyList())))
    private val height = 225.0

    private fun puck(s: Double, bearing: Double) = PuckState(route.points[(s / 10).toInt()], bearing, s, 1.4, snapped = true, stepIndex = 0, estimated = false)

    @Test
    fun headingUpTurnsWithTheWalkAndKeepsTheDotLow() {
        val east = localCamera(route, puck(800.0, 90.0), CameraMode.HeadingUp, height)
        assertEquals(90.0, east.bearing, 1.0)
        assertTrue(east.focal > 0.5)
        assertEquals(90.0, east.heading!!, 0.0)
    }

    @Test
    fun headingUpLooksIntoTheTurnAhead() {
        val beforeTurn = localCamera(route, puck(590.0, 0.0), CameraMode.HeadingUp, height)
        assertTrue("bearing ${beforeTurn.bearing}", beforeTurn.bearing > 10.0 && beforeTurn.bearing <= 45.0)
    }

    @Test
    fun northUpStaysUprightAndCentred() {
        val camera = localCamera(route, puck(800.0, 90.0), CameraMode.NorthUp, height)
        assertEquals(0.0, camera.bearing, 0.0)
        assertEquals(0.5, camera.focal, 0.0)
    }

    @Test
    fun aMirroredTripFollowsTheCompassWithinTheModesZooms() {
        val walking = mirroredCamera(35.2, -80.8, 120.0, "walking", CameraMode.HeadingUp, height)
        assertEquals(120.0, walking.bearing, 0.0)
        assertTrue(walking.zoom in 16.5..18.5)
        assertEquals(0.0, mirroredCamera(35.2, -80.8, null, "driving", CameraMode.HeadingUp, height).bearing, 0.0)
        assertEquals(0.0, mirroredCamera(35.2, -80.8, 120.0, "walking", CameraMode.NorthUp, height).bearing, 0.0)
    }

    @Test
    fun theOverviewStartsWhereTheDotIs() {
        val line = route.points.map { listOf(it.lng, it.lat) }
        val here = Coordinates(route.points[100].lat, route.points[100].lng)
        val ahead = routeAhead(line, here)
        assertEquals(listOf(here.lng, here.lat), ahead.first())
        assertEquals(line.size - 100 + 1, ahead.size)
        assertEquals(line, routeAhead(line, null))
    }
}
