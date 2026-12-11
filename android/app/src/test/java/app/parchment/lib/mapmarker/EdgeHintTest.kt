package app.parchment.lib.mapmarker

import app.parchment.lib.map.camera.Rect
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's edge-hint.test.ts. */
class EdgeHintTest {
    private val area = Rect(0.0, 0.0, 400.0, 800.0)

    @Test fun `null while the point is inside`() {
        assertNull(edgeHint(Point(200.0, 400.0), area, 32.0))
        assertNull(edgeHint(Point(400.0, 800.0), area, 32.0))
    }

    @Test fun `sits on the inset edge facing the point`() {
        assertEquals(EdgeHint(368.0, 400.0, 0.0), edgeHint(Point(1000.0, 400.0), area, 32.0))
    }

    @Test fun `follows the line from the centre`() {
        val hint = edgeHint(Point(0.0, -400.0), area, 32.0)!!
        assertEquals(32.0, hint.y, 1e-9)
        assertEquals(200 - 368.0 / 4, hint.x, 1e-9)
        assertEquals(atan2(-800.0, -200.0), hint.angle, 1e-9)
    }

    @Test fun `settles in a corner for a diagonal point`() {
        val hint = edgeHint(Point(200.0 + 1680, 400.0 + 3680), area, 32.0)!!
        assertEquals(368.0, hint.x, 1e-9)
        assertEquals(768.0, hint.y, 1e-9)
    }

    @Test fun `stays above a bottom sheet`() {
        val hint = edgeHint(Point(200.0, 600.0), Rect(0.0, 0.0, 400.0, 300.0), 32.0)!!
        assertEquals(200.0, hint.x, 1e-9)
        assertEquals(268.0, hint.y, 1e-9)
    }

    @Test fun `null when the area is smaller than the inset`() {
        assertNull(edgeHint(Point(500.0, 10.0), Rect(0.0, 0.0, 400.0, 50.0), 32.0))
    }

    @Test fun `intersect clips to the overlap`() {
        assertEquals(area, intersectRect(Rect(-100.0, 0.0, 500.0, 900.0), area))
        assertEquals(0.0, intersectRect(Rect(500.0, 0.0, 10.0, 10.0), area).width, 0.0)
    }
}
