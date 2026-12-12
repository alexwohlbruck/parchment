package app.parchment.lib.guidance

import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationStep
import app.parchment.lib.transit.StationTransfer
import app.parchment.lib.transit.StationWalk
import app.parchment.lib.transit.WalkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationGuideTest {
    private fun step(instruction: String, duration: Double) = StationStep("walk", instruction, duration, distance = duration, fromLevel = -1.0, toLevel = -1.0)

    private fun walk(steps: List<StationStep>, estimate: Boolean = false) =
        StationWalk(estimate = estimate, seconds = 82.0, geometry = listOf(listOf(0.0, 0.0), listOf(1.0, 1.0)), steps = steps)

    private fun transfer(w: StationWalk) = StationTransfer(kind = "in_station", surfaces = false, seconds = 82.0, source = "graph", walk = w)

    private val changeWalk = walk(listOf(step("Follow signs for the 7", 30.0), step("Take the stairs down", 10.0), step("Board the 7", 0.0)))
    private val trip = listOf(
        GuidanceSegment("walking"),
        GuidanceSegment("transit", entrance = walk(listOf(step("Go through the fare gates", 10.0)))),
        GuidanceSegment("walking"),
        GuidanceSegment("transit", transfer = transfer(changeWalk), exit = walk(listOf(step("Take exit 2", 20.0)))),
        GuidanceSegment("walking"),
    )

    private fun toStop(segmentIndex: Int) = TransitStage.ToStop(segmentIndex, "Times Sq", 600_000.0)
    private fun waiting(segmentIndex: Int) = TransitStage.Wait(segmentIndex, "Times Sq", 600_000.0)

    @Test fun `guides a change between rides as soon as the rider heads for the next one`() {
        assertEquals("transfer:3", stationGuideTarget(trip, toStop(3), SegmentPosition(2, 5.0))?.key)
    }

    @Test fun `guides from the entrance once the rider is at the station`() {
        assertNull(stationGuideTarget(trip, toStop(1), SegmentPosition(0, 100.0)))
        assertEquals(WalkKind.Access, stationGuideTarget(trip, waiting(1), SegmentPosition(0, 300.0))?.kind)
    }

    @Test fun `guides out to the street until GPS sees the rider walking away`() {
        assertEquals("egress:3", stationGuideTarget(trip, null, SegmentPosition(4, 0.0))?.key)
        assertNull(stationGuideTarget(trip, null, SegmentPosition(4, STREET_RESUME_METERS)))
    }

    @Test fun `never narrates an estimate`() {
        val guessed = listOf(GuidanceSegment("transit"), GuidanceSegment("transit", transfer = transfer(walk(listOf(step("x", 5.0)), estimate = true))))
        assertNull(stationGuideTarget(guessed, waiting(1), null))
    }
}
