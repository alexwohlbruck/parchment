package app.parchment.lib.car

import app.parchment.lib.location.Road
import app.parchment.lib.location.RoadMatcher
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.metresBetween
import app.parchment.lib.location.offset
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

/** Synthetic rendered lane lines in local metres, with the 3+1 layout on Charlotte's Hawthorne Lane. */
class MotorLaneReplayTest {
    private val origin = Coordinates(35.220998, -80.8185736)
    private fun at(x: Double, y: Double) = offset(origin, x, y)
    private val road = Road(listOf(at(0.0, -500.0), at(0.0, 500.0)))
    private fun lane(group: String, index: Int, x: Double, turn: Boolean = false, south: Boolean = false): MotorLane {
        val points = listOf(at(x, -500.0), at(x, 500.0))
        return MotorLane(group, index, 3.3, turn, if (south) points.reversed() else points)
    }

    private val hawthorne = listOf(
        lane("north", 0, 1.65, turn = true), lane("north", 1, 4.95), lane("north", 2, 8.25, turn = true),
        lane("south", 0, -1.65, south = true),
    )

    private inner class Drive {
        val matcher = RoadMatcher()
        val laneCenter = RoamLaneCenter()

        fun east(t: Int, x: Double, lines: List<MotorLane>, accuracy: Double = 1.0, south: Boolean = false,
                 estimated: Boolean = false): Double {
            val track = TrackedPosition(
                t.toDouble(), at(x, (if (south) -10.0 else 10.0) * t), 10.0, if (south) 180.0 else 0.0,
                accuracy, accuracy, estimated,
            )
            val snap = matcher.match(track, listOf(road))!!
            val shown = laneCenter.position(track, snap, lines)
            assertEquals(0.0, metresBetween(origin, snap.position).first, 0.05)
            return metresBetween(origin, shown).first
        }
    }

    @Test fun theOnlyThroughLaneWinsUntilThreeDistinctFixesSupportATurnLane() {
        val car = Drive()
        repeat(4) { assertEquals(4.95, car.east(1, 8.25, hawthorne), 0.05) }
        assertEquals(4.95, car.east(2, 8.3, hawthorne), 0.05)
        assertEquals(8.25, car.east(3, 8.15, hawthorne), 0.05)
        assertEquals(8.25, car.east(4, 1.65, hawthorne), 0.05)
        assertEquals(8.25, car.east(5, 1.65, hawthorne), 0.05)
        assertEquals(1.65, car.east(6, 1.65, hawthorne), 0.05)
    }

    @Test fun noisyOrEstimatedPositionsCannotInventATurn() {
        val noisy = Drive()
        val coasting = Drive()
        for (t in 1..6) {
            assertEquals(4.95, noisy.east(t, 8.2, hawthorne, accuracy = 7.0), 0.05)
            assertEquals(4.95, coasting.east(t, 8.2, hawthorne, estimated = t > 1), 0.05)
        }
    }

    @Test fun useActualTravelDirectionEvenWithLeftHandTraffic() {
        assertEquals(-1.65, Drive().east(1, 0.0, hawthorne, south = true), 0.05)
        val left = listOf(lane("north", 0, -1.8), lane("south", 0, 1.8, south = true))
        assertEquals(-1.8, Drive().east(1, 0.0, left), 0.05)
        assertEquals(1.8, Drive().east(1, 0.0, left, south = true), 0.05)
    }

    @Test fun ignoreCrossTrafficDistantParallelRoadsAndAmbiguousExits() {
        val parallel = lane("frontage", 0, 14.0)
        val crossing = MotorLane("east", 0, 3.3, false, listOf(at(-50.0, 10.0), at(50.0, 10.0)))
        assertEquals(0.0, Drive().east(1, 1.0, listOf(crossing, parallel)), 0.05)
        assertEquals(4.95, Drive().east(1, 1.0, hawthorne + crossing + parallel), 0.05)
        val fork = listOf(lane("main", 0, 1.65), lane("exit", 0, -1.65))
        assertEquals(0.0, Drive().east(1, 0.0, fork), 0.05)
    }

    @Test fun holdAProvenThroughLaneAcrossBriefNoiseAndRenumberingButExpireIt() {
        val drive = Drive()
        val initial = listOf(lane("first", 0, -1.65), lane("first", 1, 1.65))
        val changed = listOf(lane("new", 0, -4.95, turn = true), lane("new", 1, -1.65), lane("new", 2, 1.65))
        for (t in 1..3) drive.east(t, 1.65, initial)
        assertEquals(1.65, drive.east(4, -0.4, initial, accuracy = 6.0), 0.05)
        assertEquals(1.65, drive.east(5, 0.0, changed, accuracy = 6.0), 0.05)
        for (t in 6..8) assertEquals(1.65, drive.east(t, 0.0, changed, estimated = true), 0.05)
        assertEquals(0.0, drive.east(9, 0.0, changed, estimated = true), 0.05)
    }

    @Test fun aWayBoundaryDiscardsPartialTurnLaneEvidence() {
        val drive = Drive()
        drive.east(1, 8.25, hawthorne)
        drive.east(2, 8.25, hawthorne)
        val renamed = hawthorne.map { it.copy(group = it.group + "-new") }
        assertEquals(4.95, drive.east(3, 8.25, renamed), 0.05)
        assertEquals(4.95, drive.east(4, 8.25, renamed), 0.05)
        assertEquals(8.25, drive.east(5, 8.25, renamed), 0.05)
    }

    @Test fun aClippedBaseRoadCanOnlyShiftAlongAConfirmedContinuousLane() {
        val roadEnd = at(0.0, 15.0)
        val clipped = Road(listOf(roadEnd, at(0.0, 500.0)))
        val lane = lane("eastbound", 0, 1.65)
        val roadMatcher = RoadMatcher()
        val center = RoamLaneCenter()
        for (t in 1..3) {
            val track = TrackedPosition(t.toDouble(), at(1.65, 7.0 + t), 5.0, 0.0, 1.0, 1.0, false)
            val snap = requireNotNull(roadMatcher.match(track, listOf(clipped)))
            val shown = center.position(track, snap, listOf(lane))
            assertEquals(15.0, metresBetween(origin, snap.position).second, 0.05)
            assertEquals(if (t < 3) 15.0 else 10.0, metresBetween(origin, shown).second, 0.05)
        }
    }
}
