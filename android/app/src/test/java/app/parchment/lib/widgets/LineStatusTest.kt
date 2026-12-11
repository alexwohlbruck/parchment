package app.parchment.lib.widgets

import app.parchment.lib.i18n.Translate
import app.parchment.lib.transit.AlertQuery
import app.parchment.types.AlertActivePeriod
import app.parchment.types.InformedEntity
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineStatusTest {
    private val now = Instant.parse("2026-12-10T08:00:00Z").toEpochMilli()
    private val t = Translate { key, _, _ -> key }
    private val blue = WatchedLine("lynx", "501", "Blue Line", WidgetBullet("Blue", "0072CE"))
    private val gold = WatchedLine("lynx", "510", "Gold", WidgetBullet("Gold", "D4A017"))

    private fun alert(id: String, route: String, effect: String = "SIGNIFICANT_DELAYS", severity: String = "UNKNOWN_SEVERITY", feed: String = "lynx", startsInMs: Long? = null) =
        ServiceAlert(
            id, feedId = feed, effect = effect, severity = severity, header = "Header $id",
            activePeriods = startsInMs?.let { listOf(AlertActivePeriod(start = Instant.ofEpochMilli(now + it).toString())) }.orEmpty(),
            informedEntities = listOf(InformedEntity(routeId = route)),
        )

    @Test
    fun `silent with no alerts, only notices or ones still to come`() {
        assertTrue(lineProblems(listOf(blue, gold), emptyList(), now, t).isEmpty())
        assertTrue(lineProblems(listOf(blue), listOf(alert("a", "501", "ADDITIONAL_SERVICE"), alert("b", "501", startsInMs = 3_600_000)), now, t).isEmpty())
    }

    @Test
    fun `speaks up for the lines ridden, severe first`() {
        val problems = lineProblems(listOf(blue, gold), listOf(alert("a", "501"), alert("b", "510", "NO_SERVICE", "SEVERE"), alert("c", "999")), now, t)
        assertEquals(listOf("510", "501"), problems.map { it.line.routeId })
        assertTrue(problems[0].severe)
        assertEquals("Header a", problems[1].header)
        assertEquals("place.transit.alerts.effect.SIGNIFICANT_DELAYS", problems[1].label)
    }

    @Test
    fun `another feed's alert on the same route id doesn't count`() {
        assertTrue(lineProblems(listOf(blue), listOf(alert("a", "501", feed = "cats")), now, t).isEmpty())
    }

    @Test
    fun `lines at stops come once each, named by long name else bullet, asked about per feed`() {
        val route = TransitRoute("501", shortName = "Blue", longName = "Blue Line", color = "0072CE")
        val board = NearbyBoard("7th St", 35.2, -80.8, "lynx", departures = listOf(TransitDeparture(route = route), TransitDeparture(route = route), TransitDeparture(route = TransitRoute("510", shortName = "Gold"))))
        val lines = watchedLines(listOf(board)) { r, _ -> WidgetBullet(r.shortName.orEmpty()) }
        assertEquals(listOf("Blue Line", "Gold"), lines.map { it.name }.sorted())
        assertEquals(listOf(AlertQuery("lynx", routeIds = lines.map { it.routeId })), lineAlertQueries(lines))
        assertEquals("/transit/route/lynx/501", blue.path)
    }
}
