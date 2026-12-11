package app.parchment.lib.map.camera

import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's map-padding.test.ts `calculateFitPadding` cases. */
class MapPaddingTest {
    @Test fun `measures the gutters from the container`() {
        val padding = calculateFitPadding(Rect(400.0, 0.0, 560.0, 800.0), 960.0, 800.0)
        assertEquals(400.0 + 48, padding.left, 0.0)
        assertEquals(48.0, padding.right, 0.0)
        assertEquals(64.0, padding.top, 0.0)
        assertEquals(64.0, padding.bottom, 0.0)
        assertEquals(720.0 + 48, calculateFitPadding(Rect(720.0, 0.0, 560.0, 800.0), 960.0, 800.0).left, 0.0)
    }

    @Test fun `never returns a negative gutter`() {
        val padding = calculateFitPadding(Rect(-20.0, -10.0, 1000.0, 900.0), 960.0, 800.0)
        assertEquals(48.0, padding.left, 0.0)
        assertEquals(64.0, padding.top, 0.0)
    }

    @Test fun `clamps the margin to 16 through 100`() {
        val small = calculateFitPadding(Rect(0.0, 0.0, 100.0, 100.0), 100.0, 100.0)
        assertEquals(16.0, small.left, 0.0)
        val large = calculateFitPadding(Rect(0.0, 0.0, 4000.0, 4000.0), 4000.0, 4000.0)
        assertEquals(100.0, large.top, 0.0)
        assertEquals(16.0, calculateFitPadding(Rect(0.0, 0.0, 960.0, 800.0), 960.0, 800.0, tight = true).left, 0.0)
    }
}
