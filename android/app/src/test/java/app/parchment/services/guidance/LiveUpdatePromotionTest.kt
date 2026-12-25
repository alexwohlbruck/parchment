package app.parchment.services.guidance

import android.app.Notification
import android.content.Context
import org.robolectric.RuntimeEnvironment
import app.parchment.R
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.CHIP_WHOLE_CHARS
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.NavSegment
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.transit.DepartureCountdown
import app.parchment.services.transit.DepartureNotification
import app.parchment.stores.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every live notification variant qualifies as a Live Update on API 36, and says something while it waits. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveUpdatePromotionTest {
    private val context = RuntimeEnvironment.getApplication() as Context
    private val t = webTranslate()
    private val notifications by lazy { GuidanceNotification(context, t, UnitSystem.Imperial) }
    private val line = NotificationLine("Blue", "0072CE", "FFFFFF", "0")
    private val transitBar = liveProgress(
        listOf(
            NavSegment(0, "walking", null, startDistance = 0.0, endDistance = 400.0),
            NavSegment(1, "transit", "0072CE", startDistance = 400.0, endDistance = 6000.0),
            NavSegment(2, "walking", null, startDistance = 6000.0, endDistance = 6300.0),
        ),
    )
    private val driveBar = liveProgress(listOf(NavSegment(0, "driving", null, startDistance = 0.0, endDistance = 7400.0)))
    private val car = R.drawable.ic_directions_car_filled
    private val train = R.drawable.ic_train_filled
    private val inMinutes = { n: Int -> (System.currentTimeMillis() + n * 60_000L).toDouble() }

    /** Robolectric's API 36 build still requires colorized promotion, so this checks the final rules one by one. */
    private fun assertPromotable(notification: Notification) {
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertFalse(notification.extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank())
        assertNull(notification.contentView)
        assertNull(notification.bigContentView)
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertTrue(notification.flags and Notification.FLAG_GROUP_SUMMARY == 0)
        assertTrue(notification.extras.getString(Notification.EXTRA_TEMPLATE) in PROMOTABLE_STYLES)
        assertNotNull(notification.deleteIntent)
        notification.shortCriticalText?.let { assertTrue(it, it.length <= CHIP_WHOLE_CHARS) }
    }

    private fun maneuver(bar: LiveProgress?) = notifications.maneuverContent(ManeuverLook(ManeuverKind.Right), "South Tryon Street", 480.0, 840.0, false, 42, bar, car)

    private fun transit(stage: TransitStage) = notifications.transitContent(stage, line, 1800.0, false, 38, transitBar, train)

    @Test
    fun `guidance with a progress bar is promotable and uses ProgressStyle`() {
        val notification = notifications.build(maneuver(driveBar))
        assertPromotable(notification)
        assertEquals(Notification.ProgressStyle::class.java.name, notification.extras.getString(Notification.EXTRA_TEMPLATE))
        assertEquals("0.3 mi", notification.shortCriticalText)
    }

    @Test
    fun `guidance without a bar is promotable`() {
        assertPromotable(notifications.build(maneuver(null)))
    }

    @Test
    fun `every transit stage is promotable`() {
        val riding = TransitStage.Riding(1, stopsLeft = 4, passed = 2, nextStop = "3rd St", alight = "Carson", arrivalMs = null, remaining = 1200.0, alighting = false)
        listOf(
            riding,
            riding.copy(alighting = true),
            riding.copy(stopsLeft = 14),
            TransitStage.Wait(1, "7th Street Station", inMinutes(4)),
            TransitStage.ToStop(1, "7th Street Station", inMinutes(7)),
            TransitStage.MissedStop(1, "Carson"),
        ).forEach { assertPromotable(notifications.build(transit(it))) }
    }

    @Test
    fun `rerouting and finding a route are promotable and never blank`() {
        val rerouting = notifications.statusContent(t("guidance.banner.rerouting"), null, null, false, false, 42, driveBar, car)
        val finding = notifications.statusContent(null, null, null, true, false, null, null, car)
        assertEquals("Rerouting…", rerouting.title)
        assertEquals("Finding route…", finding.title)
        assertPromotable(notifications.build(rerouting))
        assertPromotable(notifications.build(finding))
    }

    @Test
    fun `a destination with no next maneuver or arrival time says the route is being found`() {
        val content = notifications.statusContent("Bank of America Stadium", null, null, true, false, 42, driveBar, car)
        assertEquals("Finding route…", content.text)
    }

    @Test
    fun `a lost GPS signal takes the arrival time's place`() {
        val content = notifications.maneuverContent(ManeuverLook(ManeuverKind.Right), "South Tryon Street", 480.0, 840.0, false, 42, driveBar, car, signalLost = true)
        assertEquals("0.3 mi · GPS signal lost · estimating", content.text)
    }

    @Test
    fun `the departure countdown is promotable`() {
        val now = System.currentTimeMillis()
        val countdown = DepartureCountdown("7th Street Station", "Blue", "0072CE", "FFFFFF", "I-485/South Blvd", 0, now + 6 * 60_000, true, null)
        assertPromotable(DepartureNotification(context, t).build(countdown, now))
    }

    private companion object {
        val PROMOTABLE_STYLES = setOf(null, Notification.BigTextStyle::class.java.name, Notification.ProgressStyle::class.java.name)
    }
}
