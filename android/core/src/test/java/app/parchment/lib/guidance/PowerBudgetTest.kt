package app.parchment.lib.guidance

import app.parchment.lib.power.PowerSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerBudgetTest {
    @Test
    fun `caps the frame rate harder the deeper the saver`() {
        val (off, normal, extreme) = PowerSaver.entries.map { navPowerBudget(it).minFrameMs }
        assertEquals(0.0, off, 0.0)
        assertTrue(normal > off)
        assertTrue(extreme > normal)
    }

    @Test
    fun `forbids 3D only in extreme saver`() {
        assertTrue(navPowerBudget(PowerSaver.Normal).allow3d)
        assertFalse(navPowerBudget(PowerSaver.Extreme).allow3d)
    }

    @Test
    fun `flattens the 3D follow camera when 3D is forbidden`() {
        assertEquals(CameraMode.HeadingUp, navCameraMode(CameraMode.Follow3d, navPowerBudget(PowerSaver.Extreme)))
        assertEquals(CameraMode.NorthUp, navCameraMode(CameraMode.NorthUp, navPowerBudget(PowerSaver.Extreme)))
        assertEquals(CameraMode.Follow3d, navCameraMode(CameraMode.Follow3d, navPowerBudget(PowerSaver.Normal)))
    }
}
