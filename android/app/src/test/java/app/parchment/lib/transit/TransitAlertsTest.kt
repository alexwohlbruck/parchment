package app.parchment.lib.transit

import app.parchment.lib.directions.webTranslate
import app.parchment.types.AlertActivePeriod
import app.parchment.types.InformedEntity
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's transit-alerts.test.ts, alert-service-overrides.test.ts (the stop half) and ServiceAlerts' `when`.

private val NOW: Instant = Instant.parse("2026-08-18T12:00:00Z")
private const val HOUR = 3600L

private fun alert(
    id: String = "feed_a1",
    effect: String = "DETOUR",
    severity: String = "WARNING",
    periods: List<Pair<Long?, Long?>> = emptyList(),
    entities: List<InformedEntity> = listOf(InformedEntity(routeId = "B48")),
    postedAt: String? = null,
) = ServiceAlert(
    id = id, feedId = "feed", cause = "CONSTRUCTION", effect = effect, severity = severity, header = "Southbound B48 buses are detoured",
    activePeriods = periods.map { (s, e) -> AlertActivePeriod(s?.let { NOW.plusSeconds(it).toString() }, e?.let { NOW.plusSeconds(it).toString() }) },
    informedEntities = entities, postedAt = postedAt,
)

class TransitAlertsTest {
    private val t = webTranslate()

    @Test
    fun `rank by declared severity, else by what the effect implies`() {
        assertEquals(3, alertRank(alert(severity = "SEVERE")))
        assertEquals(1, alertRank(alert(severity = "INFO")))
        assertEquals(3, alertRank(alert(severity = "UNKNOWN_SEVERITY", effect = "NO_SERVICE")))
        assertEquals(2, alertRank(alert(severity = "UNKNOWN_SEVERITY", effect = "DETOUR")))
        assertEquals(0, alertRank(alert(severity = "UNKNOWN_SEVERITY", effect = "OTHER_EFFECT")))
        assertEquals(AlertTone.Severe, alertTone(alert(severity = "UNKNOWN_SEVERITY", effect = "NO_SERVICE")))
        assertEquals(AlertTone.Info, alertTone(alert(severity = "INFO", effect = "OTHER_EFFECT")))
    }

    @Test
    fun `labels name the effect, fall back to severity, then the title`() {
        assertEquals("DETOUR", alertEffectKey(alert()))
        assertEquals("SEVERE", alertEffectKey(alert(effect = "OTHER_EFFECT", severity = "SEVERE")))
        assertNull(alertEffectKey(alert(effect = "OTHER_EFFECT", severity = "INFO")))
        assertEquals("Detour", alertLabel(alert(), t))
        assertEquals("Service alert", alertLabel(alert(effect = "OTHER_EFFECT", severity = "INFO"), t))
    }

    @Test
    fun `starts, ends and the worst of a set`() {
        val a = alert(periods = listOf(-2 * HOUR to -HOUR, 4 * HOUR to 8 * HOUR))
        assertEquals(NOW.minusSeconds(2 * HOUR), alertStart(a))
        assertEquals(NOW.plusSeconds(8 * HOUR), alertEnd(a))
        assertNull(alertStart(alert(periods = listOf(null to HOUR))))
        assertEquals("b", worstAlert(listOf(alert(id = "a", severity = "INFO"), alert(id = "b", severity = "SEVERE")))?.id)
        assertNull(worstAlert(emptyList()))
    }

    @Test
    fun `in effect only while a window is open`() {
        val open = alert(periods = listOf(-HOUR to HOUR))
        assertTrue(isInEffect(open, NOW))
        assertFalse(isUpcoming(open, NOW))
        val overnight = alert(periods = listOf(-48 * HOUR to -44 * HOUR, 4 * HOUR to 8 * HOUR))
        assertFalse(isInEffect(overnight, NOW))
        assertTrue(isUpcoming(overnight, NOW))
        assertEquals(NOW.plusSeconds(4 * HOUR), nextStart(overnight, NOW))
        assertTrue(isInEffect(alert(), NOW))
        val done = alert(periods = listOf(-4 * HOUR to -HOUR))
        assertFalse(isInEffect(done, NOW))
        assertFalse(isUpcoming(done, NOW))
    }

    @Test
    fun `relevance puts now first, by rank, then scheduled by start`() {
        val liveMinor = alert(id = "live-minor", severity = "INFO", effect = "OTHER_EFFECT", periods = listOf(-HOUR to HOUR))
        val liveSevere = alert(id = "live-severe", severity = "SEVERE", effect = "NO_SERVICE", periods = listOf(-HOUR to HOUR))
        val laterSevere = alert(id = "later-severe", severity = "SEVERE", effect = "NO_SERVICE", periods = listOf(48 * HOUR to 52 * HOUR))
        val laterTonight = alert(id = "later-tonight", periods = listOf(4 * HOUR to 8 * HOUR))
        assertEquals(listOf("live-minor", "later-severe"), sortByRelevance(listOf(laterSevere, liveMinor), NOW).map { it.id })
        assertEquals(listOf("live-severe", "live-minor"), sortByRelevance(listOf(liveMinor, liveSevere), NOW).map { it.id })
        assertEquals("later-tonight", sortByRelevance(listOf(laterSevere, laterTonight), NOW).first().id)
    }

