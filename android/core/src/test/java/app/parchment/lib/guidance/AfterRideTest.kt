package app.parchment.lib.guidance

import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationTransfer
import app.parchment.lib.transit.StationWalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AfterRideTest {
    private val walk = StationWalk(estimate = false, seconds = 80.0)
    private val change = StationTransfer(kind = "in_station", surfaces = false, seconds = 150.0, source = "graph", walk = walk)
    private val n = AfterRideSegment(GuidanceSegment("transit", routeType = "subway", lineName = "N", headsign = "Coney Island"), arrivalStop = "Atlantic Av")
    private val toDestination = AfterRideSegment(GuidanceSegment("walking"), duration = 240.0, endLabel = "Barclays Center")

    @Test fun `the walk out names the destination and the exit to leave by`() {
        assertEquals(AfterRide.Walk(240.0, "Barclays Center", null), afterRide(listOf(n, toDestination), 0))
        val exiting = n.copy(guided = n.guided.copy(exitLabel = "Atlantic Av & 4th Av · SE corner"))
        assertEquals("Atlantic Av & 4th Av · SE corner", (afterRide(listOf(exiting, toDestination), 0) as AfterRide.Walk).exit)
    }

    @Test fun `a change names the next line by its platform sign, with the transfer when known`() {
        val two = AfterRideSegment(
            GuidanceSegment("transit", routeType = "subway", lineName = "2", headsign = "Flatbush Av", directionLabel = "Brooklyn", transfer = change),
            lineColor = "#EE352E",
        )
        assertEquals(
            AfterRide.Transfer(NextLine("2", "#EE352E", null, "Brooklyn"), change, null),
            afterRide(listOf(n, AfterRideSegment(GuidanceSegment("walking"), duration = 150.0), two), 0),
        )
        val direct = afterRide(listOf(n, two.copy(guided = two.guided.copy(transfer = null))), 0) as AfterRide.Transfer
        assertNull(direct.transfer)
        assertEquals("Brooklyn", direct.line.toward)
    }

    @Test fun `without station data a change to a bus says how long the walk is`() {
        val bus = AfterRideSegment(GuidanceSegment("transit", routeType = "3", lineName = "B63", headsign = "Bay Ridge"))
        val after = afterRide(listOf(n, AfterRideSegment(GuidanceSegment("walking"), duration = 180.0), bus), 0) as AfterRide.Transfer
        assertNull(after.transfer)
        assertEquals(180.0, after.walkSec)
        assertEquals("Bay Ridge", after.line.toward)
    }

    @Test fun `another mode, or nothing at all, after the ride`() {
        val bike = AfterRideSegment(GuidanceSegment("cycling"), duration = 600.0, endLabel = "Home")
        assertEquals(AfterRide.Travel("cycling", 600.0, "Home"), afterRide(listOf(n, bike), 0))
        assertEquals(AfterRide.Arrive("Atlantic Av"), afterRide(listOf(n), 0))
        assertNull(afterRide(listOf(toDestination), 0))
    }
}
