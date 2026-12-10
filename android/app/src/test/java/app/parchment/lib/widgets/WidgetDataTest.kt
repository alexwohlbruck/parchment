package app.parchment.lib.widgets

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WidgetDataTest {
    private val noon = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli()
    private fun at(minutes: Int) = noon + minutes * 60_000L
    private fun run(minutes: Int) = WidgetDeparture("1", headsign = "Uptown", atMs = at(minutes))

    @Test
    fun `boards flatten soonest first, leaving out cancelled runs and runs without a time or line`() {
        val json = Json.parseToJsonElement(
            """
            [
              {"departures": [
                {"departureTime": "2026-12-10T12:09:00Z", "headsign": "Uptown", "realTime": true, "route": {"shortName": "Blue", "color": "0055aa", "textColor": "ffffff"}},
                {"departureTime": "2026-12-10T12:03:00Z", "cancelled": true, "route": {"shortName": "Blue"}},
                {"headsign": "No time", "route": {"shortName": "Blue"}},
                {"departureTime": "2026-12-10T12:05:00Z", "headsign": "Nowhere"}
              ]},
              {"departures": [
                {"departureTime": "2026-12-10T12:04:00-05:00", "route": {"longName": "Gold Line"}}
              ]}
            ]
            """,
        )
        assertEquals(
            listOf(
                WidgetDeparture("Blue", "0055aa", "ffffff", "Uptown", at(9), realtime = true),
                WidgetDeparture("Gold Line", headsign = "Gold Line", atMs = at(304)),
            ),
            widgetDepartures(json),
        )
        assertEquals(emptyList<WidgetDeparture>(), widgetDepartures(Json.parseToJsonElement("{}") as JsonElement))
    }

    @Test
    fun `upcoming keeps a run a minute after it leaves`() {
        val runs = listOf(run(-2), run(0), run(5), run(9))
        assertEquals(listOf(run(0), run(5)), upcoming(runs, at(0) + 30_000, 2))
    }

    @Test
    fun `reload once the second run has gone, but not within ten minutes`() {
        assertEquals(26 * 60_000L, departuresReloadDelayMs(listOf(run(3), run(25), run(40)), at(0)))
        assertEquals(MIN_DEPARTURES_RELOAD_MS, departuresReloadDelayMs(listOf(run(1), run(2)), at(0)))
        assertNull(departuresReloadDelayMs(listOf(run(3)), at(0)))
    }

    @Test
    fun `trip time is due every half hour by day and every two hours at night`() {
        val trip = TripTime(fetchedAtMs = at(0), seconds = 600.0, mode = "driving")
        assertTrue(tripTimeDue(null, at(0), 12))
        assertFalse(tripTimeDue(trip, at(29), 12))
        assertTrue(tripTimeDue(trip, at(30), 12))
        assertFalse(tripTimeDue(trip, at(90), 2))
        assertTrue(tripTimeDue(trip, at(120), 2))
    }
}
