package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePacingTest {
    private fun motion(speed: Double = 0.0, zoom: Double = 17.0, bearingVelocity: Double = 0.0) =
        CameraMotion(speed = speed, zoom = zoom, lat = 35.0, pitch = 0.0, bearingVelocity = bearingVelocity)

    @Test
    fun `draws about once a second at a standstill`() {
        assertEquals(STILL_FRAME_MS, frameIntervalFor(motion(), 1.0), 0.0)
    }

    @Test
    fun `draws a walk far less often than a drive`() {
        val walk = frameIntervalFor(motion(speed = 1.4, zoom = 18.0), 1.0)
        val drive = frameIntervalFor(motion(speed = 13.0), 1.0)
        assertTrue(walk > drive * 2)
        assertTrue(walk <= MAX_MOVING_FRAME_MS)
    }

    @Test
    fun `draws every frame while the camera swings round`() {
        assertEquals(MIN_FRAME_MS, frameIntervalFor(motion(speed = 13.0, bearingVelocity = 90.0), 1.0), 0.0)
    }

    @Test
    fun `slides straight on at no more than 30 fps`() {
        assertEquals(MIN_PAN_FRAME_MS, frameIntervalFor(motion(speed = 30.0, zoom = 18.0), 1.0), 0.0)
    }

    @Test
    fun `spaces frames further for a coarser step`() {
        val m = motion(speed = 8.0, zoom = 16.0)
        assertEquals(frameIntervalFor(m, 1.0) * 2, frameIntervalFor(m, 2.0), 1e-6)
    }

    @Test
    fun `steps twice as far on a straight run between turns, at no more than 10 fps`() {
        val drive = motion(speed = 13.0)
        assertEquals(frameIntervalFor(drive, 1.5) * 2, frameIntervalFor(drive, 1.5, cruising = true), 1e-6)
        assertEquals(MIN_CRUISE_FRAME_MS, frameIntervalFor(motion(speed = 30.0, zoom = 18.0), 1.5, cruising = true), 0.0)
    }

    @Test
    fun `keeps full pace while the camera is still settling, cruising or not`() {
        val m = motion(speed = 13.0, bearingVelocity = 2.0)
        assertEquals(frameIntervalFor(m, 1.5), frameIntervalFor(m, 1.5, cruising = true), 0.0)
    }
}
