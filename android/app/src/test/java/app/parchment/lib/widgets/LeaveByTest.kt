package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaveByTest {
    private val utc = ZoneOffset.UTC
    /** Thursday 10 December 2026 at an hour UTC. */
    private fun thursday(hour: Int, minute: Int = 0) = Instant.parse("2026-12-10T00:00:00Z").toEpochMilli() + (hour * 60L + minute) * 60_000L

    private val home = LeaveByDestination("home", LeaveByKind.Home, "Home", 35.21, -80.86)
    private val work = LeaveByDestination("work", LeaveByKind.Work, "Work", 35.227, -80.843)
    private val gym = LeaveByDestination("gym", LeaveByKind.Place, "Gym", 35.24, -80.82)

    @Test
    fun `mornings go to work and evenings home`() {
        assertEquals(listOf("work", "home"), rankDestinations(thursday(8), null, listOf(home, work), zone = utc).map { it.id })
        assertEquals(listOf("home", "work"), rankDestinations(thursday(18), null, listOf(home, work), zone = utc).map { it.id })
    }

    @Test
    fun `where you already are is left out`() {
        assertEquals(listOf("work"), rankDestinations(thursday(18), home.coordinates, listOf(home, work), zone = utc).map { it.id })
    }

    @Test
    fun `a habit at this hour beats the time of day, on that weekday only`() {
        val arrivals = (1..4).map { week -> gym.coordinates to thursday(19) - week * 7 * 86_400_000L }
        val patterns = visitPatterns(arrivals, listOf("gym" to gym.coordinates), utc)
        assertEquals(4, patterns.getValue("gym").sum())
        assertEquals(listOf("gym", "home", "work"), rankDestinations(thursday(18), null, listOf(home, work), listOf(gym), patterns, zone = utc).map { it.id })
        assertEquals("home", rankDestinations(thursday(18) + 86_400_000L, null, listOf(home, work), listOf(gym), patterns, zone = utc).first().id)
    }

    @Test
    fun `a saved trip leaving soon comes first`() {
        val trip = gym.copy(id = "trip", kind = LeaveByKind.Trip, departAtMs = thursday(9, 30))
        val later = trip.copy(id = "later", departAtMs = thursday(20))
        assertEquals(listOf("trip", "work", "home"), rankDestinations(thursday(8), null, listOf(home, work), trips = listOf(later, trip), zone = utc).map { it.id })
    }

    @Test
    fun `arrivals far from every place count for none`() {
        assertTrue(visitPatterns(listOf(Coordinates(40.0, -74.0) to thursday(9)), listOf("work" to work.coordinates), utc).isEmpty())
    }

    private val plan = LeavePlan(thursday(8, 51), thursday(9, 14), "transit")

    @Test
    fun `counts down, then says leave now, then lets the plan go`() {
        assertEquals(LeaveByStatus.LeaveIn(plan.leaveMs), leaveByStatus(plan, null, thursday(8, 45)))
        assertEquals(LeaveByStatus.LeaveIn(plan.leaveMs), leaveByStatus(plan, null, thursday(8, 50)))
        assertEquals(LeaveByStatus.LeaveNow, leaveByStatus(plan, null, thursday(8, 50) + 30_000))
        assertEquals(LeaveByStatus.LeaveNow, leaveByStatus(plan, null, thursday(8, 53)))
        assertNull(leaveByStatus(plan, null, thursday(8, 54)))
    }

    @Test
    fun `a trip that must arrive by a time says how late`() {
        assertEquals(LeaveByStatus.Late(3), leaveByStatus(plan, thursday(9, 15), thursday(8, 55)))
        assertEquals(LeaveByStatus.LeaveIn(plan.leaveMs), leaveByStatus(plan, thursday(9, 15), thursday(8, 50)))
    }

    @Test
    fun `redraws at the accent, leave now and gone, and plans again when the plan goes`() {
        assertEquals(listOf(thursday(8, 46), thursday(8, 50), thursday(8, 53)), leaveByChanges(plan.leaveMs, thursday(8, 40)))
        assertEquals(thursday(8, 53), leaveByReloadAtMs(thursday(8, 40), plan.leaveMs, utc))
        assertEquals(thursday(8, 15), leaveByReloadAtMs(thursday(8), plan.leaveMs, utc))
        assertEquals(thursday(4), leaveByReloadAtMs(thursday(2), null, utc))
    }

    @Test
    fun `plans are soonest first, one per departure, with their rides lettered`() {
        val leave = Instant.ofEpochMilli(thursday(8, 51))
        val ride = TimelineSegment(
            "r", 0, "transit", "tram", leave.plusSeconds(240), leave.plusSeconds(1200), 960.0, 5000.0, lineName = "1346",
            transitDetails = Json.parseToJsonElement("""{"departureStop":{"name":"7th St"},"route":{"id":"lynx_501"}}""").jsonObject,
        )
        val walk = TimelineSegment("w", 0, "walking", "walking", leave, leave.plusSeconds(240), 240.0, 300.0)
        val transit = TripOption("a", "transit", "tram", 1380.0, 5300.0, listOf(walk, ride), leave, leave.plusSeconds(1380), true, 1)
        val walking = TripOption("b", "walking", "walking", 1740.0, 2000.0, listOf(walk), leave, leave.plusSeconds(1740), false, 2)
        val later = TripOption("c", "transit", "tram", 1380.0, 5300.0, listOf(walk, ride), leave.plusSeconds(360), leave.plusSeconds(1740), false, 3)
        val plans = leavePlans(listOf(later, transit, walking), "transit") { WidgetBullet("Blue", "0072CE") }
        assertEquals(2, plans.size)
        assertEquals("transit", plans[0].mode)
        assertEquals(listOf(WidgetBullet("Blue", "0072CE")), plans[0].rides.map { it.bullet })
        assertEquals("7th St", plans[0].rides.first().from)
        assertEquals(thursday(8, 57), plans[1].leaveMs)
    }

    @Test
    fun `the countdown rounds down to whole minutes and changes as the next minute starts`() {
        val leave = thursday(8, 30)
        val now = leave - (5 * 60_000L + 46_000L)
        assertEquals(LeaveCountdown(5, leave - 5 * 60_000L + 1), leaveCountdown(leave, now))
        assertEquals(4, leaveCountdown(leave, leave - 5 * 60_000L + 1).minutes)
    }

    @Test
    fun `past an hour the countdown keeps to quarter hours`() {
        val leave = thursday(10)
        val countdown = leaveCountdown(leave, leave - 83 * 60_000L)
        assertEquals(75, countdown.minutes)
        assertEquals(leave - 75 * 60_000L + 1, countdown.nextChangeMs)
        assertEquals(59, leaveCountdown(leave, leave - 60 * 60_000L + 1).minutes)
    }

    @Test
    fun `leave by redraws at the next minute or status change, and not once the plans are gone`() {
        val leave = thursday(8, 30)
        val plan = LeavePlan(leave, leave + 30 * 60_000L, "transit")
        assertEquals(leave - 9 * 60_000L + 1, leaveByRedrawAtMs(listOf(plan), null, leave - 9 * 60_000L - 20_000L))
        assertEquals(leave - 60_000L, leaveByRedrawAtMs(listOf(plan), null, leave - 90_000L))
        assertEquals(leave + LEAVE_GRACE_MS, leaveByRedrawAtMs(listOf(plan), null, leave))
        assertNull(leaveByRedrawAtMs(listOf(plan), null, leave + LEAVE_GRACE_MS + 1))
    }
}
