package app.parchment.lib.guidance

import app.parchment.lib.power.PowerSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceCameraStateTest {
    private val full = navPowerBudget(PowerSaver.Off)
    private val extreme = navPowerBudget(PowerSaver.Extreme)

    @Test
    fun `a gesture frees the camera, which resumes following 10 s after it ends`() {
        val camera = GuidanceCameraState()
        camera.gestureBegan()
        assertEquals(CameraState.Free, camera.state)
        camera.gestureEnded(1_000)
        assertFalse(camera.resumeIfDue(10_999))
        assertTrue(camera.resumeIfDue(11_000))
        assertEquals(CameraState.Following, camera.state)
        assertFalse(camera.resumeIfDue(20_000))
    }

    @Test
    fun `a new gesture restarts the wait`() {
        val camera = GuidanceCameraState()
        camera.gestureBegan()
        camera.gestureEnded(0)
        camera.gestureBegan()
        assertFalse(camera.resumeIfDue(10_000))
        camera.gestureEnded(8_000)
        assertTrue(camera.resumeIfDue(18_000))
    }

    @Test
    fun `overview stays put through gestures until resumed`() {
        val camera = GuidanceCameraState()
        camera.overview()
        camera.gestureBegan()
        camera.gestureEnded(0)
        assertFalse(camera.resumeIfDue(60_000))
        assertEquals(CameraState.Overview, camera.state)
    }

    @Test
    fun `the button resumes following before it cycles modes`() {
        val camera = GuidanceCameraState()
        camera.overview()
        assertNull(camera.pressCameraButton(CameraMode.Follow3d, full))
        assertTrue(camera.following)
        assertEquals(CameraMode.HeadingUp, camera.pressCameraButton(CameraMode.Follow3d, full))
    }

    @Test
    fun `the cycle wraps and skips 3D when the budget forbids it`() {
        assertEquals(CameraMode.Follow3d, nextCameraMode(CameraMode.NorthUp, full))
        assertEquals(CameraMode.HeadingUp, nextCameraMode(CameraMode.NorthUp, extreme))
        assertEquals(CameraMode.NorthUp, nextCameraMode(CameraMode.HeadingUp, extreme))
    }
}
