package app.parchment.lib.directions

import app.parchment.lib.i18n.webTranslate
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's waypoint-time.test.ts. */
class WaypointTimeTest {
    private val t = webTranslate()
    private val style = ClockStyle(use24Hour = false, zone = ZoneOffset.UTC, locale = Locale.US)
    private fun hhmm(time: Instant) = time.toString().substring(11, 16)
    private fun departAfter(time: String? = null, dwell: Int? = null) = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, time?.let(::iso), dwell)
    private fun arriveBy(time: String? = null, dwell: Int? = null) = WaypointTimeConstraint(WaypointTimeMode.ArriveBy, time?.let(::iso), dwell)

    private fun summary(constraint: WaypointTimeConstraint?, arrivesAt: Instant? = null, now: Instant = at("09:00")) =
        constraintSummary(constraint, arrivesAt, t, now, style)

    private fun warning(
        time: Instant?,
        dwell: Int? = null,
        previous: WaypointTimeConstraint? = null,
        next: WaypointTimeConstraint? = null,
    ) = constraintWarning(time, dwell, t, previous, next, at("12:00"), style)

    @Test fun `names each end of the trip and everything between`() {
        assertEquals(listOf(WaypointRole.Origin, WaypointRole.Via, WaypointRole.Destination), (0..2).map { waypointRole(it, 3) })
    }

    @Test fun `nudges an awkward time up to something a person would plan`() {
        assertEquals("13:40", hhmm(roundUpToFive(at("13:37").plusSeconds(12))))
    }

    @Test fun `opens on a saved time's exact minute, else the suggestion`() {
        assertEquals("10:23", hhmm(draftStart(at("10:23").plusSeconds(40), at("10:30"))))
        assertEquals("10:30", hhmm(draftStart(null, at("10:30"))))
    }

    @Test fun `leaves a time that already lands on five alone`() {
        assertEquals("13:35", hhmm(roundUpToFive(at("13:35"))))
    }

    @Test fun `rolls over the hour`() {
        assertEquals("14:00", hhmm(roundUpToFive(at("13:58"))))
    }

    @Test fun `reads as a duration rather than a number of minutes`() {
        assertEquals(listOf("45 min", "1 hr", "1 hr 30 min"), listOf(45, 60, 90).map { formatDwell(it, t) })
    }

    @Test fun `states the rider's own instruction`() {
        assertEquals(ConstraintSummary("From 1:30 PM", SummaryTone.Set), summary(departAfter("13:30")))
        assertEquals(ConstraintSummary("By 1:30 PM", SummaryTone.Set), summary(arriveBy("13:30")))
    }

    @Test fun `names the day when the time is not today`() {
        val nextWeek = departAfter().copy(time = at("13:30").plus(Duration.ofDays(7)).toString())
        assertEquals(ConstraintSummary("From 22 Jan, 1:30 PM", SummaryTone.Set), summary(nextWeek, now = at("13:30")))
    }

    @Test fun `shows a stay when that is all that was asked for`() {
        assertEquals(ConstraintSummary("30 min", SummaryTone.Set), summary(departAfter(dwell = 30)))
    }

    @Test fun `falls back to what the trip implies, quietly`() {
        assertEquals(ConstraintSummary("1:29 PM", SummaryTone.Derived), summary(null, at("13:29")))
    }

    @Test fun `prefers the instruction over the implication`() {
        assertEquals(ConstraintSummary("From 2:00 PM", SummaryTone.Set), summary(departAfter("14:00"), at("13:29")))
    }

    @Test fun `has nothing to say when neither exists`() {
        assertNull(summary(null))
    }

    @Test fun `passes a workable constraint`() {
        assertNull(warning(at("13:00")))
    }

    @Test fun `catches a time already gone`() {
        assertEquals("That time has passed.", warning(at("11:00")))
    }

    @Test fun `counts the previous stop's stay before deciding this one is early`() {
        val previous = departAfter("12:30", 45)
        assertEquals("The stop before this one isn't free until 1:15 PM.", warning(at("13:00"), previous = previous))
        assertNull(warning(at("13:30"), previous = previous))
    }

    @Test fun `ignores a next stop the rider can simply wait at`() {
        assertNull(warning(at("13:00"), 90, next = departAfter("14:00")))
    }

    @Test fun `counts this stop's stay before deciding the next one is missed`() {
        val next = arriveBy("14:00")
        assertNull(warning(at("13:00"), 30, next = next))
        assertEquals("Leaving at 2:30 PM misses the next stop.", warning(at("13:00"), 90, next = next))
    }

    @Test fun `reports nothing when only a stay is being set`() {
        assertNull(warning(null, 30))
    }

    @Test fun `asks for nothing when nothing was set`() {
        assertNull(buildConstraint(WaypointTimeMode.DepartAfter, null, null))
    }

    @Test fun `carries a time on its own`() {
        assertEquals(departAfter("13:30"), buildConstraint(WaypointTimeMode.DepartAfter, at("13:30"), null))
    }

    @Test fun `carries a stay on its own, with no time invented for it`() {
        assertEquals(departAfter(dwell = 30), buildConstraint(WaypointTimeMode.DepartAfter, null, 30))
    }

    @Test fun `drops a stay of zero rather than recording one`() {
        assertEquals(departAfter("13:30"), buildConstraint(WaypointTimeMode.DepartAfter, at("13:30"), 0))
        assertNull(buildConstraint(WaypointTimeMode.DepartAfter, null, -5))
    }

    @Test fun `sends nothing for a waypoint with no constraint`() {
        assertEquals(ConstraintFields(), constraintRequestFields(null))
    }

    @Test fun `sends the time under the field its mode names`() {
        assertEquals(ConstraintFields(departAfter = iso("13:30")), constraintRequestFields(departAfter("13:30")))
        assertEquals(ConstraintFields(arriveBy = iso("13:30")), constraintRequestFields(arriveBy("13:30")))
    }

    @Test fun `sends a stay even when no time was set`() {
        assertEquals(ConstraintFields(dwellTime = 20), constraintRequestFields(departAfter(dwell = 20)))
    }

    @Test fun `sends both when both were set`() {
        assertEquals(ConstraintFields(arriveBy = iso("13:30"), dwellTime = 15), constraintRequestFields(arriveBy("13:30", 15)))
    }

    private fun checkStop(stops: List<WaypointTimeConstraint>, i: Int) =
        warning(Instant.parse(stops[i].time), stops[i].dwellTime, stops.getOrNull(i - 1), stops.getOrNull(i + 1))

    @Test fun `accepts stops that leave room for each other`() {
        val stops = listOf(departAfter("13:00"), departAfter("14:00", 10), arriveBy("15:30", 5), arriveBy("17:00"))
        stops.indices.forEach { assertNull(checkStop(stops, it)) }
    }

    @Test fun `catches a stop scheduled before the one before it`() {
        val stops = listOf(departAfter("13:00"), departAfter("12:30"), arriveBy("15:00"))
        assertTrue(checkStop(stops, 1)!!.contains("isn't free until"))
    }

    @Test fun `catches a stay that runs into the next stop`() {
        assertTrue(warning(at("13:50"), 30, departAfter("13:00"), arriveBy("14:00"))!!.contains("misses the next stop"))
    }
}
