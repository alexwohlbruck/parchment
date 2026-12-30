package app.parchment.lib.location

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.sim.FixNoise
import app.parchment.lib.guidance.sim.GpxPoint
import app.parchment.lib.guidance.sim.REALISTIC_FIX_MODEL
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class FixGateTest {
    private val origin = Coordinates(35.2271, -80.8431)

    private fun at(east: Double, north: Double) = offset(origin, east, north)

    private fun fix(t: Int, east: Double, north: Double, accuracy: Double = 5.0, speed: Double? = null, heading: Double? = null) =
        Fix(t.toDouble(), at(east, north), accuracy, speed, heading)

    private fun FixGate.error(t: Int, east: Double, north: Double) = distanceMeters(estimate(t.toDouble())!!.position, at(east, north))

    @Test
    fun repeatedCoordinatesDoNotResetCoastingAgainstIndependentWheelSpeed() {
        val gate = FixGate()
        gate.push(fix(0, 0.0, 0.0, speed = 12.0, heading = 0.0))
        for (t in 1..10) {
            gate.pushSpeed(t.toDouble(), 12.0)
            assertEquals(FixVerdict.Stale, gate.push(fix(t, 0.0, 0.0, speed = 0.0)))
        }
        assertTrue(gate.estimate(10.0)!!.estimated)
        assertTrue(gate.error(10, 0.0, 120.0) < 2.0)
        assertTrue(gate.push(fix(11, 0.0, 132.0, speed = 12.0, heading = 0.0)).moved)
    }

    @Test
    fun `a single fix 500 m off is thrown out and the puck stays on the car`() {
        val gate = FixGate()
        for (t in 0..30) {
            val north = 20.0 * t
            val verdict = gate.push(fix(t, if (t == 12) 500.0 else 0.0, north, accuracy = 8.0, speed = 20.0, heading = 0.0))
            assertEquals("t=$t", if (t == 12) FixVerdict.Implausible else FixVerdict.Accepted, verdict)
            assertTrue("t=$t", gate.error(t, 0.0, north) < 5)
        }
    }

    @Test
    fun `coarse network fixes between GPS fixes never pull the puck`() {
        val gate = FixGate()
        for (t in 0..40) {
            val north = 15.0 * t
            val network = t % 4 == 3
            val verdict = gate.push(
                if (network) fix(t, -300.0, north + 200, accuracy = 150.0) else fix(t, 0.0, north, speed = 15.0, heading = 0.0),
            )
            if (network) assertEquals(FixVerdict.Coarse, verdict)
            assertTrue("t=$t", gate.error(t, 0.0, north) < 5)
        }
    }

    @Test
    fun `a duplicate or out-of-order fix is stale`() {
        val gate = FixGate()
        gate.push(fix(10, 0.0, 0.0))
        assertEquals(FixVerdict.Stale, gate.push(fix(10, 3.0, 0.0)))
        assertEquals(FixVerdict.Stale, gate.push(fix(9, 3.0, 0.0)))
    }

    @Test
    fun `a course flipped at highway speed is rejected`() {
        val gate = FixGate()
        for (t in 0..10) gate.push(fix(t, 0.0, 30.0 * t, speed = 30.0, heading = 0.0))
        assertEquals(FixVerdict.Implausible, gate.push(fix(11, 0.0, 300.0, speed = 30.0, heading = 180.0)))
        assertEquals(FixVerdict.Accepted, gate.push(fix(12, 0.0, 360.0, speed = 30.0, heading = 0.0)))
    }

    @Test
    fun `smooths a realistic highway trace at 30 m per s without losing it`() {
        val gate = FixGate()
        val noise = FixNoise(REALISTIC_FIX_MODEL, seed = 7)
        var raw = 0.0
        var filtered = 0.0
        var worst = 0.0
        var count = 0
        for (t in 0..180) {
            val truth = at(0.0, 30.0 * t)
            val noisy = noise.next(GpxPoint(truth.lat, truth.lng, t * 1000.0, speed = 30.0, heading = 0.0), 1.0) ?: continue
            gate.push(Fix(t.toDouble(), Coordinates(noisy.lat, noisy.lng), noisy.accuracy, noisy.speed, noisy.heading))
            if (t < 10) continue
            val rawError = distanceMeters(truth, Coordinates(noisy.lat, noisy.lng))
            val error = distanceMeters(truth, gate.estimate(t.toDouble())!!.position)
            raw += rawError * rawError
            filtered += error * error
            worst = maxOf(worst, error)
            count++
        }
        assertTrue("filtered ${sqrt(filtered / count)} vs raw ${sqrt(raw / count)}", filtered < raw)
        assertTrue("worst $worst", worst < 15)
    }

    @Test
    fun `fixes that keep agreeing somewhere new re-anchor the puck there`() {
        val gate = FixGate()
        gate.push(fix(0, 0.0, 0.0, accuracy = 10.0, speed = 0.0))
        assertEquals(FixVerdict.Implausible, gate.push(fix(1, 300.0, 0.0, accuracy = 8.0, speed = 0.0)))
        assertEquals(FixVerdict.Implausible, gate.push(fix(2, 301.0, 1.0, accuracy = 8.0, speed = 0.0)))
        assertEquals(FixVerdict.Reanchored, gate.push(fix(3, 300.0, 2.0, accuracy = 8.0, speed = 0.0)))
        assertTrue(gate.error(3, 300.0, 2.0) < 1)
    }

    @Test
    fun `a 60 s tunnel at 30 m per s is dead-reckoned and lands on the first good fix out`() {
        val gate = FixGate()
        for (t in 0..20) gate.push(fix(t, 0.0, 30.0 * t, speed = 30.0, heading = 0.0))
        val exit = 80
        val inside = gate.estimate(exit.toDouble())!!
        assertTrue(inside.estimated)
        assertTrue(gate.error(exit, 0.0, 30.0 * exit) < 100)
        assertEquals(FixVerdict.Coarse, gate.push(fix(exit, 400.0, 30.0 * exit, accuracy = 60.0)))
        assertEquals(FixVerdict.Accepted, gate.push(fix(exit + 1, 0.0, 30.0 * (exit + 1), accuracy = 8.0, speed = 30.0, heading = 0.0)))
        assertTrue(gate.error(exit + 1, 0.0, 30.0 * (exit + 1)) < 10)
    }

    @Test
    fun `the car's speedometer carries the tunnel at its real pace`() {
        val gate = FixGate()
        for (t in 0..20) gate.push(fix(t, 0.0, 30.0 * t, speed = 30.0, heading = 0.0))
        for (t in 21..80) gate.pushSpeed(t.toDouble(), 15.0)
        assertTrue(gate.error(80, 0.0, 600.0 + 15.0 * 60) < 100)
    }

    @Test
    fun `dead reckoning stops after its limit instead of running on forever`() {
        val gate = FixGate()
        for (t in 0..20) gate.push(fix(t, 0.0, 30.0 * t, speed = 30.0, heading = 0.0))
        val held = gate.estimate(20.0 + 90)!!.position
        assertEquals(0.0, distanceMeters(held, gate.estimate(20.0 + 300)!!.position), 0.01)
    }

    @Test
    fun `middling fixes after a gap at speed win once they agree instead of being ignored`() {
        val gate = FixGate()
        for (t in 0..10) gate.push(fix(t, 0.0, 13.0 * t, speed = 13.0, heading = 0.0))
        val verdicts = (20..23).map { gate.push(fix(it, 130.0, 130.0, accuracy = 35.0, speed = 0.0)) }
        assertTrue(verdicts.toString(), FixVerdict.Reanchored in verdicts)
        assertTrue(gate.error(23, 130.0, 130.0) < 10)
    }

    @Test
    fun `sparse middling fixes on foot are all taken`() {
        val gate = FixGate()
        for (i in 0..10) assertEquals(FixVerdict.Accepted, gate.push(fix(i * 12, 0.0, 16.0 * i, accuracy = 40.0, speed = 1.3, heading = 0.0)))
    }

    @Test
    fun `a rough first position gives way to better ones`() {
        val gate = FixGate()
        gate.push(fix(0, 900.0, 0.0, accuracy = 1400.0))
        assertEquals(FixVerdict.Accepted, gate.push(fix(1, 100.0, 0.0, accuracy = 150.0)))
        assertEquals(FixVerdict.Accepted, gate.push(fix(2, 0.0, 0.0, accuracy = 10.0)))
        assertTrue(gate.error(2, 0.0, 0.0) < 20)
    }

    @Test
    fun `a cell-tower fix after a long silence doesn't move a car it could still be around`() {
        val gate = FixGate()
        gate.push(fix(0, 0.0, 0.0, speed = 0.0))
        assertEquals(FixVerdict.Coarse, gate.push(fix(200, 700.0, 0.0, accuracy = 1500.0)))
        assertTrue(gate.error(200, 0.0, 0.0) < 1)
    }

    @Test
    fun `a slow car losing its fixes in a garage isn't driven on through the block`() {
        val gate = FixGate()
        for (t in 0..10) gate.push(fix(t, 0.0, 5.0 * t, speed = 5.0, heading = 0.0))
        assertTrue(gate.error(90, 0.0, 50.0) < 60)
    }

    @Test
    fun `dead reckoning follows a bend in the road it is matched to`() {
        val road = Road((0..90).map { val a = Math.toRadians(it.toDouble()); at(1000 * (1 - kotlin.math.cos(a)), 300 + 1000 * kotlin.math.sin(a)) }.let { listOf(at(0.0, 0.0)) + it })
        val gate = FixGate()
        val matcher = RoadMatcher()
        for (t in 0..10) {
            gate.push(fix(t, 0.0, 25.0 * t, speed = 25.0, heading = 0.0))
            matcher.match(gate.estimate(t.toDouble())!!, listOf(road))
        }
        for (t in 11..60) {
            val snap = matcher.match(gate.estimate(t.toDouble())!!, listOf(road))
            assertTrue("t=$t", snap != null && snap.offset < 5)
            gate.follow(t.toDouble(), snap!!.position, snap.bearing)
        }
        val end = metresBetween(origin, gate.estimate(60.0)!!.position)
        assertTrue("$end", end.first > 400)
    }
}
