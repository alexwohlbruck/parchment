package app.parchment.lib.guidance

import app.parchment.lib.guidance.sim.createRandom
import app.parchment.lib.guidance.sim.syntheticAcceleration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PedometerTest {
    private fun feed(pedometer: Pedometer, from: Double, to: Double, speed: Double, hz: Double = 50.0) {
        val random = createRandom(5)
        var t = from
        while (t < to) {
            pedometer.push(MotionSample(t, syntheticAcceleration(t, speed, random), Vec3(0.0, 0.0, 0.0)))
            t += 1 / hz
        }
    }

    @Test
    fun `counts a steady walk step for step`() {
        val pedometer = Pedometer()
        feed(pedometer, 0.0, 30.0, 1.4)
        assertTrue(abs(pedometer.stepsBetween(0.0, 30.0) - 60) <= 2)
        assertEquals(2.0, pedometer.cadence(30.0)!!, 0.05)
        assertEquals(2 * DEFAULT_STRIDE, pedometer.speed(30.0)!!, 0.05)
    }

    @Test
    fun `counts at a coarser sampling rate too`() {
        val pedometer = Pedometer()
        feed(pedometer, 0.0, 30.0, 1.4, 20.0)
        assertTrue(abs(pedometer.stepsBetween(0.0, 30.0) - 60) <= 3)
    }

    @Test
    fun `senses no walk standing still or shaken in a vehicle`() {
        val standing = Pedometer()
        feed(standing, 0.0, 20.0, 0.0)
        assertEquals(0, standing.stepsBetween(0.0, 20.0))
        val riding = Pedometer()
        feed(riding, 0.0, 20.0, 12.0)
        assertNull(riding.cadence(20.0))
    }

    @Test
    fun `stops reporting a walk soon after the steps stop`() {
        val pedometer = Pedometer()
        feed(pedometer, 0.0, 10.0, 1.4)
        feed(pedometer, 10.0, 14.0, 0.0)
        assertNull(pedometer.speed(14.0))
    }

    @Test
    fun `learns the stride from distance walked, ignoring absurd ones`() {
        val pedometer = Pedometer()
        pedometer.learnStride(80.0, 100)
        assertTrue(pedometer.stride > DEFAULT_STRIDE)
        val learned = pedometer.stride
        pedometer.learnStride(300.0, 100)
        pedometer.learnStride(5.0, 4)
        assertEquals(learned, pedometer.stride, 0.0)
    }
}
