package app.parchment.lib.streetview

import app.parchment.lib.geo.bearingDeg
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StreetViewTest {
    private val uptown = Coordinates(35.2271, -80.8431)

    @Test fun `the cone closes on the position through 17 arc points about 64 m out`() {
        val cone = pegmanCone(Pegman(uptown, 90.0, 60.0))
        assertEquals(19, cone.size)
        assertEquals(uptown, cone.first())
        assertEquals(uptown, cone.last())
        assertEquals(60.0, bearingDeg(uptown, cone[1]), 0.01)
        assertEquals(120.0, bearingDeg(uptown, cone[17]), 0.01)
        assertEquals(63.7, app.parchment.lib.geo.haversineMeters(uptown.lat, uptown.lng, cone[9].lat, cone[9].lng), 0.2)
    }

    @Test fun `the destination point heads north and east as asked`() {
        val north = destinationPoint(uptown, 0.00001, 0.0)
        assertTrue(north.lat > uptown.lat)
        assertEquals(uptown.lng, north.lng, 1e-9)
        assertTrue(destinationPoint(uptown, 0.00001, 90.0).lng > uptown.lng)
    }

    @Test fun `zoom and field of view convert both ways, 60 degrees at rest`() {
        assertEquals(60.0, verticalFov(0.0), 1e-9)
        assertEquals(2.0, zoomForFov(verticalFov(2.0)), 1e-9)
        assertEquals(8.25, verticalFov(MAX_ZOOM), 0.01)
        assertEquals(0.0, zoomForFov(90.0), 0.0)
    }

    @Test fun `a computed rotation faces the camera where its compass says`() {
        val r = Rotation.angleAxis(listOf(1.287872297875, 1.0445401770793, -0.98319856711244))
        val (heading, pitch) = headingPitch(r.inverse(Vec3(0.0, 0.0, 1.0)))
        assertEquals(284.66, heading, 1.0)
        assertTrue(abs(pitch) < 10)
        val (compassHeading, level) = headingPitch(Rotation.compass(90.0).inverse(Vec3(0.0, 0.0, 1.0)))
        assertEquals(90.0, compassHeading, 1e-9)
        assertEquals(0.0, level, 1e-9)
    }

    @Test fun `projects the centre ray, frame edges and a distorted point per camera type`() {
        val pano = CameraModel(CameraType.Spherical, 0.5, 0.0, 0.0, 8000, 4000)
        assertEquals(0.5 to 0.5, pano.project(Vec3(0.0, 0.0, 1.0)))
        assertEquals(0.75, pano.project(Vec3(1.0, 0.0, 0.0))!!.first, 1e-9)
        assertEquals(0.0, pano.project(Vec3(0.0, -1.0, 0.0))!!.second, 1e-9)
        val photo = CameraModel(CameraType.Perspective, 0.75, -0.0045, -0.0064, 4080, 2296)
        assertEquals(0.5 to 0.5, photo.project(Vec3(0.0, 0.0, 1.0)))
        assertNull(photo.project(Vec3(0.0, 0.0, -1.0)))
        assertNull(photo.project(Vec3(5.0, 0.0, 1.0)))
        val (u, _) = photo.project(Vec3(0.2, 0.0, 1.0))!!
        assertEquals(0.5 + 0.75 * (1 - 0.0045 * 0.04 - 0.0064 * 0.0016) * 0.2, u, 1e-9)
        val fisheye = CameraModel(CameraType.Fisheye, 0.3, 0.0, 0.0, 1000, 1000)
        assertEquals(0.5 to 0.5, fisheye.project(Vec3(0.0, 0.0, 1.0)))
        assertEquals(0.5 + 0.3 * Math.PI / 4, fisheye.project(Vec3(1.0, 0.0, 1.0))!!.first, 1e-9)
    }

    @Test fun `a view ray through the centre is the view's heading and pitch`() {
        val (h, p) = headingPitch(viewRay(StreetView(350.0, 10.0, 0.0), 0.5, 0.0, 0.0))
        assertEquals(350.0, h, 1e-9)
        assertEquals(10.0, p, 1e-9)
        assertTrue(headingPitch(viewRay(StreetView(0.0, 0.0, 0.0), 1.0, 0.0, -1.0)).second < -29)
    }

    @Test fun `keeps a photo's view inside its frame and a panorama's pitch within 85`() {
        val photo = CameraModel(CameraType.Perspective, 0.75, 0.0, 0.0, 4080, 2296)
        val clamped = clampView(StreetView(200.0, 40.0, 0.0), photo, 90.0, 0.5)
        assertTrue(abs(angleDelta(90.0, clamped.heading)) < 30)
        assertTrue(clamped.pitch < 40)
        val pano = CameraModel(CameraType.Spherical, 0.5, 0.0, 0.0, 2, 1)
        assertEquals(StreetView(10.0, 85.0, 0.0), clampView(StreetView(370.0, 90.0, -1.0), pano, 0.0, 0.5))
    }

    @Test fun `names the heading, wrapping round north`() {
        assertEquals("north", headingWord(350.0))
        assertEquals("northeast", headingWord(44.0))
        assertEquals("west", headingWord(-90.0))
    }

    @Test fun `taps move to the nearest image in the sector, never the sky or one underfoot`() {
        val ahead = StreetNeighbour("ahead", Coordinates(uptown.lat + 0.0001, uptown.lng))
        val further = StreetNeighbour("further", Coordinates(uptown.lat + 0.0002, uptown.lng))
        val beside = StreetNeighbour("beside", Coordinates(uptown.lat, uptown.lng + 0.0001))
        val underfoot = StreetNeighbour("underfoot", Coordinates(uptown.lat + 0.000001, uptown.lng))
        val candidates = listOf(further, beside, underfoot, ahead)
        assertEquals(ahead, tapTarget(uptown, 10.0, -20.0, candidates, "here"))
        assertEquals(beside, tapTarget(uptown, 80.0, -20.0, candidates, "here"))
        assertNull(tapTarget(uptown, 0.0, 5.0, candidates, "here"))
        assertNull(tapTarget(uptown, 180.0, -20.0, candidates, "here"))
        assertEquals(listOf(0.0, 90.0), moveSectors(uptown, candidates, "here").map { it.first })
    }

    @Test fun `replaces an open street view, and turns the coverage on only when it was off`() {
        assertTrue(replacesRoute(streetViewOpen = true))
        assertFalse(replacesRoute(streetViewOpen = false))
        assertTrue(autoEnablesCoverage(coverageVisible = false))
        assertFalse(autoEnablesCoverage(coverageVisible = true))
    }

    @Test fun `shows the control as its setting says, and never without Mapillary`() {
        assertEquals(ControlVisibility.WhileActive, ControlVisibility.from(null, tablet = false))
        assertEquals(ControlVisibility.Always, ControlVisibility.from(null, tablet = true))
        assertTrue(streetViewControlShown(ControlVisibility.Always, hasLayer = true, coverageVisible = false))
        assertFalse(streetViewControlShown(ControlVisibility.Always, hasLayer = false, coverageVisible = true))
        assertFalse(streetViewControlShown(ControlVisibility.WhileActive, hasLayer = true, coverageVisible = false))
        assertTrue(streetViewControlShown(ControlVisibility.WhileActive, hasLayer = true, coverageVisible = true))
        assertFalse(streetViewControlShown(ControlVisibility.Never, hasLayer = true, coverageVisible = true))
    }

    @Test fun `caches previews by the point to a metre, dropping the least recently used`() {
        assertEquals(previewKey(Coordinates(35.227101, -80.843104)), previewKey(Coordinates(35.2271014, -80.8431041)))
        val lru = Lru<String, Int>(2)
        lru["a"] = 1
        lru["b"] = 2
        lru["a"]
        lru["c"] = 3
        assertTrue(lru.containsKey("a"))
        assertFalse(lru.containsKey("b"))
    }

    @Test fun `opening frames the map at street level and stepping keeps the zoom`() {
        assertEquals(17.0, STREET_LEVEL_ZOOM, 0.0)
        assertEquals(17.0, streetMapZoom(3.0, opening = true), 0.0)
        assertEquals(18.5, streetMapZoom(18.5, opening = true), 0.0)
        assertEquals(15.0, streetMapZoom(15.0, opening = false), 0.0)
    }
}
