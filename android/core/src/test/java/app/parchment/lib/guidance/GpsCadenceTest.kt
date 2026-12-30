package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsCadenceTest {
    private fun highway(
        t: Double = 0.0,
        tracking: Boolean = true,
        mode: String = "driving",
        speed: Double = 28.0,
        distanceToManeuver: Double? = 8000.0,
        ride: CadenceRide? = null,
    ) = CadenceInput(t, tracking, mode, speed, distanceToManeuver, ride)

    private fun cruise(cadence: GpsCadence, from: Double = 0.0, over: (CadenceInput) -> CadenceInput = { it }): Int {
        cadence.update(over(highway(t = from)))
        return cadence.update(over(highway(t = from + CRUISE_SETTLE_SEC)))
    }

    @Test
    fun `relaxes once a highway cruise has settled`() {
        val cadence = GpsCadence()
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 0.0)))
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = CRUISE_SETTLE_SEC - 1)))
        assertEquals(CRUISE_INTERVAL_MS, cadence.update(highway(t = CRUISE_SETTLE_SEC)))
    }

    @Test
    fun `stays precise on city streets and on foot`() {
        assertEquals(PRECISE_INTERVAL_MS, cruise(GpsCadence()) { it.copy(speed = 12.0) })
        assertEquals(PRECISE_INTERVAL_MS, cruise(GpsCadence()) { it.copy(mode = "walking", speed = 1.4) })
        assertEquals(PRECISE_INTERVAL_MS, cruise(GpsCadence()) { it.copy(mode = "cycling", speed = 20.0) })
    }

    @Test
    fun `tightens ahead of the next maneuver`() {
        val cadence = GpsCadence()
        assertEquals(CRUISE_INTERVAL_MS, cruise(cadence))
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 30.0, distanceToManeuver = TIGHTEN_METERS - 1)))
    }

    @Test
    fun `tightens earlier the faster the cruise`() {
        val cadence = GpsCadence()
        cruise(cadence) { it.copy(speed = 40.0) }
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 30.0, speed = 40.0, distanceToManeuver = 1700.0)))
    }

    @Test
    fun `needs a margin past the tightening point to relax again`() {
        assertEquals(PRECISE_INTERVAL_MS, cruise(GpsCadence()) { it.copy(distanceToManeuver = TIGHTEN_METERS + 100) })
        val relaxed = GpsCadence()
        assertEquals(CRUISE_INTERVAL_MS, cruise(relaxed) { it.copy(distanceToManeuver = 5000.0) })
        assertEquals(CRUISE_INTERVAL_MS, relaxed.update(highway(t = 25.0, distanceToManeuver = TIGHTEN_METERS + 100)))
    }

    @Test
    fun `relaxes on the last stretch with no maneuver left`() {
        assertEquals(CRUISE_INTERVAL_MS, cruise(GpsCadence()) { it.copy(distanceToManeuver = null) })
    }

    @Test
    fun `tightens at once off the route, and has to settle again after`() {
        val cadence = GpsCadence()
        cruise(cadence)
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 30.0, tracking = false)))
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 31.0)))
        assertEquals(CRUISE_INTERVAL_MS, cadence.update(highway(t = 31 + CRUISE_SETTLE_SEC)))
    }

    @Test
    fun `slowing below a cruise restarts the settle time`() {
        val cadence = GpsCadence()
        cruise(cadence)
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 25.0, speed = 8.0)))
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 26.0)))
    }

    @Test
    fun `rides sparse between stops and tightens for the alighting stop`() {
        val cadence = GpsCadence()
        fun riding(stopsLeft: Int, remaining: Double) =
            cadence.update(highway(mode = "transit", speed = 10.0, ride = CadenceRide(stopsLeft, remaining)))
        assertEquals(RIDE_INTERVAL_MS, riding(5, 4000.0))
        assertEquals(PRECISE_INTERVAL_MS, riding(3, ALIGHT_TIGHTEN_METERS - 1))
        assertEquals(PRECISE_INTERVAL_MS, riding(1, 3000.0))
    }

    @Test
    fun `reset returns to precise`() {
        val cadence = GpsCadence()
        cruise(cadence)
        cadence.reset()
        assertEquals(PRECISE_INTERVAL_MS, cadence.interval)
        assertEquals(PRECISE_INTERVAL_MS, cadence.update(highway(t = 100.0)))
    }
}
