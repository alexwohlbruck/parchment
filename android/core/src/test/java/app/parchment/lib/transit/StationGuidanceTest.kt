package app.parchment.lib.transit

import app.parchment.lib.i18n.webTranslate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The web's station-walks.test.ts, transfer.test.ts and boarding.test.ts.

class StationGuidanceTest {
    private val writer = StationGuidanceWriter(webTranslate())
    private fun subway(transfer: StationTransfer? = null) = GuidanceSegment("transit", routeType = "subway", transfer = transfer)

    @Test
    fun `transfers only between station rides`() {
        val transfer = StationTransfer("in_station", surfaces = false, seconds = 150.0, source = "graph")
        val rides = listOf(subway(), GuidanceSegment("walking"), subway(transfer))
        assertEquals(transfer, stationTransfer(rides, 1))
        assertNull(stationTransfer(rides, 2))
        assertNull(stationTransfer(listOf(GuidanceSegment("transit", routeType = "bus"), subway(transfer)), 1))
        assertEquals("In-station" to listOf("2 min 30 s"), writer.transferParts(transfer))
        val out = StationTransfer("out_of_system", surfaces = true, reentryFree = false, seconds = 300.0, source = "estimated")
        assertEquals(listOf("≈ 5 min", "via street", "pay again to re-enter"), writer.transferParts(out).second)
        assertEquals(false, transfer.isEstimate)
        assertEquals(true, out.isEstimate)
        assertEquals(true, out.copy(source = "straight_line").isEstimate)
    }

    @Test
    fun `walks split by level and the street walks they replace`() {
        val inside = stationWalk(
            Json.parseToJsonElement("""{"estimate":false,"seconds":90,"geometry":{"coordinates":[[0,0],[0,1],[0,2],[0,3]]},"vertexLevels":[0,0,-1,-1],"steps":[]}""") as JsonObject,
        )
        assertEquals(listOf(3, 2), levelRuns(inside).map { it.second.size })
        val rides = listOf(subway(), GuidanceSegment("walking"), subway(StationTransfer("in_station", seconds = 90.0, source = "graph", walk = inside)))
        assertEquals(setOf(1), replacedTransferWalks(rides))
        assertEquals(listOf(WalkKind.Transfer), stationWalksAt(rides, 1).map { it.kind })
        assertEquals(listOf(-1.0 to 2, 0.0 to 3).sortedBy { it.first }, stationWalkRuns(rides).map { it.level to it.coordinates.size }.sortedBy { it.first })
    }

    @Test
    fun `boarding hint and platform walk`() {
        val position = BoardingPosition("front", 0.9, 45.0, "transfer", "the 7 · Flushing", 60.0)
        assertEquals(4, boardingCar(position))
        assertEquals("Board near the front" to "for the 7", writer.boardingText(position))
        val steps = listOf(StationStep("stairs", "Down the stairs", 20.0), StationStep("platform", "Walk along the platform", 30.0), StationStep("board", "Board", 0.0))
        assertEquals("Walk to the front of the platform", writer.stepText(steps, 1, "front"))
        assertEquals("Down 2 levels", writer.levelChangeText(-2.0))
        assertEquals("Exit at Canal St", writer.entrancePhrase(StationEntrance(role = "exit", name = "Canal St")))
        assertEquals(300.0, waitWalkSeconds(position, 300_000.0, 0.0)!!, 0.0)
        assertNull(waitWalkSeconds(position, 100_000.0, 0.0))
    }
}
