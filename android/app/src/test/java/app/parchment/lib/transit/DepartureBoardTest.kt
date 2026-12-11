package app.parchment.lib.transit

import app.parchment.lib.directions.webTranslate
import app.parchment.types.Coordinates
import app.parchment.types.InformedEntity
import app.parchment.types.NearbyDeparture
import app.parchment.types.ServiceAlert
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's departure-board.test.ts, run-tracking.test.ts and depCountdown in trip-display.test.ts.

class DepartureBoardTest {
    private val t = webTranslate()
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
    fun `windows past and upcoming runs`() {
        val runs = (0 until 30).map { BoardRun(ms(it * 5.0 - 60)) }
        val window = boardWindow(runs, ms(0.0), ms(70.0))
        assertEquals(ms(-40.0), window.first().ms, 0.0)
        assertEquals(ms(75.0), window.last().ms, 0.0)
        assertEquals(8 + 12, boardWindow(runs, ms(0.0), ms(0.0)).size)
    }

    @Test
    fun `untracked runs before a tracked one may not run`() {
        val a = BoardRun(ms(1.0), route = BoardRoute("7"))
        val b = BoardRun(ms(5.0), realTime = true, route = BoardRoute("7"))
        assertTrue(mayNotRun(a, listOf(a, b)))
        assertFalse(mayNotRun(b, listOf(a, b)))
        assertFalse(mayNotRun(a, listOf(a, BoardRun(ms(5.0), realTime = true, route = BoardRoute("8")))))
    }

    @Test
    fun `countdown words`() {
        assertEquals("3m ago", depCountdown(ms(-3.0), ms(0.0), t).lead)
        assertEquals("departed", depCountdown(ms(-61.0), ms(0.0), t).lead)
        assertEquals(Countdown("now", true), depCountdown(ms(0.2), ms(0.0), t))
        assertEquals("4 min", depCountdown(ms(4.0), ms(0.0), t).lead)
        assertEquals("1h 5m", depCountdown(ms(65.0), ms(0.0), t).lead)
    }

    @Test
    fun `a late run shows its timetable and a run alert finds its chip`() {
        val clock: (Instant) -> String = { it.toString() }
        val run = BoardRun(ms(14.0), realTime = true, delaySec = 240.0, scheduledMs = ms(10.0))
        val chip = boardChip(run, leg, planned = false, reach = Reach.Ok, now = ms(0.0), alert = null, doubtful = false, t = t, clock = clock)
        assertNotNull(chip.scheduled)
        assertTrue(chip.title.endsWith("4 min late"))
        assertFalse(boardChip(run.copy(cancelled = true), leg, false, Reach.Ok, ms(0.0), null, true, t, clock).mayNotRun)
        val alert = ServiceAlert(id = "a", informedEntities = listOf(InformedEntity(tripId = "T9")))
        assertEquals("a", runAlert(listOf(alert), "mta_T9")?.id)
    }

    @Test
    fun `the best run is the first catchable one, never cancelled`() {
        val runs = listOf(BoardRun(ms(1.0)), BoardRun(ms(4.0), cancelled = true), BoardRun(ms(8.0)))
        val best = bestCatchableRun(runs, null) { if (it.ms < ms(3.0)) Reach.Departed else Reach.Ok }
        assertEquals(ms(8.0), best!!.ms, 0.0)
    }
}
