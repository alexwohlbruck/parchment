package app.parchment.lib.guidance

import app.parchment.lib.guidance.sim.Hold
import app.parchment.lib.guidance.sim.SyntheticRide
import app.parchment.lib.guidance.sim.TrainAt
import app.parchment.lib.guidance.sim.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Subway rides underground, replayed through the estimator from traces in the recorder's format. */
class RideReplayTest {
    private val t0 = 1_800_000_000_000.0
    private val hop = 120_000.0
    private val dwell = 30_000.0
    private val sec = 1000.0
    private fun arrive(k: Int) = if (k == 0) t0 else t0 + k * (hop + dwell) - dwell
    private fun depart(k: Int) = if (k == 0) t0 else arrive(k) + dwell
    private val keys = (0..5).map { "s$it" }
    private val stops = keys.mapIndexed { k, key -> RideStop(key, key, 300.0 + 600 * k, arrive(k), if (k < 5) depart(k) else null) }
    private val from = t0 + 10_000

    private fun visits(shift: (Int) -> Double = { 0.0 }) = (0..5).map { Visit(arrive(it) + shift(it), depart(it) + shift(it)) }

    private fun replay(trace: RideTrace) = replayRide(trace).mapIndexed { i, e -> from + i * sec to e }

    private fun List<Pair<Double, RideEstimate>>.shownAt(k: Int) = firstOrNull { it.second.shownS >= stops[k].s }?.first

    private fun List<Pair<Double, RideEstimate>>.at(t: Double) = first { it.first >= t }.second

    private fun assertReached(run: List<Pair<Double, RideEstimate>>, k: Int, actual: Double) {
        val shown = run.shownAt(k)
        assertNotNull("stop $k never shown", shown)
        assertTrue("stop $k shown ${(shown!! - actual) / 1000} s from its arrival", shown >= actual && shown <= actual + DWELL_MIN_MS + 3 * sec)
    }

    @Test fun `station stops underground land on each station as the train pulls in`() {
        val ride = SyntheticRide(stops, visits())
        val run = replay(ride.trace(from, arrive(5) + 30 * sec))
        (1..4).forEach { assertReached(run, it, arrive(it)) }
        val arrived = run.first { it.second.arrived }.first
        assertTrue(arrived >= arrive(5) && arrived <= arrive(5) + DWELL_MIN_MS + 3 * sec)
    }

    @Test fun `a signal hold early in the run is not taken for the next station`() {
        val holdAt = depart(2) + 0.3 * hop
        val held = 25 * sec
        val ride = SyntheticRide(stops, visits { if (it >= 3) held else 0.0 }, listOf(Hold(holdAt, holdAt + held)))
        val run = replay(ride.trace(from, arrive(5) + held + 30 * sec))
        assertReached(run, 3, arrive(3) + held)
        assertReached(run, 4, arrive(4) + held)
    }

    @Test fun `an express held at a station it runs through counts neither it nor the next stop, and keeps its arrival`() {
        val actual = listOf(Visit(t0, t0), Visit(arrive(1), depart(1)), Visit(t0 + 210 * sec, t0 + 230 * sec), Visit(t0 + 360 * sec, t0 + 390 * sec),
            Visit(t0 + 510 * sec, t0 + 540 * sec), Visit(t0 + 660 * sec, t0 + 660 * sec))
        val predicted = mapOf("s1" to arrive(1), "s3" to t0 + 340 * sec, "s4" to t0 + 490 * sec, "s5" to t0 + 640 * sec)
        val ride = SyntheticRide(stops, actual)
        val run = replay(ride.trace(from, t0 + 700 * sec, realtime = true, calls = { predicted }, known = keys.drop(1).toSet()))
        assertTrue(run.at(t0 + 255 * sec).s > stops[2].s)
        assertReached(run, 3, actual[3].arrive)
        assertReached(run, 4, actual[4].arrive)
        assertEquals(actual[5].arrive, run.at(t0 + 300 * sec).arrivalMs!!, 30 * sec)
    }

    @Test fun `a late train's predicted delay reaches the arrival time while aboard, and the stops follow it`() {
        val late = 180 * sec
        val actual = visits { if (it >= 2) late else 0.0 }.toMutableList().also { it[1] = Visit(arrive(1), depart(1) + late) }
        val predicted = keys.mapIndexed { k, key -> key to arrive(k) + if (k >= 2) late else 0.0 }.drop(1).toMap()
        val ride = SyntheticRide(stops, actual)
        val run = replay(ride.trace(from, actual[5].arrive + 30 * sec, realtime = true, calls = { t -> predicted.takeIf { t >= t0 + 60 * sec } }, known = keys.toSet()))
        assertEquals(arrive(5), run.at(t0 + 30 * sec).arrivalMs!!, 5 * sec)
        assertEquals(actual[5].arrive, run.at(t0 + 100 * sec).arrivalMs!!, 30 * sec)
        (2..4).forEach { assertReached(run, it, actual[it].arrive) }
    }

