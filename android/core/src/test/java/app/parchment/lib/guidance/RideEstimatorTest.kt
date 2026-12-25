package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.polyline
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RideEstimatorTest {
    private val walk = polyline(0.0 to 300.0)
    private val ride = polyline(90.0 to 3000.0, origin = walk.last())
    private val walkOff = polyline(0.0 to 200.0, origin = ride.last())
    private val route = buildNavRoute(
        listOf(NavSegmentInput("walking", geometry = walk), NavSegmentInput("transit", geometry = ride), NavSegmentInput("walking", geometry = walkOff)),
    )

    private val t0 = Instant.parse("2026-10-29T12:00:00Z").toEpochMilli().toDouble()
    private val hopMs = 120_000.0
    private val dwellMs = 30_000.0
    private val names = listOf("Ash", "Birch", "Cedar", "Dogwood", "Elm", "Fir")
    private fun at(k: Int) = 300.0 + k * 600
    private fun arrive(k: Int) = t0 + k * hopMs

    private val segment = TransitSegmentInput(
        mode = "transit",
        startMs = t0,
        departureStop = TransitStopInput(name = names[0], location = pointAt(route, at(0)), departureMs = t0),
        intermediateStops = names.subList(1, names.size - 1).mapIndexed { i, name ->
            TransitStopInput(name = name, location = pointAt(route, at(i + 1)), arrivalMs = arrive(i + 1), departureMs = arrive(i + 1) + dwellMs)
        },
        arrivalStop = TransitStopInput(name = names.last(), location = pointAt(route, at(5)), arrivalMs = arrive(5)),
    )
    private val segments = listOf(TransitSegmentInput("walking"), segment, TransitSegmentInput("walking"))
    private val rides = segments.mapIndexed { i, seg -> if (seg.mode == "transit") rideStops(route, i, seg) else null }
    private val stops = rides[1]!!

    private data class Times(val arrive: Double, val depart: Double)

    private data class Trip(
        /** When the vehicle actually reaches each stop and leaves it; leaving on arrival runs straight through. */
        val times: List<Times>,
        /** GPS is available outside these spans. */
        val outages: List<Pair<Double, Double>>,
        val motion: Boolean = false,
        val realtime: Boolean = false,
    )

    private data class Truth(val s: Double, val still: Boolean)

    private fun truth(trip: Trip, t: Double): Truth {
        val times = trip.times
        if (t <= times[0].depart) return Truth(at(0), true)
        for (k in 0 until times.size - 1) {
            if (t <= times[k].depart) return Truth(at(k), times[k].depart > times[k].arrive)
            if (t < times[k + 1].arrive) {
                val f = (t - times[k].depart) / (times[k + 1].arrive - times[k].depart)
                return Truth(at(k) + f * 600, false)
            }
        }
        return Truth(at(5), true)
    }

    private fun onTime(k: Int) = Times(arrive(k), if (k == 0) t0 else arrive(k) + dwellMs)

    private data class Countdown(val t: Double, val stopsLeft: Int)

    private fun puck(s: Double, snapped: Boolean) = PuckState(pointAt(route, s), 90.0, s, 0.0, snapped, stepIndexAt(route, s), false)

    /** Ticks once a second from boarding, as the store does once a ride is underway. */
    private fun replay(trip: Trip): Pair<Map<TransitEvent, Double>, List<Countdown>> {
        val boarded = trip.times[0].depart + 10_000
        val estimator = RideEstimator(stops, RideStart(truth(trip, boarded).s, boarded), realtime = trip.realtime)
        val events = mutableMapOf<TransitEvent, Double>()
        val countdown = mutableListOf<Countdown>()
        val end = trip.times.last().arrive + 20_000
        var t = boarded
        while (t <= end) {
            val actual = truth(trip, t)
            val covered = trip.outages.any { (from, to) -> t >= from && t < to }
            val fix = if (covered) null else RideFix(t, actual.s, 5.0, 0.0)
            val estimate = estimator.update(RideObservation(t, fix, if (trip.motion) actual.still else null))
            val stage = estimatedStage(transitStage(route, segments, rides, estimatedPuck(puck(actual.s, !covered), estimate), t), estimate)
            if (stage is TransitStage.Riding && countdown.lastOrNull()?.stopsLeft != stage.stopsLeft) countdown += Countdown(t, stage.stopsLeft)
            stage?.let(::stageEvent)?.let { events.putIfAbsent(it, t) }
            t += 1000
        }
        return events to countdown
    }

    private val underground = listOf(t0 + 20_000 to arrive(5) + 120_000)
    private fun stopsLeftAt(countdown: List<Countdown>, t: Double) = countdown.lastOrNull { it.t <= t }?.stopsLeft

    @Test fun `counts the stops down through a tunnel on the timetable`() {
        val (events, countdown) = replay(Trip(names.indices.map(::onTime), underground, motion = true))
        assertEquals(listOf(5, 4, 3, 2, 1), countdown.map { it.stopsLeft })
        countdown.drop(1).forEachIndexed { i, c -> assertTrue(abs(c.t - arrive(i + 1)) < 15_000) }
        assertTrue(events.getValue(TransitEvent.AlightNext) - arrive(4) < 15_000)
        assertTrue(events.getValue(TransitEvent.AlightNow) > arrive(5))
        assertTrue(events.getValue(TransitEvent.AlightNow) <= arrive(5) + DWELL_MIN_MS + 2000)
        assertFalse(TransitEvent.MissedStop in events)
    }

    @Test fun `carries a late departure's delay underground, and dwells keep up as it grows`() {
        fun late(k: Int) = 90_000.0 + k * 20_000
        val times = names.indices.map { k -> Times(arrive(k) + late(k), (if (k == 0) t0 else arrive(k) + dwellMs) + late(k)) }
        val (events, countdown) = replay(Trip(times, listOf(t0 + late(0) + 20_000 to arrive(5) + late(5) + 60_000), motion = true))
        assertEquals(listOf(5, 4, 3, 2, 1), countdown.map { it.stopsLeft })
        countdown.drop(1).forEachIndexed { i, c -> assertTrue(c.t > times[i + 1].arrive - 25_000) }
        assertTrue(events.getValue(TransitEvent.AlightNext) - times[4].arrive < 15_000)
        assertTrue(events.getValue(TransitEvent.AlightNow) > times[5].arrive)
        assertTrue(events.getValue(TransitEvent.AlightNow) <= times[5].arrive + DWELL_MIN_MS + 2000)
        assertFalse(TransitEvent.MissedStop in events)
    }

    @Test fun `an express running through a stop still lands on the right one, by its realtime timetable`() {
        fun early(k: Int) = if (k >= 3) -dwellMs else 0.0
        val times = names.indices.map { k -> Times(onTime(k).arrive + early(k), onTime(k).depart + early(k)) }.toMutableList()
        times[2] = Times(arrive(2), arrive(2))
        val (_, countdown) = replay(Trip(times, underground, motion = true, realtime = true))
        assertEquals(listOf(5, 4, 3, 2, 1), countdown.map { it.stopsLeft })
        assertEquals(2, stopsLeftAt(countdown, times[3].depart - 1000))
        assertEquals(1, stopsLeftAt(countdown, times[4].depart - 1000))
    }

    @Test fun `without motion sensors the timetable alone carries it, then a fix on resurfacing corrects it`() {
        val late = 150_000.0
        val times = names.indices.map { k -> if (k == 0) Times(t0, t0 + late) else Times(arrive(k) + late, arrive(k) + late + dwellMs) }
        val trip = Trip(times, emptyList())
        val surface = arrive(3) + late + 60_000
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val ahead = estimator.update(RideObservation(surface - 1000, null, null))
        assertTrue(ahead.s > truth(trip, surface).s + 600)
        assertFalse(ahead.fresh)
        assertTrue(ahead.confidence < 0.5)
        val actual = truth(trip, surface).s
        val fixed = estimator.update(RideObservation(surface, RideFix(surface, actual, 8.0, 3.0), null))
        assertTrue(fixed.fresh)
        assertEquals(1.0, fixed.confidence, 0.0)
        assertEquals(actual, fixed.s, 0.5)
        assertTrue(estimator.update(RideObservation(surface + 20_000, null, null)).s < actual + 20_000 * (600.0 / 90_000) + 1)
    }

    @Test fun `a coarse network fix near a station snaps to it - stale and wild fixes are ignored`() {
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val now = arrive(3) + 10_000
        val before = estimator.update(RideObservation(now - 1000, null, null)).s
        assertTrue(estimator.update(RideObservation(now, RideFix(now - 60_000, at(1), 5.0, 0.0), null)).s >= before)
        assertTrue(estimator.update(RideObservation(now, RideFix(now, at(1), 3000.0, 0.0), null)).s >= before)
        val snapped = estimator.update(RideObservation(now + 1000, RideFix(now + 1000, at(2) + 120, 300.0, 150.0), null))
        assertEquals(stops[2].s, snapped.s, 0.0)
        assertFalse(snapped.fresh)
    }

    @Test fun `never flags a missed stop while out of sight, though the last fix strayed off the line`() {
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val estimate = estimator.update(RideObservation(arrive(5) - 60_000, null, null))
        val strayed = PuckState(pointAt(route, at(4)), 90.0, at(4), 0.0, false, 0, false)
        assertTrue(transitStage(route, segments, rides, strayed, arrive(5) - 60_000) is TransitStage.MissedStop)
        assertTrue(transitStage(route, segments, rides, estimatedPuck(strayed, estimate), arrive(5) - 60_000) is TransitStage.Riding)
    }

    @Test fun `a train held at the stop before never says get off now from the timetable alone`() {
        val held = 300_000.0
        val times = names.indices.map { k -> if (k < 5) onTime(k) else Times(arrive(5) + held, arrive(5) + held) }.toMutableList()
        times[4] = Times(arrive(4), arrive(4) + dwellMs + held)
        val trip = Trip(times, emptyList())
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        var t = t0
        while (t < times[5].arrive) {
            val actual = truth(trip, t)
            val fix = if (t < arrive(4) + 20_000) RideFix(t, actual.s, 5.0, 0.0) else null
            val estimate = estimator.update(RideObservation(t, fix, false))
            val stage = estimatedStage(transitStage(route, segments, rides, estimatedPuck(puck(actual.s, fix == null), estimate), t), estimate)
            if (stage is TransitStage.Riding) {
                assertFalse(stage.alighting)
                if (t > arrive(4) + dwellMs) assertEquals(1, stage.stopsLeft)
            }
            t += 1000
        }
        val at5 = times[5].arrive
        val estimate = estimator.update(RideObservation(at5, RideFix(at5, at(5), 8.0, 2.0), false))
        val stage = estimatedStage(transitStage(route, segments, rides, estimatedPuck(puck(at(5), false), estimate), at5), estimate)
        assertTrue((stage as TransitStage.Riding).alighting)
    }

    @Test fun `the realtime vehicle position outranks a timetable that has run ahead`() {
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val now = arrive(4)
        assertTrue(estimator.update(RideObservation(now, null, null)).s > at(3))
        val behind = at(1) + 300
        val placed = estimator.update(RideObservation(now, null, null, RideFix(now - 2000, behind, VEHICLE_ACCURACY, 20.0)))
        assertTrue(placed.s < behind + 100)
        assertFalse(placed.fresh)
        assertFalse(placed.arrived)
    }

    @Test fun `arrival follows the rider, not the timetable, when the train runs late`() {
        val late = 240_000.0
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val now = arrive(3) + late
        val estimate = estimator.update(RideObservation(now, RideFix(now, at(3), 5.0, 0.0), null))
        assertTrue(estimate.arrivalMs!! - now >= arrive(5) - arrive(3) - dwellMs)
        assertTrue(abs(estimate.arrivalMs!! - (arrive(5) + late)) < dwellMs + 1000)
    }

    @Test fun `reaching the alighting stop leaves getting off to the rider`() {
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val late = arrive(5) + 600_000
        val estimate = estimator.update(RideObservation(late, null, null))
        assertTrue(estimate.shownS < stops[5].s)
        val stage = estimatedStage(transitStage(route, segments, rides, estimatedPuck(puck(at(2), false), estimate), late), estimate) as TransitStage.Riding
        assertEquals(1 to false, stage.stopsLeft to stage.alighting)
    }

    @Test fun `the puck rests on the last stop reached rather than gliding between them`() {
        val estimator = RideEstimator(stops, RideStart(at(0), t0))
        val midHop = estimator.update(RideObservation(arrive(2) + dwellMs + 60_000, null, null))
        assertTrue(midHop.s > at(2) + 200)
        assertEquals(stops[2].s, midHop.shownS, 0.0)
    }
}
