package app.parchment.lib.directions

import app.parchment.types.TripOption
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The web's leg-schedule.test.ts and leg-times.test.ts. */
class LegScheduleTest {
    private fun hhmm(time: Instant?) = time?.toString()?.substring(11, 16)

    private fun trip(vararg legs: Pair<String, String>): TripOption =
        tripOf("t", *legs.mapIndexed { i, (start, end) -> legSegment(i, start, end) }.toTypedArray())

    private fun depart(time: String, dwellTime: Int? = null) = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, iso(time), dwellTime)
    private fun arriveBy(time: String, dwellTime: Int? = null) = WaypointTimeConstraint(WaypointTimeMode.ArriveBy, iso(time), dwellTime)

    private val twoLegs = trip("08:00" to "08:20", "08:20" to "08:50")

    @Test fun `has nothing to say before a trip has been planned`() {
        assertEquals(listOf(StopWindow(), StopWindow()), stopWindows(null, listOf(null, null)))
    }

    @Test fun `will not let a stop be left before the trip reaches it`() {
        val windows = stopWindows(twoLegs, listOf(null, null, null))
        assertEquals("08:20", hhmm(windows[1].arrivesAt))
        assertEquals("08:21", hhmm(windows[1].earliest))
    }

    @Test fun `leaves a minute between arriving and leaving again`() {
        val windows = stopWindows(twoLegs, listOf(null, null, null))
        assertEquals(MIN_LEG_GAP_MS, windows[1].earliest!!.toEpochMilli() - windows[1].arrivesAt!!.toEpochMilli())
    }

    @Test fun `carries a later departure through to the stops after it`() {
        assertEquals("09:30", hhmm(stopWindows(twoLegs, listOf(null, depart("09:00"), null))[2].arrivesAt))
    }

    @Test fun `counts a stay at a stop before the next one can be reached`() {
        assertEquals("10:15", hhmm(stopWindows(twoLegs, listOf(null, depart("09:00", 45), null))[2].arrivesAt))
    }

    @Test fun `caps a stop by a deadline further along the trip`() {
        assertEquals("09:30", hhmm(stopWindows(twoLegs, listOf(null, null, arriveBy("10:00")))[1].latest))
    }

    @Test fun `is not capped by a later stop the rider can simply wait at`() {
        assertNull(stopWindows(twoLegs, listOf(null, null, depart("10:00")))[1].latest)
    }

    @Test fun `has no ceiling when nothing later has been asked for`() {
        assertNull(stopWindows(twoLegs, listOf(null, null, null))[1].latest)
    }

    @Test fun `leaves room for a stay when the stop answers a deadline on arrival`() {
        assertEquals("10:09", hhmm(stopWindows(twoLegs, listOf(null, arriveBy("09:00", 20), arriveBy("11:00")))[1].latest))
    }

    @Test fun `reaches back through the leg when capping an earlier stop`() {
        assertEquals("10:30", hhmm(stopWindows(twoLegs, listOf(null, depart("09:00", 30), arriveBy("11:00")))[1].latest))
    }

    @Test fun `pushes a stop the change has stranded in the past`() {
        val result = cascadeConstraints(twoLegs, listOf(null, depart("10:00"), depart("09:00")), 1)
        assertEquals("10:31", hhmm(Instant.parse(result[2]!!.time)))
    }

    @Test fun `leaves a stop that is already late enough exactly as set`() {
        val wanted = depart("12:00")
        assertSame(wanted, cascadeConstraints(twoLegs, listOf(null, depart("10:00"), wanted), 1)[2])
    }

    @Test fun `leaves a stop with no instruction free to be planned around`() {
        assertNull(cascadeConstraints(twoLegs, listOf(null, depart("10:00"), null), 1)[2])
    }

    @Test fun `keeps a stay when it moves the stop it belongs to`() {
        assertEquals(20, cascadeConstraints(twoLegs, listOf(null, depart("10:00"), depart("09:00", 20)), 1)[2]!!.dwellTime)
    }

    @Test fun `touches nothing before the stop that changed`() {
        val origin = depart("07:00")
        assertSame(origin, cascadeConstraints(twoLegs, listOf(origin, depart("10:00"), null), 1)[0])
    }

    @Test fun `moves a run of stops, each pushed off the one before it`() {
        val result = cascadeConstraints(
            trip("08:00" to "08:20", "08:20" to "08:50", "08:50" to "09:10"),
            listOf(null, depart("10:00"), depart("09:00"), depart("09:05")),
            1,
        )
        assertEquals("10:31", hhmm(Instant.parse(result[2]!!.time)))
        assertEquals("10:52", hhmm(Instant.parse(result[3]!!.time)))
    }

    private fun segments(vararg parts: Triple<Int, String, String>) =
        tripOf("t", *parts.mapIndexed { i, (leg, start, end) -> legSegment(leg, start, end, "s$i") }.toTypedArray())

    @Test fun `reports when each intermediate stop is reached`() {
        val times = legHandoffTimes(segments(Triple(0, "08:00", "08:20"), Triple(1, "08:20", "08:45")))
        assertEquals(listOf(1), times.keys.toList())
        assertEquals(at("08:20"), times[1])
    }

    @Test fun `takes the end of the leg, not of its first segment`() {
        val times = legHandoffTimes(segments(Triple(0, "08:00", "08:05"), Triple(0, "08:05", "08:30"), Triple(1, "08:30", "08:50")))
        assertEquals(at("08:30"), times[1])
    }

    @Test fun `leaves out the destination, which nothing departs from`() {
        val times = legHandoffTimes(segments(Triple(0, "08:00", "08:20"), Triple(1, "08:20", "08:45"), Triple(2, "08:45", "09:10")))
        assertEquals(listOf(1, 2), times.keys.sorted())
        assertFalse(3 in times)
    }

    @Test fun `has nothing to report for a single-leg trip`() {
        assertEquals(0, legHandoffTimes(segments(Triple(0, "08:00", "08:20"))).size)
    }

    @Test fun `tolerates having no trip at all`() {
        assertEquals(0, legHandoffTimes(null).size)
    }
}
