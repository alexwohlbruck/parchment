package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotaryZoomTest {
    @Test fun `a crown zooms in proportion to its pixels`() {
        assertEquals(0.25, RotaryZoom.delta(100f, 400f, lowRes = false), 1e-9)
        assertEquals(-1.5, RotaryZoom.delta(-600f, 400f, lowRes = false), 1e-9)
    }

    @Test fun `a bezel detent is half a level either way`() {
        assertEquals(0.5, RotaryZoom.delta(37f, 400f, lowRes = true), 0.0)
        assertEquals(-0.5, RotaryZoom.delta(-240f, 400f, lowRes = true), 0.0)
        assertEquals(0.0, RotaryZoom.delta(0f, 400f, lowRes = true), 0.0)
    }

    @Test fun `whole levels crossed and range ends`() {
        assertEquals(0, RotaryZoom.levelsCrossed(12.2, 12.9))
        assertEquals(1, RotaryZoom.levelsCrossed(12.9, 13.1))
        assertEquals(2, RotaryZoom.levelsCrossed(14.1, 12.9))
        assertTrue(RotaryZoom.hitEnd(17.8, 18.0))
        assertFalse(RotaryZoom.hitEnd(18.0, 18.0))
        assertTrue(RotaryZoom.hitEnd(2.3, 2.0))
    }
}
