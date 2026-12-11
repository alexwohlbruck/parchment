package app.parchment.lib.guidance

import app.parchment.lib.guidance.sim.createRandom
import app.parchment.lib.guidance.sim.syntheticAcceleration
import app.parchment.lib.transit.StationStep
import app.parchment.lib.transit.StationWalk
import app.parchment.lib.transit.WalkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationProgressTest {
    private fun step(type: String, instruction: String, distance: Double, duration: Double, levelChange: Double? = null) =
        StationStep(type, instruction, duration, levelChange, distance = distance)

    private fun guideFor(steps: List<StationStep>, departureMs: Double? = null) = StationGuideTarget(
        key = "transfer:1",
        kind = WalkKind.Transfer,
        ride = 1,
        walk = StationWalk(estimate = false, seconds = steps.sumOf { it.duration }, geometry = listOf(listOf(0.0, 0.0), listOf(1.0, 1.0)), steps = steps),
        departureMs = departureMs,
        spot = "middle",
    )

    private val timesSq = guideFor(
        listOf(
            step("walk", "Follow signs for the 7", 60.0, 45.0),
            step("stairs", "Take the stairs down to the mezzanine", 10.0, 15.0, -1.0),
            step("platform", "Walk along the platform", 40.0, 30.0),
            step("board", "Board the 7", 0.0, 0.0),
        ),
    )

    private val fulton = guideFor(
        listOf(
            step("escalator", "Take the escalator up", 30.0, 45.0, 1.0),
            step("walk", "Walk through the passage to the A C", 120.0, 90.0),
            step("stairs", "Take the stairs down to the platform", 12.0, 15.0, -1.0),
            step("platform", "Walk to the middle of the platform", 30.0, 25.0),
            step("board", "Board the A", 0.0, 0.0),
        ),
    )

    /** A rider with a phone, walking a station with no GPS, read the way the guidance store reads its sensors. */
    private class Rider(private val guide: StationGuideTarget, private val barometer: Boolean = true, private val stride: Double? = null) {
        private val pedometer = Pedometer()
        private val stillness = StillnessDetector()
        private val random = createRandom(11)
        private var t = 0.0
        private var lastReading = 0.0
        private var altitude = 0.0
        var state = startProgress(guide, 0.0)
            private set

        fun walk(metres: Double, speed: Double = 1.4) = move(metres / speed, speed, 0.0)

        /** Stairs, walked at [speed], or an escalator or lift stood on when [speed] is 0. */
        fun climb(metres: Double, seconds: Double, speed: Double = 0.0) = move(seconds, speed, metres / seconds)

        fun stand(seconds: Double) = move(seconds, 0.0, 0.0)

        fun ride(seconds: Double) = move(seconds, 12.0, 0.0)

        private fun move(seconds: Double, speed: Double, climbRate: Double): Rider {
            val until = t + seconds
            while (t < until) {
                t += 1.0 / HZ
                altitude += climbRate / HZ
                val sample = MotionSample(t, syntheticAcceleration(t, speed, random), Vec3(0.0, 0.0, 0.0))
                pedometer.push(sample)
                stillness.push(sample)
                if (t - lastReading >= READING_SEC) read()
            }
            return this
        }

        private fun read() {
            val pressure = SEA_LEVEL_HPA - altitude * HPA_PER_METRE + 0.02 * (2 * random() - 1)
            state = updateProgress(
                state,
                guide,
                StationReading(
                    nowMs = t * 1000,
                    steps = pedometer.stepsBetween(lastReading, t),
                    stride = stride ?: pedometer.stride,
                    still = stillness.isStill(),
                    pressure = if (barometer) pressure else null,
                ),
            )
            lastReading = t
        }

        val step: String get() = guide.walk.steps[state.step].instruction
        val view: StationProgressView get() = progressView(state, guide, t * 1000)
    }

    @Test fun `reaches the stairs, the platform and the train as the rider does`() {
        val rider = Rider(timesSq)
        assertEquals("Follow signs for the 7", rider.walk(55.0).step)
        assertEquals("Take the stairs down to the mezzanine", rider.walk(8.0).step)
        assertEquals("Take the stairs down to the mezzanine", rider.climb(-5.0, 10.0, 0.9).step)
        assertEquals("Walk along the platform", rider.walk(6.0).step)
        assertEquals("Walk along the platform", rider.walk(30.0).step)
        assertEquals("Board the 7", rider.walk(12.0).step)
        assertFalse(rider.stand(120.0).state.boarded)
        assertTrue(rider.ride(25.0).state.boarded)
    }

    @Test fun `finds the platform at the foot of the stairs when the stride undercounts the corridor`() {
        val rider = Rider(timesSq, stride = 0.5)
        rider.walk(62.0)
        assertEquals("Follow signs for the 7", rider.step)
        assertEquals("Walk along the platform", rider.climb(-5.0, 10.0, 0.9).walk(6.0).step)
    }

    @Test fun `walks the stairs by stride without a barometer`() {
        val rider = Rider(timesSq, barometer = false)
        assertEquals("Take the stairs down to the mezzanine", rider.walk(62.0).step)
        assertEquals("Walk along the platform", rider.climb(-5.0, 12.0, 0.9).step)
        assertEquals("Board the 7", rider.walk(42.0).step)
    }

    @Test fun `says how far is left on a step it is pacing out`() {
        val view = Rider(timesSq).walk(20.0).view
        assertEquals(StationConfidence.Sensed, view.confidence)
        assertNull(view.advancesInMs)
        assertTrue(view.metresLeft!! > 35 && view.metresLeft!! < 45)
    }

    @Test fun `holds on a corridor while the rider stands in it`() {
        assertEquals("Follow signs for the 7", Rider(timesSq).walk(20.0).stand(120.0).step)
    }

    @Test fun `rides the escalator up, walks the passage and takes the stairs down to the platform`() {
        val rider = Rider(fulton)
        assertEquals("Take the escalator up", rider.climb(9.0, 40.0).step)
        assertEquals("Walk through the passage to the A C", rider.stand(4.0).step)
        assertEquals("Walk through the passage to the A C", rider.walk(100.0).step)
        assertEquals("Take the stairs down to the platform", rider.walk(22.0).step)
        assertEquals("Walk to the middle of the platform", rider.climb(-6.0, 12.0, 0.9).walk(5.0).step)
        assertEquals("Board the A", rider.walk(28.0).step)
    }

    @Test fun `never takes a standing escalator ride for a train`() {
        assertFalse(Rider(fulton).climb(30.0, 90.0).state.boarded)
    }

    @Test fun `times a standing escalator ride without a barometer, and says it is guessing`() {
        val rider = Rider(fulton, barometer = false)
        rider.climb(9.0, 20.0)
        assertEquals(StationConfidence.Timed to 0, rider.view.confidence to rider.view.index)
        assertEquals("Walk through the passage to the A C", rider.climb(9.0, 50.0).step)
        assertEquals(StationConfidence.Sensed, rider.view.confidence)
    }

    private val plain = guideFor(
        listOf(step("walk", "Follow signs for the 7", 30.0, 30.0), step("stairs", "Take the stairs down", 10.0, 10.0, -1.0), step("board", "Board the 7", 0.0, 0.0)),
    )

    private fun read(state: StationProgress, nowMs: Double, guide: StationGuideTarget = plain) =
        updateProgress(state, guide, StationReading(nowMs, null, DEFAULT_STRIDE, null))

    @Test fun `moves on by itself once a step has had half again its time, holding at the last`() {
        val state = startProgress(plain, 0.0)
        val view = progressView(state, plain, 0.0)
        assertEquals(45_000.0 to StationConfidence.Timed, view.advancesInMs to view.confidence)
        assertEquals(0, read(state, 44_000.0).step)
        assertEquals(1, read(state, 45_000.0).step)
        val held = read(state, 600_000.0)
        assertEquals(2, held.step)
        assertNull(progressView(held, plain, 600_000.0).advancesInMs)
    }

    @Test fun `tightens the slack so the steps are done by the departure, never below the expected pace`() {
        val tight = guideFor(plain.walk.steps, 50_000.0)
        assertEquals(30_000 * (50.0 / 40), progressView(startProgress(tight, 0.0), tight, 0.0).advancesInMs!!, 1e-6)
        val missed = guideFor(plain.walk.steps, 10_000.0)
        assertEquals(30_000.0, progressView(startProgress(missed, 0.0), missed, 0.0).advancesInMs!!, 1e-6)
    }

    @Test fun `moves on by hand and finishes after the last step`() {
        var state = advanceProgress(startProgress(plain, 0.0), plain, 1000.0)!!
        val view = progressView(state, plain, 1000.0)
        assertEquals(Triple(1, 3, "Board the 7"), Triple(view.index, view.total, view.next?.instruction))
        state = advanceProgress(state, plain, 2000.0)!!
        assertNull(advanceProgress(state, plain, 3000.0))
    }

    private val sensors = StationSensors(motionAt = 99.0, sensorStill = false, stride = 0.8, pressure = PressureReading(99.5, 1012.0))

    @Test fun `passes on fresh steps, stillness and pressure`() {
        assertEquals(StationReading(5000.0, 3, 0.8, false, 1012.0), sensedReading(sensors, 100.0, 5000.0, { 3 }, DEFAULT_STRIDE))
    }

    @Test fun `reports no steps or stillness once motion samples go stale`() {
        val reading = sensedReading(sensors.copy(motionAt = 97.9), 100.0, 5000.0, { 3 }, DEFAULT_STRIDE)
        assertNull(reading.steps)
        assertNull(reading.still)
    }

    @Test fun `drops a stale barometer reading on its own`() {
        val reading = sensedReading(sensors.copy(pressure = PressureReading(97.0, 1012.0)), 100.0, 5000.0, { 3 }, DEFAULT_STRIDE)
        assertNull(reading.pressure)
        assertEquals(3, reading.steps)
    }

    @Test fun `falls back to the default stride with no sensors at all`() {
        assertEquals(StationReading(5000.0, null, DEFAULT_STRIDE, null, null), sensedReading(null, 100.0, 5000.0, { 3 }, DEFAULT_STRIDE))
    }

    private companion object {
        const val SEA_LEVEL_HPA = 1013.25
        const val HZ = 50.0
        const val READING_SEC = 0.25
    }
}
