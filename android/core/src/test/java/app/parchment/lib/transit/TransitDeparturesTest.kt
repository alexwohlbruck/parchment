package app.parchment.lib.transit

import app.parchment.lib.i18n.webTranslate
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's lib/transit/transit-departures.test.ts, with an injected clock and zone.

private val NOW: Instant = Instant.parse("2026-08-03T12:00:00Z")
private val UTC: ZoneId = ZoneOffset.UTC

private fun dep(route: String, headsign: String?, minutes: Long?, realTime: Boolean = false, directionLabel: String? = null, color: String? = null) =
    TransitDeparture(
        route = TransitRoute("r-$route", shortName = route, color = color),
        headsign = headsign,
        directionLabel = directionLabel,
        departureAt = minutes?.let { NOW.plusSeconds(it * 60).toString() },
        realTime = realTime,
    )

class TransitDeparturesTest {
    private fun group(departures: List<TransitDeparture>, limit: Int? = null, now: Instant = NOW, labels: DayLabels? = null, zone: ZoneId = UTC) =
        groupDepartures(departures, now, "Unknown", limit, labels, zone)

    @Test
    fun `groups by route then direction, in bullet order`() {
        assertEquals(emptyList<RouteGroup>(), group(emptyList()))
        val groups = group(listOf(dep("5", "Uptown", 7), dep("4", "Uptown", 3), dep("4", "Downtown", 5)))
        assertEquals(listOf("4", "5"), groups.map { it.routeKey })
        assertEquals(listOf("Uptown", "Downtown"), groups[0].directions.map { it.headsign })
    }

    @Test
    fun `the platform's signed direction groups before the headsign`() {
        val groups = group(listOf(
            dep("A", "Inwood-207 St", 3, directionLabel = "Uptown & The Bronx"),
            dep("A", "Ozone Park-Lefferts Blvd", 4, directionLabel = "Downtown & Brooklyn"),
            dep("A", "Far Rockaway", 6, directionLabel = "Downtown & Brooklyn"),
        ))
        assertEquals(listOf("Uptown & The Bronx" to 1, "Downtown & Brooklyn" to 2), groups[0].directions.map { it.headsign to it.departures.size })
    }

    @Test
    fun `runs over a minute past go, one just gone stays`() {
        assertEquals(1, group(listOf(dep("4", "Uptown", -5), dep("4", "Uptown", 3)))[0].directions[0].departures.size)
        assertEquals(1, group(listOf(dep("4", "Uptown", -1)))[0].directions[0].departures.size)
    }

    @Test
    fun `soonest first with unknown and far-future times ordered right`() {
        val order = group(listOf(dep("4", "Uptown", 20), dep("4", "Uptown", 2), dep("4", "Uptown", 9)))[0].directions[0].departures.map { it.departure.departureAt }
        assertEquals(order.sortedBy { it }, order)
        assertNotNull(group(listOf(dep("4", "Uptown", null), dep("4", "Uptown", 5)))[0].directions[0].departures[0].departure.departureAt)
        assertNotNull(group(listOf(dep("4", "Uptown", null), dep("4", "Uptown", 20_000)))[0].directions[0].departures[0].departure.departureAt)
    }

    @Test
    fun `no direction falls back to the label, and limits and realtime`() {
        assertEquals("Unknown", group(listOf(dep("4", null, 3)))[0].directions[0].headsign)
        val five = (1L..5).map { dep("4", "Uptown", it) }
        assertEquals(5, group(five)[0].directions[0].departures.size)
        assertEquals(3, group(five, limit = 3)[0].directions[0].departures.size)
        val limited = group(listOf(dep("4", "Uptown", 1), dep("4", "Uptown", 2), dep("4", "Uptown", 3), dep("4", "Uptown", 9, realTime = true)), limit = 3)
        assertTrue(limited[0].directions[0].hasRealtime)
    }

    @Test
    fun `a route keys by short name, long name, then id`() {
        val noShort = TransitDeparture(route = TransitRoute("r-1", longName = "Red Line"), headsign = "North", departureAt = NOW.plusSeconds(60).toString())
        assertEquals("Red Line", group(listOf(noShort))[0].routeKey)
    }

    @Test
    fun `a feed that names its trains lists them by departure, not by number`() {
        fun train(line: String, number: String, minutes: Long) = TransitDeparture(
            route = TransitRoute(line, shortName = number, longName = "Line $line", color = "EE0034"),
            headsign = "Stamford",
            departureAt = NOW.plusSeconds(minutes * 60).toString(),
        )
        val board = group(listOf(train("3", "1504", 21), train("1", "703", 7), train("3", "1306", 28), train("3", "1404", 0), train("2", "501", 10)))
        assertEquals(listOf("1404", "703", "501", "1504", "1306"), board.map { it.routeKey })
    }

