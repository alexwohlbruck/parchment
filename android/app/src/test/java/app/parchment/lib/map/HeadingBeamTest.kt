package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadingBeamTest {
    @Test
    fun `fans wider as the compass doubts`() {
        assertEquals(1.0, beamSpread(null), 1e-9)
        assertEquals(2.4, beamSpread(-1.0), 1e-9)
        assertEquals(0.55, beamSpread(5.0), 1e-9)
        assertEquals(1.475, beamSpread(35.0), 1e-9)
        assertEquals(2.4, beamSpread(90.0), 1e-9)
    }

    @Test
    fun `redraws only past a degree or a visible spread change`() {
        assertTrue(beamMoved(null, 10.0 to 1.0))
        assertFalse(beamMoved(359.6 to 1.0, 0.2 to 1.01))
        assertTrue(beamMoved(359.6 to 1.0, 0.8 to 1.0))
        assertTrue(beamMoved(10.0 to 1.0, 10.0 to 1.05))
    }
}
