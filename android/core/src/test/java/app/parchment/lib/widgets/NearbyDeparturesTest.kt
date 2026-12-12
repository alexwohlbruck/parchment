package app.parchment.lib.widgets

import app.parchment.types.AlertActivePeriod
import app.parchment.types.Coordinates
import app.parchment.types.InformedEntity
import app.parchment.types.ServiceAlert
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyDeparturesTest {
    private val now = Instant.parse("2026-12-10T18:00:00Z").toEpochMilli()
    private val here = Coordinates(40.7527, -73.9772)
    private fun at(minutes: Int) = Instant.ofEpochMilli(now + minutes * 60_000L).toString()

    private fun run(route: String, headsign: String, minutes: Int, live: Boolean = false, cancelled: Boolean = false) =
        """{"departureTime":"${at(minutes)}","headsign":"$headsign","realTime":$live,"cancelled":$cancelled,"route":{"id":"$route","shortName":"$route"}}"""

    private fun board(name: String, distance: Int, vararg runs: String) =
        """{"stop":{"name":"$name","lat":40.752,"lng":-73.977,"distance":$distance,"feedId":"nyct"},"departures":[${runs.joinToString(",")}]}"""

    private fun stations(vararg boards: String, max: Int = 2) =
        nearbyStations(nearbyBoards(Json.parseToJsonElement("[${boards.joinToString(",")}]")), here, now, "", max) { route, _ -> WidgetBullet(route.shortName.orEmpty()) }

    @Test
    fun `platforms of one station merge and the nearest comes first`() {
        val result = stations(
            board("Times Sq", 900, run("1", "Uptown", 2)),
            board("Grand Central – 42 St", 120, run("7", "Flushing", 4)),
            board("Grand Central - 42 st", 80, run("4", "Woodlawn", 6)),
        )
        assertEquals(listOf("Grand Central – 42 St", "Times Sq"), result.map { it.name })
        assertEquals(80.0, result[0].distance, 0.0)
        assertEquals(listOf("7", "4"), result[0].lines.map { it.bullet.label })
    }

    @Test
    fun `one row per line and direction with its next three runs, cancelled runs left out`() {
        val lines = stations(
            board(
                "Grand Central", 50, run("7", "Flushing", 10), run("7", "Flushing", 4, live = true), run("7", "Flushing", 17),
                run("7", "Flushing", 25), run("7", "Hudson Yards", 2), run("7", "Flushing", 1, cancelled = true),
            ),
        )[0].lines
        assertEquals(listOf("Hudson Yards", "Flushing"), lines.map { it.headsign })
        assertEquals(listOf(4, 10, 17).map { now + it * 60_000L }, lines[1].departuresMs)
        assertTrue(lines[1].realtime)
    }

    @Test
    fun `alerts in effect mark their lines only`() {
        val alerts = listOf(
            ServiceAlert("a", effect = "SIGNIFICANT_DELAYS", informedEntities = listOf(InformedEntity(routeId = "7"))),
            ServiceAlert("b", activePeriods = listOf(AlertActivePeriod(start = at(60))), informedEntities = listOf(InformedEntity(routeId = "4"))),
        )
        val marked = markAlerts(stations(board("Grand Central", 50, run("7", "Flushing", 3), run("4", "Woodlawn", 5))), alerts, now)
        assertEquals(listOf(true, false), marked[0].lines.map { it.alert })
    }

    @Test
    fun `later moments drop runs gone by, and the board is fetched again after the second run`() {
        val result = stations(board("Grand Central", 50, run("7", "Flushing", 2), run("7", "Flushing", 9), run("4", "Woodlawn", 5)))
        assertEquals(listOf("Woodlawn", "Flushing"), nearbyAt(now + 3 * 60_000L, result)[0].lines.map { it.headsign })
        assertEquals(MIN_DEPARTURES_RELOAD_MS, nearbyReloadDelayMs(result, now))
        assertNull(nearbyReloadDelayMs(nearbyAt(now + 6 * 60_000L, result), now + 6 * 60_000L))
    }
}
