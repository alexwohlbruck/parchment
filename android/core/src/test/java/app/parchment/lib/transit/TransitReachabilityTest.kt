package app.parchment.lib.transit

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's transit-reachability.test.ts.

class TransitReachabilityTest {
    private fun ms(minutes: Double) = 1_793_779_200_000.0 + minutes * 60_000

    @Test
    fun `reads every state`() {
        assertEquals(Reach.Departed, departureReachability(ms(-1.0), ms(0.0), 0.0))
        assertEquals(Reach.Unreachable, departureReachability(ms(3.0), ms(0.0), 300.0))
        assertEquals(Reach.Run, departureReachability(ms(3.0), ms(0.0), 300.0, runFactor = 1.8))
        assertEquals(Reach.Hurry, departureReachability(ms(6.0), ms(0.0), 300.0, graceSec = 120.0))
        assertEquals(Reach.Ok, departureReachability(ms(9.0), ms(0.0), 300.0, graceSec = 120.0))
    }

    @Test
    fun `the walk burns down from the fix, else the plan`() {
        val stop = Coordinates(40.0, -74.0)
        val walk = AccessWalk(600.0, ms(10.0), 810.0, stop, Coordinates(40.001, -74.0), 20.0)
        assertEquals(111.2 * 1.3 / 1.35, remainingAccessWalkSec(walk, ms(0.0)), 1.0)
        assertEquals(360.0, remainingAccessWalkSec(walk.copy(accuracyM = 500.0), ms(4.0)), 0.0)
        assertFalse(seemsAboard(null, stop, null))
        assertTrue(seemsAboard(Coordinates(40.01, -74.0), stop, null))
    }

    @Test
    fun `no jog for wheelchair users, slow walkers or a coarse fix`() {
        assertNull(runFactorFor(wheelchair = true, walkingSpeed = null, accuracyM = null))
        assertNull(runFactorFor(false, 1.0, null))
        assertNull(runFactorFor(false, null, 150.0))
        assertEquals(1.8, runFactorFor(false, 1.4, 20.0)!!, 0.0)
    }
}
