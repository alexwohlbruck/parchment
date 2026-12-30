package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceFollowTest {
    private val route = buildNavRoute(listOf(cityDrive()))

    private fun puckAt(s: Double) = PuckState(pointAt(route, s), bearingAt(route, s), s, 25.0, snapped = true, stepIndex = stepIndexAt(route, s), estimated = false)

    /** Settles the camera at [s] by stepping a few seconds of frames there. */
    private fun GuidanceFollowCamera.settle(s: Double, from: Long = 0): FollowFrame {
        var frame: FollowFrame? = null
        for (i in 0..200) {
            val puck = puckAt(s)
            frame = frame(route, puck, puck.position, CameraMode.Follow3d, BearingMode.Straight, 700.0, null, from + i * 50L, 0.05)
        }
        return frame!!
    }

    @Test
    fun `zooming in keeps following, at the framing plus the offset`() {
        val plain = GuidanceFollowCamera().settle(100.0)
        val zoomed = GuidanceFollowCamera().apply { nudgeZoom(1.0) }.settle(100.0)
        assertEquals(plain.zoom + 1, zoomed.zoom, 0.05)
        assertEquals(plain.bearing, zoomed.bearing, 0.01)
        assertEquals(plain.at, zoomed.at)
    }

    @Test
    fun `the zoom buttons' offset still closes in on a turn`() {
        val camera = GuidanceFollowCamera().apply { nudgeZoom(-1.0) }
        val cruising = camera.settle(100.0)
        val atTurn = camera.settle(560.0, from = 20_000)
        assertTrue("${atTurn.zoom} > ${cruising.zoom}", atTurn.zoom > cruising.zoom + 0.3)
    }

    @Test
    fun `the offset is bounded`() {
        val camera = GuidanceFollowCamera()
        repeat(10) { camera.nudgeZoom(1.0) }
        assertEquals(MAX_FOLLOW_ZOOM_OFFSET, camera.zoomOffset, 0.0)
    }
}
