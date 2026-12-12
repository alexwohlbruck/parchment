package app.parchment.wear.lib.transit

import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.types.TransitRoute
import app.parchment.wear.lib.directions.FirstRide
import app.parchment.wear.lib.directions.RouteLine
import app.parchment.wear.lib.directions.RoutePlan
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearbyTextTest {
    private val t = webTranslate()
    private val now = 1_000_000_000L

    @Test
    fun runsReadAsTheWidgetWordsThem() {
        assertEquals("4, 12 min", runsText(listOf(now + 4 * 60_000 + 5_000, now + 12 * 60_000 + 5_000), now, t))
        assertEquals("Now, 9 min", runsText(listOf(now + 20_000, now + 9 * 60_000), now, t))
        assertEquals("Now", runsText(listOf(now + 20_000), now, t))
        assertEquals("", runsText(emptyList(), now, t))
    }

    @Test
    fun aLineWithoutColoursStillGetsItsName() {
        val bullet = routeBullet(TransitRoute("MTA:6", "6", "Lexington Av Local", "00933C", "FFFFFF", type = 1), null, t)
        assertEquals("6", bullet.label)
        assertEquals("00933C", bullet.color)
    }

    @Test
    fun onlyATransitPlanWithADepartureHasALeaveBy() {
        val line = RouteLine("6", "00933C", "FFFFFF", "1")
        val transit = RoutePlan(1_380.0, Instant.ofEpochMilli(now + 23 * 60_000), Instant.ofEpochMilli(now + 6 * 60_000), listOf(line),
            FirstRide(line, Instant.ofEpochMilli(now + 9 * 60_000), "Grand Central"), emptyList())
        val plan = leavePlanOf(transit, "transit")!!
        assertEquals(now + 6 * 60_000, plan.leaveMs)
        assertEquals("6", plan.rides.single().bullet.label)
        assertNull(leavePlanOf(transit.copy(firstRide = null), "walking"))
        assertNull(leavePlanOf(transit.copy(leaveBy = null), "transit"))
    }

    @Test
    fun leaveByTextFollowsTheStatus() {
        val plan = LeavePlan(now + 6 * 60_000 + 30_000, now + 23 * 60_000, "transit", listOf(LeaveRide(WidgetBullet("6"), now + 9 * 60_000)))
        assertEquals("Leave in 6 min", leaveByText(plan, null, now, t))
        assertEquals("Leave now", leaveByText(plan, null, plan.leaveMs, t))
        assertNull(leaveByText(plan, null, plan.leaveMs + 10 * 60_000, t))
    }
}
