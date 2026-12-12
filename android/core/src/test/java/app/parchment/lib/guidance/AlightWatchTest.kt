package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlightWatchTest {
    private val t0 = 1_000_000.0

    private fun run(watch: AlightWatch, signals: AlightSignals, fromMs: Double, forMs: Double): Double? {
        var t = fromMs
        while (t <= fromMs + forMs) {
            if (watch.update(signals.copy(nowMs = t))) return t - fromMs
            t += 1000
        }
        return null
    }

    private fun fix(s: Double = 2250.0, accuracy: Double = 10.0, offset: Double = 120.0) = RideFix(t0, s, accuracy, offset)

    @Test fun `a precise fix well off the line beside the alighting stop`() = assertTrue(offLineNear(fix(), 1.3, 2300.0, t0 + 2000))

    @Test fun `not on the line, not far along it, not fast, not coarse, not stale`() {
        assertFalse(offLineNear(fix(offset = 30.0), 1.3, 2300.0, t0))
        assertFalse(offLineNear(fix(s = 1500.0), 1.3, 2300.0, t0))
        assertFalse(offLineNear(fix(), 12.0, 2300.0, t0))
        assertFalse(offLineNear(fix(accuracy = 300.0), 1.3, 2300.0, t0))
        assertFalse(offLineNear(fix(), 1.3, 2300.0, t0 + 30_000))
        assertFalse(offLineNear(null, null, 2300.0, t0))
    }

    @Test fun `off the line beside the stop for a few seconds is off the vehicle`() {
        assertEquals(OFF_LINE_MS, run(AlightWatch(), AlightSignals(0.0, offLine = true), t0, 20_000.0))
    }

    @Test fun `walking counts only at the stop`() {
        assertNull(run(AlightWatch(), AlightSignals(0.0, walking = true), t0, 60_000.0))
        assertEquals(WALKING_MS, run(AlightWatch(), AlightSignals(0.0, alighting = true, walking = true), t0, 20_000.0))
    }

    @Test fun `a long stand at the confirmed stop moves on by itself`() {
        assertEquals(AT_STOP_MS, run(AlightWatch(), AlightSignals(0.0, alighting = true), t0, 120_000.0))
    }

    @Test fun `a break in the signal starts the count again`() {
        val watch = AlightWatch()
        assertNull(run(watch, AlightSignals(0.0, offLine = true), t0, OFF_LINE_MS - 2000))
        watch.update(AlightSignals(t0 + OFF_LINE_MS))
        assertNull(run(watch, AlightSignals(0.0, offLine = true), t0 + OFF_LINE_MS + 1000, OFF_LINE_MS - 2000))
    }
}