    @Test fun `surfacing at an outdoor station takes the fix over a timetable that ran ahead`() {
        val held = 120 * sec
        val actual = visits { if (it >= 3) held else 0.0 }.toMutableList().also { it[2] = Visit(arrive(2), depart(2) + held) }
        val outdoors = actual[4].arrive
        val ride = SyntheticRide(stops, actual)
        val trace = ride.trace(from, actual[5].arrive, motion = false, fix = { t, train: TrainAt -> if (t >= outdoors) RideFix(t, train.s, 8.0, 2.0) else null })
        val run = replay(trace)
        val below = run.at(outdoors - sec)
        assertFalse(below.fresh)
        assertTrue(below.s - ride.at(outdoors - sec).s > 300)
        val surfaced = run.at(outdoors)
        assertTrue(surfaced.fresh)
        assertEquals(stops[4].s, surfaced.s, 1.0)
        assertEquals(stops[4].s, surfaced.shownS, 1.0)
        assertEquals(actual[5].arrive, surfaced.arrivalMs!!, 35 * sec)
    }

    /** What the feed says every 15 s, from where the train really is. */
    private fun feed(ride: SyntheticRide) = { t: Double ->
        if ((t - t0) % (15 * sec) != 0.0) null else {
            val train = ride.at(t)
            val at = stops.indexOfFirst { abs(it.s - train.s) < 1 }
            if (at >= 0 && train.still) RideVehicleStop(t, keys[at], VehicleStopStatus.StoppedAt)
            else RideVehicleStop(t, keys[stops.indexOfFirst { it.s > train.s }], VehicleStopStatus.InTransitTo)
        }
    }

    @Test fun `a hold late in the run passes for a station on sensing alone, and the feed's in-transit report undoes it`() {
        val holdAt = depart(2) + 0.8 * hop
        val held = 25 * sec
        val ride = SyntheticRide(stops, visits { if (it >= 3) held else 0.0 }, listOf(Hold(holdAt, holdAt + held)))
        val end = arrive(5) + held + 30 * sec
        assertTrue(replay(ride.trace(from, end)).shownAt(3)!! < arrive(3) + held)
        val run = replay(ride.trace(from, end, report = feed(ride)))
        assertReached(run, 3, arrive(3) + held)
    }

    @Test fun `without sensors the feed's stopped-at reports place the train and confirm the last stop`() {
        val late = 90 * sec
        val actual = visits { if (it >= 3) late else 0.0 }.toMutableList().also { it[2] = Visit(arrive(2), depart(2) + late) }
        val ride = SyntheticRide(stops, actual)
        val run = replay(ride.trace(from, actual[5].arrive + 30 * sec, motion = false, report = feed(ride)))
        assertEquals(actual[3].arrive, run.shownAt(3)!!, 20 * sec)
        assertFalse(run.any { it.first < actual[5].arrive && it.second.arrived })
        assertTrue(run.last().second.arrived)
    }

    @Test fun `reads a trace iOS wrote`() {
        val trace = decodeRideTrace(
            sequenceOf(
                """{"realtime":true,"start":{"s":300,"t":1000},"stops":[{"departure":1000,"key":"a","name":"A","s":300,"time":1000},{"key":"b","name":"B","s":900,"time":121000}],"type":"ride"}""",
                """{"a":[0,0,9.81],"r":[0,0,0],"t":1,"type":"motion"}""",
                """{"calls":{"b":150000},"known":["b"],"now":2000,"still":false,"stop":{"status":"InTransitTo","stop":"b","t":1500},"type":"tick"}""",
            ),
        )!!
        assertEquals(listOf("a", "b"), trace.stops.map { it.key })
        assertTrue(trace.realtime)
        val tick = trace.events.last() as RideTick
        assertEquals(RideVehicleStop(1500.0, "b", VehicleStopStatus.InTransitTo), tick.observation.vehicleStop)
        assertEquals(mapOf("b" to 150_000.0), tick.calls)
        assertEquals(false, tick.observation.still)
    }
}