    private val labels = DayLabels("Tonight", "Tomorrow", DateTimeFormatter.ofPattern("EEE", Locale.US), DateTimeFormatter.ofPattern("MMM d", Locale.US))

    /** 20:00 on Thursday 2026-08-13 in New York. */
    private val evening = Instant.parse("2026-08-14T00:00:00Z")

    private fun at(iso: String, serviceDate: String? = null) =
        TransitDeparture(route = TransitRoute("r-T", "T"), headsign = "Roosevelt Island", departureAt = iso, timezone = "America/New_York", serviceDate = serviceDate)

    private fun dayLabels(vararg departures: TransitDeparture) = group(departures.toList(), now = evening, labels = labels)[0].directions[0].departures.map { it.dayLabel }

    @Test
    fun `day labels read the calendar in the stop's zone, the service date picking the word`() {
        assertEquals(listOf(null, null), dayLabels(at("2026-08-14T00:30:00Z"), at("2026-08-14T02:00:00Z")))
        assertEquals(listOf("Tonight"), dayLabels(at("2026-08-14T05:45:00Z", "2026-08-13")))
        assertEquals(listOf("Tomorrow"), dayLabels(at("2026-08-14T10:00:00Z", "2026-08-14")))
        assertEquals(listOf("Tonight", "Tomorrow"), dayLabels(at("2026-08-14T05:45:00Z", "2026-08-13"), at("2026-08-14T10:00:00Z", "2026-08-14")))
        assertEquals(listOf("Tomorrow", null), dayLabels(at("2026-08-14T10:00:00Z", "2026-08-14"), at("2026-08-14T10:15:00Z", "2026-08-14")))
        assertEquals(listOf("Sun"), dayLabels(at("2026-08-16T16:00:00Z")))
        assertEquals(listOf(null), dayLabels(at("2026-08-14T03:00:00Z")))
        assertEquals(listOf("Aug 22"), dayLabels(at("2026-08-22T16:00:00Z")))
        assertNull(group(listOf(at("2026-08-16T16:00:00Z")), now = evening)[0].directions[0].departures[0].dayLabel)
    }

    private val t = webTranslate()
    private val clock: (Instant) -> String = { DateTimeFormatter.ofPattern("HH:mm").withZone(UTC).format(it) }

    @Test
    fun `countdowns`() {
        fun countdown(minutes: Long, dayLabel: String? = null) = formatCountdown(BoardDeparture(dep("4", "Up", minutes), dayLabel), NOW, t, clock, UTC)
        assertEquals("now", countdown(0))
        assertEquals("7 min", countdown(7))
        assertEquals("1h 5m", countdown(65))
        assertEquals("1h", countdown(60))
        assertEquals("14:30", countdown(150))
        assertEquals("Tomorrow 12:00", countdown(1440, "Tomorrow"))
        assertEquals("", formatCountdown(BoardDeparture(dep("4", "Up", null)), NOW, t, clock, UTC))
        assertTrue(isSoon(BoardDeparture(dep("4", "Up", 1)), NOW, UTC))
        assertFalse(isSoon(BoardDeparture(dep("4", "Up", 2)), NOW, UTC))
    }

    @Test
    fun `a bare timetable time is today, or tomorrow once past`() {
        val bare = TransitDeparture(route = TransitRoute("r"), departureTime = "13:30:00")
        assertEquals(90L, minutesUntil(bare, NOW, UTC))
        assertEquals((24 * 60 - 60).toLong(), minutesUntil(bare.copy(departureTime = "11:00:00"), NOW, UTC))
        assertEquals("13:30", formatDepartureTime(bare, clock, UTC))
        assertEquals("--", formatDepartureTime(TransitDeparture(route = TransitRoute("r")), clock, UTC))
    }

    @Test
    fun `an instant sent as the departure time is taken as is`() {
        val instant = TransitDeparture(route = TransitRoute("r"), departureTime = "2026-08-03T12:47:00Z")
        assertEquals(47L, minutesUntil(instant, NOW, UTC))
        assertEquals("12:47", formatDepartureTime(instant, clock, UTC))
    }

    @Test
    fun `delay phrases`() {
        assertEquals("4 min late", delayPhrase(240, t))
        assertEquals("2 min early", delayPhrase(-130, t))
        assertEquals("3 min tarde", delayPhrase(180, webTranslate("es-ES")))
        assertNull(delayPhrase(59, t))
        assertNull(delayPhrase(-30, t))
        assertNull(delayPhrase(null, t))
    }
}
