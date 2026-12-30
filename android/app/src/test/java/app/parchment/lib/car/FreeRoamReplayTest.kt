package app.parchment.lib.car

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.DrivingSpeed
import app.parchment.lib.guidance.Fix
import app.parchment.lib.location.FixGate
import app.parchment.lib.location.FixVerdict
import app.parchment.lib.location.Road
import app.parchment.lib.location.RoadMatcher
import app.parchment.lib.location.metresBetween
import app.parchment.lib.location.offset
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One-second car fixes, with distances in local metres. Exercise the same motion classes used by both maps. */
class FreeRoamReplayTest {
    private val origin = Coordinates(35.22, -80.82)
    private fun at(east: Double, north: Double) = offset(origin, east, north)
    private fun street(x: Double) = Road(listOf(at(x, -100.0), at(x, 500.0)), oneway = 1)

    @Test fun parallelStreetDoesNotStealThePuckWhenTheFixDriftsPastHalfway() {
        val gate = FixGate()
        val matcher = RoadMatcher()
        val tracker = RoamTracker()
        val streets = listOf(street(14.0), street(0.0))
        for (i in 0..14) {
            val t = i.toDouble()
            val x = if (i in 4..10) 9.0 else 3.0
            assertEquals(FixVerdict.Accepted, gate.push(Fix(t, at(x, 15 * t), 9.0, 15.0, 4.0)))
            val track = gate.estimate(t)!!
            val snap = matcher.match(track, streets)!!
            tracker.push(snap.position, track.speed, snap.bearing, t)
            val pose = tracker.sample(t + 0.5)!!
            assertEquals(0.0, metresBetween(origin, pose.position).first, 0.2)
            assertEquals(0.0, pose.heading!!, 0.1)
            if (i == 9) {
                // A renderer supplying no road candidates would leave this fix on the wrong side.
                assertTrue(metresBetween(origin, track.position).first > 7.0)
                assertNull(RoadMatcher().match(track, emptyList()))
            }
        }
    }

    @Test fun measuredSpeedTracksAccelerationAndBrakingWhileThePuckGlidesToAStop() {
        val gate = FixGate()
        val speed = DrivingSpeed()
        val tracker = RoamTracker()
        val samples = listOf(5.0, 8.0, 11.0, 14.0, 17.0, 17.0, 13.0, 9.0, 5.0, 0.0, 0.0, 0.0)
        var north = 0.0
        for ((i, value) in samples.withIndex()) {
            if (i > 0) north += (samples[i - 1] + value) / 2
            val t = i.toDouble()
            val fix = Fix(t, at(0.0, north), 4.0, value, if (value > 0) 0.0 else null)
            assertEquals(FixVerdict.Accepted, gate.push(fix))
            assertTrue(speed.gps(fix, t))
            assertEquals(value, speed.value(t)!!, 0.01)
            val track = gate.estimate(t)!!
            tracker.push(track.position, track.speed, track.heading, t)
            assertEquals(value, tracker.sample(t + 0.5)!!.speed, 1.0)
        }
        assertTrue(distanceMeters(at(0.0, north), tracker.sample(12.0)!!.position) < 2.0)
    }

    @Test fun aBendDuringSignalLossCarriesTheEstimateOnAlongTheRoad() {
        val gate = FixGate()
        val matcher = RoadMatcher()
        val bend = Road(listOf(at(0.0, -50.0), at(0.0, 30.0), at(90.0, 150.0)))
        gate.push(Fix(0.0, origin, 5.0, 15.0, 0.0))
        matcher.match(gate.estimate(0.0)!!, listOf(bend))
        val coast = gate.estimate(3.0)!!
        assertTrue(coast.estimated)
        val snap = matcher.match(coast, listOf(bend))!!
        assertEquals(36.87, snap.bearing, 0.1)
        gate.follow(coast.t, snap.position, snap.bearing)
        val later = gate.estimate(5.0)!!
        assertEquals(18.0, metresBetween(snap.position, later.position).first, 0.2)
        assertEquals(24.0, metresBetween(snap.position, later.position).second, 0.2)
        assertTrue(distanceMeters(at(0.0, 75.0), later.position) > 20.0)
    }

    @Test fun aBendWorksInReverseButCannotTakeAnExitOrUseAnUnconfirmedTurn() {
        val gate = FixGate()
        gate.push(Fix(0.0, origin, 5.0, 15.0, 0.0))
        val bend = Road(listOf(at(90.0, 150.0), at(0.0, 30.0), at(0.0, -50.0)), oneway = -1)
        val exit = Road(listOf(at(0.0, 30.0), at(-65.0, 120.0)))
        val cross = Road(listOf(at(-50.0, 30.0), at(50.0, 30.0)))
        val nearby = Road(listOf(at(14.0, -50.0), at(14.0, 160.0)), oneway = 1)
        val sharp = Road(listOf(at(0.0, -50.0), at(0.0, 30.0), at(50.0, 30.0)))
        val coast = gate.estimate(3.0)!!
        fun bearing(vararg roads: Road, estimated: Boolean = true): Double {
            val matcher = RoadMatcher()
            matcher.match(gate.estimate(0.0)!!, roads.toList())
            return matcher.match(coast.copy(estimated = estimated), roads.toList())!!.bearing
        }
        assertEquals(36.87, bearing(bend, nearby), 0.1)
        assertEquals(0.0, bearing(bend, exit), 0.1)
        assertEquals(0.0, bearing(bend, cross), 0.1)
        assertEquals(0.0, bearing(sharp), 0.1)
        assertEquals(0.0, bearing(bend, estimated = false), 0.1)
        assertEquals(0.0, RoadMatcher().match(coast, listOf(bend))!!.bearing, 0.1)
    }

