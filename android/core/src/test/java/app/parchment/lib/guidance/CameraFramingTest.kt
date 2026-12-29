package app.parchment.lib.guidance

import app.parchment.lib.guidance.VoiceFixtures.cityDrive
import app.parchment.lib.guidance.VoiceFixtures.polyline
import app.parchment.lib.guidance.VoiceFixtures.puckAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CameraFramingTest {
    private val straight = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 5000.0))))
    private val city = buildNavRoute(listOf(cityDrive()))

    private fun frame(
        route: NavRoute,
        s: Double,
        speed: Double,
        mode: CameraMode = CameraMode.Follow3d,
        bearingMode: BearingMode = BearingMode.Straight,
        travelMode: String = "driving",
        facing: FacingPull? = null,
    ) = frameCamera(FramingInput(route, puckAt(route, s, speed), mode, bearingMode, travelMode, visibleHeight = 600.0, facing = facing))

    @Test
    fun `shows more road at highway speed than in town`() {
        assertTrue(frame(straight, 1000.0, 30.0).zoom < frame(straight, 1000.0, 10.0).zoom - 0.5)
    }

    @Test
    fun `a stop at a light does not zoom all the way in`() {
        assertTrue(abs(frame(city, 300.0, 0.0).zoom - frame(city, 300.0, 10.0).zoom) < 0.5)
    }

    @Test
    fun `zooms in and flattens smoothly approaching a turn`() {
        val far = frame(city, 300.0, 12.0)
        val near = frame(city, 560.0, 12.0)
        val nearer = frame(city, 590.0, 12.0)
        assertTrue(near.zoom > far.zoom)
        assertTrue(nearer.zoom >= near.zoom)
        assertTrue(near.pitch < far.pitch)
        assertTrue(nearer.pitch < near.pitch)
    }

    @Test
    fun `framing eases in without a jump at the edge of the maneuver zone`() {
        val samples = (0 until 60).map { frame(city, 300.0 + it * 5, 12.0).zoom }
        assertTrue(samples.zipWithNext { a, b -> abs(b - a) }.max() < 0.15)
    }

    @Test
    fun `north up keeps the map north and centres the puck`() {
        val north = frame(city, 800.0, 12.0, mode = CameraMode.NorthUp)
        assertEquals(0.0, north.bearing, 0.0)
        assertEquals(0.0, north.pitch, 0.0)
        assertEquals(0.5, north.focal, 0.0)
    }

    @Test
    fun `look ahead turns toward the upcoming bend, within its clamp`() {
        val lookAhead = frame(city, 570.0, 12.0, bearingMode = BearingMode.LookAhead)
        val straightOn = frame(city, 570.0, 12.0)
        val delta = angleDelta(straightOn.bearing, lookAhead.bearing)
        assertTrue(delta > 10)
        assertTrue(abs(delta) <= 45)
    }

    @Test
    fun `look ahead follows the actual course while departing and rerouting`() {
        for (loose in listOf(true, false)) {
            val puck = puckAt(city, 570.0, 12.0).copy(snapped = loose, loose = loose, bearing = 270.0)
            val view = frameCamera(FramingInput(city, puck, CameraMode.Follow3d, BearingMode.LookAhead, "driving", 600.0))
            assertEquals(270.0, view.bearing, 0.0)
            assertTrue(!view.framingManeuver)
        }
    }

    @Test
    fun `a standing walker sees the map turned the way they face, except north up`() {
        val course = frame(straight, 1000.0, 0.0, travelMode = "walking").bearing
        val facing = FacingPull(normalizeDeg(course + 120), 1.0)
        assertEquals(facing.bearing, frame(straight, 1000.0, 0.0, travelMode = "walking", facing = facing).bearing, 1e-6)
        val half = frame(straight, 1000.0, 0.0, travelMode = "walking", facing = facing.copy(weight = 0.5)).bearing
        assertEquals(60.0, angleDelta(course, half), 1e-6)
        assertEquals(0.0, frame(straight, 1000.0, 0.0, mode = CameraMode.NorthUp, facing = facing).bearing, 0.0)
    }

    @Test
    fun `walking frames tighter than driving`() {
        assertTrue(frame(straight, 1000.0, 1.4, travelMode = "walking").zoom > frame(straight, 1000.0, 1.4).zoom)
    }

    @Test
    fun `the puck sits low on a tall phone map`() {
        assertEquals(DEFAULT_CAMERA_TUNING.focal, puckFocal(CameraMode.Follow3d, DEFAULT_CAMERA_TUNING, 700.0), 0.0)
    }

    @Test
    fun `the puck rises on a short map so the road name still fits below`() {
        val focal = puckFocal(CameraMode.HeadingUp, DEFAULT_CAMERA_TUNING, 300.0)
        assertEquals(PUCK_FOOTROOM, 300 * (1 - focal), 1e-6)
    }

    @Test
    fun `the puck is centred north up`() {
        assertEquals(0.5, puckFocal(CameraMode.NorthUp, DEFAULT_CAMERA_TUNING, 700.0), 0.0)
    }
}
