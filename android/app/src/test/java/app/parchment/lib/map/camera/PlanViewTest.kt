package app.parchment.lib.map.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanViewTest {
    @Test
    fun `renders as a globe below zoom 12 and never on a flat projection`() {
        assertTrue(globeRendersAt(true, 11.9))
        assertFalse(globeRendersAt(true, 12.0))
        assertFalse(globeRendersAt(false, 3.0))
    }

    @Test
    fun `shows a sphere only below zoom 6`() {
        assertTrue(sphereVisibleAt(true, 5.9))
        assertFalse(sphereVisibleAt(true, 6.0))
        assertFalse(sphereVisibleAt(false, 2.0))
    }

    @Test
    fun `tolerates the hair of pitch an eased animation settles on`() {
        assertTrue(isTopDown(0.0, false))
        assertTrue(isTopDown(-0.0005, false))
        assertFalse(isTopDown(0.01, false))
    }

    @Test
    fun `is never top-down on the globe`() {
        assertFalse(isTopDown(0.0, true))
    }

    @Test
    fun `puts far four times near, scaled by the view height`() {
        val planes = planClipPlanes(ORTHO_FOV, 800.0)
        assertEquals(4.0, planes.farZ / planes.nearZ, 1e-9)
        assertEquals(45836.6, planes.nearZ, 0.5)
        assertEquals(planes.nearZ * 2, planClipPlanes(ORTHO_FOV, 1600.0).nearZ, 1e-6)
    }

    @Test
    fun `fades from solid when flat to nothing at 8 degrees either way`() {
        assertEquals(1.0, roofEdgeOpacity(0.0), 0.0)
        assertEquals(0.5, roofEdgeOpacity(4.0), 0.0)
        assertEquals(0.75, roofEdgeOpacity(-2.0), 0.0)
        assertEquals(0.0, roofEdgeOpacity(8.0), 0.0)
        assertEquals(0.0, roofEdgeOpacity(45.0), 0.0)
    }

    @Test
    fun `quantises to two decimals`() {
        assertEquals(0.85, roofEdgeOpacity(1.234), 0.0)
    }
}
