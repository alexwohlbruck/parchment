package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringTest {
    @Test
    fun `settles on the target without overshoot, independent of frame rate`() {
        val at60 = createSpring(0.0)
        val at30 = createSpring(0.0)
        var max = 0.0
        repeat(60) { max = maxOf(max, stepSpring(at60, 1.0, 0.3, 1.0 / 60)) }
        repeat(30) { stepSpring(at30, 1.0, 0.3, 1.0 / 30) }
        assertTrue(max <= 1)
        assertTrue(at60.value > 0.95)
        assertEquals(at30.value, at60.value, 0.005)
    }

    @Test
    fun `angleDelta takes the short way round`() {
        assertEquals(20.0, angleDelta(350.0, 10.0), 0.0)
        assertEquals(-20.0, angleDelta(10.0, 350.0), 0.0)
    }

    @Test
    fun `stepAngleSpring crosses north instead of spinning the long way`() {
        val spring = createSpring(350.0)
        val seen = List(60) { stepAngleSpring(spring, 10.0, 0.2, 1.0 / 60) }
        assertTrue(seen.all { it >= 340 || it <= 10.001 })
        assertEquals(0.0, angleDelta(spring.value, 10.0), 0.5)
    }

    @Test
    fun `camera springs start on their first target, then ease toward the next`() {
        val springs = CameraSprings()
        assertEquals(16.0, springs.zoom(16.0, 0.0), 0.0)
        val eased = springs.zoom(18.0, 0.1)
        assertTrue(eased > 16.0 && eased < 18.0)
        springs.reset()
        assertEquals(18.0, springs.zoom(18.0, 0.1), 0.0)
    }

    @Test
    fun `camera bearing turns across north the short way`() {
        val springs = CameraSprings()
        springs.bearing(350.0, 0.0)
        val turned = springs.bearing(10.0, 0.1)
        assertTrue(turned > 350.0 || turned < 10.0)
    }
}
