package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's timeline-position.test.ts. */
class TimelinePositionTest {
    private val anchors = listOf(TimelineAnchor(0.0, 10.0), TimelineAnchor(100.0, 50.0), TimelineAnchor(100.0, 120.0), TimelineAnchor(300.0, 220.0))

    @Test
    fun `has no height without anchors`() {
        assertNull(timelineY(emptyList(), 50.0))
    }

    @Test
    fun `interpolates between the anchors either side`() {
        assertEquals(30.0, timelineY(anchors, 50.0)!!, 1e-9)
        assertEquals(170.0, timelineY(anchors, 200.0)!!, 1e-9)
    }

    @Test
    fun `jumps across anchors that share a distance`() {
        assertEquals(49.96, timelineY(anchors, 99.9)!!, 0.005)
        assertEquals(120.05, timelineY(anchors, 100.1)!!, 0.005)
    }

    @Test
    fun `clamps to the ends`() {
        assertEquals(10.0, timelineY(anchors, -20.0)!!, 0.0)
        assertEquals(220.0, timelineY(anchors, 900.0)!!, 0.0)
    }
}