    @Test fun delayedGpsCannotRestartTheSpeedometerOrMoveTheCarBackAfterACorner() {
        val gate = FixGate()
        val speed = DrivingSpeed()
        val matcher = RoadMatcher()
        val roads = listOf(street(0.0), Road(listOf(at(-60.0, 0.0), at(60.0, 0.0))))
        val approach = Fix(0.0, at(0.0, -5.0), 3.0, 5.0, 0.0)
        gate.push(approach)
        speed.gps(approach, 0.0)
        assertEquals(0.0, matcher.match(gate.estimate(0.0)!!, roads)!!.bearing, 0.1)
        val turn = Fix(2.0, at(5.0, 0.0), 3.0, 5.0, 90.0)
        assertEquals(FixVerdict.Accepted, gate.push(turn))
        assertTrue(speed.gps(turn, 2.0))
        val after = gate.estimate(2.0)!!
        assertEquals(90.0, matcher.match(after, roads)!!.bearing, 0.1)
        assertEquals(FixVerdict.Stale, gate.push(approach))
        assertEquals(after, gate.estimate(2.0))
        assertFalse(speed.gps(approach, 7.0))
        assertNull(speed.value(7.0))
        assertTrue(gate.estimate(7.0)!!.estimated)
    }

    private val crossing = Road(listOf(at(-70.0, 0.0), at(70.0, 0.0)))

    @Test fun aFalseRightCourseAtTheCrossingDoesNotSteerThePuckBetweenFixes() {
        val gate = FixGate()
        val matcher = RoadMatcher()
        val tracker = RoamTracker()
        val lanes = RoamLaneCenter()
        val through = carRoad(listOf(at(0.0, -60.0), at(0.0, 60.0)), mapOf(
            "highway" to "tertiary", "lanes" to "4", "lanes:forward" to "3",
            "turn:lanes:forward" to "left|none|right",
        ))!!
        for (i in 0..8) {
            val t = i.toDouble()
            val course = if (i == 4) 90.0 else 0.0
            gate.push(Fix(t, at(4.95, 5.0 * (i - 4)), 6.0, 5.0, course))
            val track = gate.estimate(t)!!
            val snap = matcher.match(track, listOf(crossing, through))!!
            tracker.push(lanes.position(track, snap), track.speed, snap.bearing, t)
            val pose = tracker.sample(t + 0.9)!!
            assertEquals("course at $i", 0.0, pose.heading!!, 0.1)
            assertEquals("through lane at $i", 4.95, metresBetween(origin, pose.position).first, 0.1)
        }
    }

    @Test fun aStopAndNoisyRestartAtASplitWayWaitForActualTurnTravel() {
        for (direction in listOf(-1.0, 0.0, 1.0)) {
            val gate = FixGate()
            val matcher = RoadMatcher()
            val roads = listOf(crossing, Road(listOf(at(0.0, -50.0), origin)), Road(listOf(origin, at(0.0, 50.0))))
            fun drive(t: Int, x: Double, y: Double, speed: Double, course: Double): Double {
                val time = t.toDouble()
                assertEquals(FixVerdict.Accepted, gate.push(Fix(time, at(x, y), 4.0, speed, course)))
                val track = gate.estimate(time)!!
                val snap = matcher.match(track, roads)!!
                assertEquals(snap, matcher.match(track, roads))
                return snap.bearing
            }
            drive(0, 0.0, -8.0, 5.0, 0.0)
            drive(1, 0.0, -3.0, 4.0, 0.0)
            for (i in 2..8) assertEquals(0.0, drive(i, 1.0, -1.0, 0.4, 90.0), 0.1)
            assertEquals(0.0, drive(9, 1.0, 0.0, 4.5, 90.0), 0.1)
            val course = (360.0 + 90.0 * direction) % 360
            for (i in 1..3) {
                val travel = i * 5.0
                assertEquals(course, drive(9 + i, direction * travel, if (direction == 0.0) travel else 0.0, 5.0, course), 0.1)
            }
        }
    }

    @Test fun aReversalCanReturnAlongTheSameStreet() {
        val matcher = RoadMatcher()
        val gate = FixGate()
        val roads = listOf(street(0.0).copy(oneway = 0))
        gate.push(Fix(0.0, origin, 3.0, 5.0, 0.0))
        matcher.match(gate.estimate(0.0)!!, roads)
        gate.push(Fix(3.0, at(0.0, -6.0), 3.0, 5.0, 180.0))
        assertEquals(180.0, matcher.match(gate.estimate(3.0)!!, roads)!!.bearing, 0.1)
    }
}