    @Test
    fun `alertsFor narrows only on the dimensions asked`() {
        val routeWide = alert(id = "route")
        val atOneStop = alert(id = "stop", entities = listOf(InformedEntity(routeId = "B48", stopId = "S1")))
        val agencyWide = alert(id = "agency", entities = listOf(InformedEntity(agencyId = "MTA")))
        val oneRun = alert(id = "trip", entities = listOf(InformedEntity(tripId = "T9")))
        val all = listOf(routeWide, atOneStop, agencyWide, oneRun)
        assertEquals(listOf("route", "stop", "agency"), alertsFor(all, routeId = "B48").map { it.id })
        assertEquals(listOf("agency"), alertsFor(all, routeId = "B62").map { it.id })
        assertEquals(listOf("route", "stop", "agency"), alertsFor(all, routeId = "B48", stopId = "S1").map { it.id })
        assertEquals(listOf("route", "agency"), alertsFor(all, routeId = "B48", stopId = "S2").map { it.id })
        assertEquals(listOf("agency", "trip"), alertsFor(all, tripId = "T9").map { it.id })
    }

    @Test
    fun `query keys sort their ids and an empty query isn't one`() {
        assertEquals("f|a,b|s||u", AlertQuery("f", listOf("b", "a"), listOf("s"), includeUpcoming = true).key)
        assertTrue(AlertQuery("f").isEmpty)
    }

    @Test
    fun `stop skips gather each route a skip alert names`() {
        val skips = alertStopSkips(listOf(alert(entities = listOf("2", "3", "4").map { InformedEntity(routeId = it, stopId = "238") })))
        assertEquals(setOf("2", "3", "4"), skips["238"])
        assertEquals(0, alertStopSkips(listOf(alert(effect = "MODIFIED_SERVICE", entities = listOf(InformedEntity(routeId = "4", stopId = "237"))),
            alert(entities = listOf(InformedEntity(routeId = "4"), InformedEntity(stopId = "238"))))).size)
    }

    @Test
    fun `skipped runs inside the window go and later ones stay`() {
        val skip = alert(entities = listOf("2", "3", "4").map { InformedEntity(routeId = it, stopId = "238") }, periods = listOf(-HOUR to HOUR))
        fun dep(route: String, seconds: Long?) = TransitDeparture(route = TransitRoute(route), departureAt = seconds?.let { NOW.plusSeconds(it).toString() })
        assertEquals(listOf("4"), filterSkippedDepartures(listOf(dep("2", 300), dep("4", 2 * HOUR)), listOf(skip), listOf("238")).map { it.route.id })
        assertEquals(1, filterSkippedDepartures(listOf(dep("5", 300)), listOf(skip), listOf("238")).size)
        assertEquals(1, filterSkippedDepartures(listOf(dep("2", 0)), listOf(skip), listOf("999")).size)
        assertEquals(0, filterSkippedDepartures(listOf(dep("3", 0)), listOf(skip), listOf("238N", "238")).size)
        assertEquals(1, filterSkippedDepartures(listOf(dep("2", null)), listOf(skip), listOf("238")).size)
    }

    private val formats = AlertFormats({ "clock ${it.atZone(ZoneOffset.UTC).hour}" }, { "weekday" }, { "date" })

    @Test
    fun `when an alert bites`() {
        assertEquals("Until clock 12", alertWhen(alert(periods = listOf(-HOUR to 30 * 60)), NOW, t, formats, ZoneOffset.UTC))
        assertNull(alertWhen(alert(periods = listOf(-HOUR to 3 * HOUR)), NOW, t, formats, ZoneOffset.UTC))
        assertEquals("clock 18", alertWhen(alert(periods = listOf(6 * HOUR to 8 * HOUR)), NOW, t, formats, ZoneOffset.UTC))
        assertEquals("Tomorrow", alertWhen(alert(periods = listOf(24 * HOUR to 26 * HOUR)), NOW, t, formats, ZoneOffset.UTC))
        assertEquals("weekday", alertWhen(alert(periods = listOf(72 * HOUR to 74 * HOUR)), NOW, t, formats, ZoneOffset.UTC))
        assertEquals("date", alertWhen(alert(periods = listOf(10 * 24 * HOUR to 11 * 24 * HOUR)), NOW, t, formats, ZoneOffset.UTC))
    }

    @Test
    fun `the card's footnote prefers the posting time`() {
        val date: (Instant) -> String = { "D" }
        assertEquals("Posted D", alertTiming(alert(postedAt = NOW.toString()), NOW, t, date))
        assertEquals("Starts D", alertTiming(alert(periods = listOf(HOUR to 2 * HOUR)), NOW, t, date))
        assertEquals("In effect since D", alertTiming(alert(periods = listOf(-HOUR to HOUR)), NOW, t, date))
        assertEquals("Until D", alertTiming(alert(periods = listOf(null to HOUR)), NOW, t, date))
        assertNull(alertTiming(alert(), NOW, t, date))
    }
}
