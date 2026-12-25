package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DepartureCountdownTest {
    private val t = Translate { key, _, _ -> key }
    private val route = TransitRoute(id = "r", shortName = "Blue", color = "0055aa", textColor = "ffffff", type = 0)
    private val departsAt = Instant.parse("2026-12-10T12:00:00Z")
    private fun departure(realtime: Boolean = true) = TransitDeparture(departureAt = departsAt.toString(), realTime = realtime, route = route)

    @Test
    fun `a run with a time counts down and ends two minutes after it leaves`() {
        val countdown = departureCountdown(route, "I-485", departure(), "7th St", "/place/node/1", departsAt.toEpochMilli() - 300_000, t)!!
        assertEquals("Blue", countdown.line)
        assertEquals(departsAt.toEpochMilli(), countdown.departureMs)
        assertEquals(departsAt.toEpochMilli() + 120_000, countdown.endsAtMs)
        assertEquals(420_000, countdown.timeoutMs(departsAt.toEpochMilli() - 300_000))
        assertEquals(0, countdown.timeoutMs(departsAt.toEpochMilli() + 500_000))
    }

    @Test
    fun `a run without a time, or one long gone, has no countdown`() {
        assertNull(departureCountdown(route, "I-485", TransitDeparture(route = route), "7th St", null, 0, t))
        assertNull(departureCountdown(route, "I-485", departure(), "7th St", null, departsAt.toEpochMilli() + 120_000, t))
    }

    @Test
    fun `the card says live, scheduled, or departed`() {
        val live = departureCountdown(route, "I-485", departure(), "7th St", null, 0, t)!!
        assertEquals(CountdownText("I-485", "7th St", "platform.departure.live"), countdownText(live, 0, t))
        assertEquals("platform.departure.scheduled", countdownText(live.copy(realtime = false), 0, t).status)
        assertEquals("platform.departure.departed", countdownText(live, departsAt.toEpochMilli(), t).status)
    }

    @Test
    fun `a line too long for the icon is named in the title`() {
        val train = departureCountdown(route, "Stamford", departure(), "Grand Central", null, 0, t)!!.copy(line = "New Haven")
        assertEquals("New Haven · Stamford", countdownText(train, 0, t, bulletShown = false).title)
        assertEquals("Stamford", countdownText(train, 0, t).title)
    }

    @Test
    fun `a numbered train counts down under its line's curated bullet`() {
        val indexes = mapOf("northeast-corridor" to mapOf(
            "f1:3" to PortolanBullet("Oyster Bay Branch", "00AF3F", mode = "regional"),
            "f2:3" to PortolanBullet("New Haven", "EE0034", "rounded", mode = "regional"),
        ))
        val train = TransitRoute("3", shortName = "6502", longName = "New Haven", color = "0039A6", textColor = "FFFFFF", type = 2)
        val run = TransitDeparture(departureAt = departsAt.toString(), route = train)
        val curated = bulletFor(train.id, indexes.keys.toList(), indexes, RouteTypeValue.Gtfs(2), listOf(train.shortName, train.longName))

        val countdown = departureCountdown(train, "New Haven", run, "Grand Central", null, 0, t, curated)!!
        assertEquals(listOf("New Haven", "EE0034", null), listOf(countdown.line, countdown.lineColor, countdown.lineTextColor))
        assertEquals(BulletShape.Rounded, countdown.lineShape)

        val uncurated = departureCountdown(train, "New Haven", run, "Grand Central", null, 0, t)!!
        assertEquals(listOf("6502", "0039A6", "FFFFFF"), listOf(uncurated.line, uncurated.lineColor, uncurated.lineTextColor))
        assertEquals(BulletShape.Circle, uncurated.lineShape)
    }
}
