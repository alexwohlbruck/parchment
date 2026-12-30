package app.parchment.lib.car

import app.parchment.lib.location.Road
import app.parchment.lib.location.RoadMatcher
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.metresBetween
import app.parchment.lib.location.offset
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoamLaneCenterTest {
    private val origin = Coordinates(35.220998, -80.8185736)
    private fun at(x: Double, y: Double) = offset(origin, x, y)
    private fun street(vararg tags: Pair<String, String>, east: Double = 0.0) =
        carRoad(listOf(at(east, -500.0), at(east, 500.0)), mapOf("highway" to "tertiary", *tags))!!

    private val divided = street("oneway" to "yes", "lanes" to "3")
    private val hawthorne = street("lanes" to "4", "lanes:forward" to "3", "lanes:backward" to "1",
        "cycleway:both" to "lane", "turn:lanes:forward" to "left|none|right")

    private inner class Replay(vararg val roads: Road) {
        val lanes = RoamLaneCenter()
        val matcher = RoadMatcher()

        fun east(t: Int, x: Double, heading: Double? = 0.0, accuracy: Double = 1.0, speed: Double = 10.0,
                 estimated: Boolean = false, sigma: Double = accuracy): Double {
            val y = if (heading == 180.0) -10.0 * t else 10.0 * t
            val track = TrackedPosition(t.toDouble(), at(x, y), speed, heading, sigma, accuracy, estimated)
            val snap = matcher.match(track, roads.toList())
            return metresBetween(origin, lanes.position(track, snap)).first
        }
    }

    @Test fun aSingleLaneInEachDirectionUsesTravelSideAndMeasuredWidth() {
        val road = street("lanes" to "2", "width" to "7")
        assertEquals(1.75, Replay(road).east(1, 0.0), 0.05)
        assertEquals(-1.75, Replay(road).east(1, 0.0, 180.0), 0.05)
        val left = street("lanes" to "2", "driving_side" to "left")
        assertEquals(-1.65, Replay(left).east(1, 0.0), 0.05)
        assertEquals(1.65, Replay(left).east(1, 0.0, 180.0), 0.05)
    }

    @Test fun asymmetricHawthorneApproachUsesTheDividerAndExcludesBikeLanes() {
        assertEquals(-1.65, Replay(hawthorne).east(1, -1.0, 180.0), 0.05)
        val north = Replay(hawthorne)
        assertEquals(4.95, north.east(1, 8.2), 0.05)
        assertEquals(4.95, north.east(2, 8.3), 0.05)
        assertEquals(8.25, north.east(3, 8.1), 0.05)
    }

    @Test fun aDividedRoadNeedsDistinctPreciseReadingsAndRejectsOneFrameJumps() {
        val north = Replay(divided)
        repeat(5) { assertEquals(0.0, north.east(1, 3.3), 0.05) }
        assertEquals(0.0, north.east(2, 3.2), 0.05)
        assertEquals(3.3, north.east(3, 3.4), 0.05)
        assertEquals(3.3, north.east(4, -3.3), 0.05)
        assertEquals(3.3, north.east(5, 3.2), 0.05)
        north.lanes.reset()
        assertEquals(0.0, north.east(6, 3.2), 0.05)
        val reverse = Replay(street("oneway" to "-1", "lanes" to "3"))
        for (t in 1..3) assertEquals(if (t < 3) 0.0 else -3.3, reverse.east(t, -3.2, 180.0), 0.05)
    }

    @Test fun weakOrEstimatedReadingsCannotEstablishALaneOrJumpToAParallelRoad() {
        val weak = Replay(divided, street("oneway" to "yes", "lanes" to "3", east = 14.0))
        for (t in 0..8) {
            assertEquals(0.0, weak.east(t, if (t == 0) 3.3 else 8.0, accuracy = 9.0), 0.05)
        }
        val tunnel = Replay(divided)
        val uncertain = Replay(divided)
        val straddling = Replay(divided)
        for (t in 1..6) {
            assertEquals(0.0, tunnel.east(t, 3.3, estimated = true), 0.05)
            assertEquals(0.0, uncertain.east(t, 3.3, sigma = 5.0), 0.05)
            assertEquals(0.0, straddling.east(t, 1.65), 0.05)
        }
    }

    @Test fun brakingAtAnIntersectionDoesNotChooseTheLaneOfTheNextStreet() {
        val cross = carRoad(
            listOf(at(-100.0, 30.0), at(100.0, 30.0)),
            mapOf("highway" to "tertiary", "oneway" to "yes", "lanes" to "3"),
        )!!
        val car = Replay(divided, cross)
        for (t in 1..3) car.east(t, 3.3)
        // A perpendicular street with an identical lane layout starts with its own evidence.
        val turning = TrackedPosition(4.0, at(10.0, 26.7), 6.0, 90.0, 1.0, 1.0, false)
        val snap = car.matcher.match(turning, car.roads.toList())!!
        assertEquals(90.0, snap.bearing, 0.1)
        assertEquals(30.0, metresBetween(origin, car.lanes.position(turning, snap)).second, 0.05)
        val slow = Replay(divided)
        assertEquals(0.0, slow.east(1, 3.3), 0.05)
        for (t in 2..5) assertEquals(0.0, slow.east(t, 3.3, speed = 1.0), 0.05)
    }

    @Test fun noDirectionNoLaneCountOrNoMatchDoesNotCreateAnOffset() {
        assertEquals(0.0, Replay(hawthorne).east(1, 0.5, heading = null), 0.05)
        assertEquals(0.0, Replay(street()).east(1, 1.0), 0.05)
        assertEquals(3.0, Replay().east(1, 3.0), 0.05)
        assertNull(carRoad(listOf(origin, at(10.0, 10.0)), mapOf("highway" to "footway")))
    }

    @Test fun taggedMapLibreTurnBaysAreNotThroughLanesEvenWithWeakGps() {
        val points = listOf(at(0.0, -500.0), at(0.0, 500.0))
        val road = requireNotNull(carRoad(points, mapOf(
            "highway" to "tertiary", "lanes" to "3", "lanes:forward" to "2", "lanes:backward" to "1",
            "turn:lanes:forward" to "left|through;right", "driving_side" to "right",
        ), divider = false))
        assertEquals(3.3, Replay(road).east(1, 0.2, accuracy = 7.0), 0.05)
        assertEquals(-3.3, Replay(road).east(1, -0.2, heading = 180.0, accuracy = 7.0), 0.05)
    }
}
