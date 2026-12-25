package app.parchment.lib.transit

import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardRunsTest {
    private val base = Instant.parse("2026-11-04T08:00:00Z")
    private fun ms(minutes: Double) = base.toEpochMilli() + minutes * 60_000
    private val leg = BoardLeg.of(
        TimelineSegment(
            "s", 0, "transit", "bus", base, base, 0.0, 0.0,
            lineName = "7", lineColor = "123456", headsign = "Uptown",
            transitDetails = Json.parseToJsonElement("""{"directionId":"0","departureStop":{"location":{"lat":35,"lng":-80}}}""") as JsonObject,
        ),
    )

    private fun row(minutes: Double, line: String = "7", direction: String = "0", live: Boolean = false, cancelled: Boolean = false) =
        NearbyDeparture(shortName = line, directionId = direction, departureTime = base.plusSeconds((minutes * 60).toLong()).toString(), realTime = live, cancelled = cancelled)

    @Test
    fun `keeps the leg's line and direction, one run per minute`() {
        val pool = departurePool(listOf(row(1.0), row(1.0, live = true, cancelled = true), row(5.0, direction = "1"), row(9.0, line = "8"), row(12.0)), leg)
        val runs = boardRuns(pool, leg, ms(0.0))
        assertEquals(listOf(ms(1.0), ms(12.0)), runs.map { it.ms })
        assertTrue(runs[0].realTime)
        assertFalse(runs[0].cancelled)
        assertEquals("123456", runs[0].route?.color)
        assertEquals(Coordinates(35.0, -80.0), leg.stop)
    }

    @Test
    fun `parses a departures answer`() {
        val json = Json.parseToJsonElement(
            """[{"departures":[{"tripId":"t1","route":{"shortName":"7"},"directionId":0,"departureTime":"2026-11-04T08:04:00Z","scheduledDepartureTime":"2026-11-04T08:02:00Z","realTime":true,"delay":120}]}]""",
        )
        val row = nearbyDepartures(json).single()
        assertEquals("t1", row.tripId)
        assertEquals("0", row.directionId)
        assertEquals(ms(4.0), nearbyDepartureMs(row))
        assertTrue(row.realTime)
    }

    @Test
    fun `the booked run is its trip, else the one timetabled nearest the plan`() {
        val late = BoardRun(ms(14.0), realTime = true, scheduledMs = ms(10.0), tripId = "b")
        val runs = listOf(BoardRun(ms(5.0), scheduledMs = ms(5.0), tripId = "a"), late, BoardRun(ms(20.0), tripId = "c"))
        assertEquals("c", bookedRun(runs, "c", ms(10.0))?.tripId)
        assertEquals(late, bookedRun(runs, null, ms(10.5)))
        assertEquals(late, bookedRun(runs, "gone", ms(10.0)))
        assertNull(bookedRun(runs, null, ms(40.0)))
    }
}
