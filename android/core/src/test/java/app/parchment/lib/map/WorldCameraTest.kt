package app.parchment.lib.map

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldCameraTest {
    private val viewport = Viewport(454.0, 454.0, 512.0)

    @Test fun `lat lng round-trips through world units`() {
        listOf(Coordinates(40.7527, -73.9772), Coordinates(-33.86, 151.21), Coordinates(0.0, 0.0), Coordinates(85.0, 179.9)).forEach { c ->
            val back = coordinatesOf(worldOf(c.lat, c.lng))
            assertEquals(c.lat, back.lat, 1e-9)
            assertEquals(c.lng, back.lng, 1e-9)
        }
        assertEquals(WorldPoint(0.5, 0.5), worldOf(0.0, 0.0))
    }

    @Test fun `screen and world conversions invert at z17`() {
        val camera = WorldCamera.centredOn(40.7527, -73.9772, 17.3)
        val point = worldOf(40.7536, -73.9832)
        val screen = camera.screenOf(point, viewport)
        val back = camera.worldAt(screen, viewport)
        assertEquals(point.x, back.x, 1e-12)
        assertEquals(point.y, back.y, 1e-12)
        assertEquals(ScreenPoint(227.0, 227.0), camera.screenOf(WorldPoint(camera.x, camera.y), viewport))
    }

    @Test fun `panning moves content with the finger`() {
        val camera = WorldCamera.centredOn(40.75, -73.98, 15.0)
        val point = worldOf(40.751, -73.981)
        val before = camera.screenOf(point, viewport)
        val after = camera.panned(30.0, -12.0, viewport).screenOf(point, viewport)
        assertEquals(before.x + 30, after.x, 1e-6)
        assertEquals(before.y - 12, after.y, 1e-6)
    }

    @Test fun `zooming keeps the anchor fixed`() {
        val camera = WorldCamera.centredOn(40.75, -73.98, 14.2)
        val anchor = ScreenPoint(100.0, 340.0)
        val under = camera.worldAt(anchor, viewport)
        val zoomed = camera.zoomedAbout(15.7, anchor, viewport)
        assertEquals(15.7, zoomed.zoom, 0.0)
        val screen = zoomed.screenOf(under, viewport)
        assertEquals(anchor.x, screen.x, 1e-6)
        assertEquals(anchor.y, screen.y, 1e-6)
    }

    @Test fun `zoom clamps to the range and x wraps the antimeridian`() {
        assertEquals(18.0, WorldCamera(0.5, 0.5, 15.0).zoomedAbout(25.0, ScreenPoint(227.0, 227.0), viewport).zoom, 0.0)
        assertEquals(2.0, WorldCamera(0.5, 0.5, 3.0).zoomedAbout(-1.0, ScreenPoint(227.0, 227.0), viewport).zoom, 0.0)
        val wrapped = WorldCamera(0.999, 0.5, 2.0).panned(-0.01 * 512 * 4 * 2, 0.0, viewport)
        assertTrue(wrapped.x in 0.0..0.1)
    }

    @Test fun `a point across the antimeridian draws beside the camera`() {
        val camera = WorldCamera.centredOn(0.0, 179.99, 10.0)
        val screen = camera.screenOf(worldOf(0.0, -179.99), viewport)
        assertTrue(screen.x > 227 && screen.x < 454 * 20)
    }

    @Test fun `fit frames every point`() {
        val points = listOf(Coordinates(40.7527, -73.9772), Coordinates(40.7306, -73.9866), Coordinates(40.7484, -73.9857))
        val camera = fitCamera(points, viewport, 40.0)!!
        points.forEach {
            val s = camera.screenOf(worldOf(it.lat, it.lng), viewport)
            assertTrue("$s", s.x in 39.9..414.1 && s.y in 39.9..414.1)
        }
        assertEquals(16.0, fitCamera(listOf(points[0]), viewport, 40.0)!!.zoom, 0.0)
    }

    @Test fun `zoom words`() {
        assertEquals(ZoomWord.Street, zoomWord(17.0))
        assertEquals(ZoomWord.Neighbourhood, zoomWord(14.0))
        assertEquals(ZoomWord.City, zoomWord(11.0))
        assertEquals(ZoomWord.Region, zoomWord(5.0))
    }
}
