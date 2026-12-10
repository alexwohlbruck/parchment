package app.parchment.views.debug

import android.app.NotificationManager
import android.content.Context
import app.parchment.AppContainer
import app.parchment.R
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.NavSegment
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.transit.DepartureCountdown
import app.parchment.services.guidance.GuidanceNotification
import app.parchment.services.guidance.GuidanceNotificationContent
import app.parchment.services.guidance.NotificationLine
import app.parchment.stores.UnitSystem

/** The live notifications (23c) posted from fixtures, for the design pass: no route, session or service needed. */
object NotificationFixture {
    private val drive = liveProgress(
        listOf(
            NavSegment(0, "driving", startDistance = 0.0, endDistance = 7400.0),
            NavSegment(1, "walking", startDistance = 7400.0, endDistance = 7800.0),
        ),
    )
    private val transit = liveProgress(
        listOf(
            NavSegment(0, "walking", startDistance = 0.0, endDistance = 450.0),
            NavSegment(1, "transit", lineColor = "0072CE", startDistance = 450.0, endDistance = 6200.0),
            NavSegment(2, "walking", startDistance = 6200.0, endDistance = 6400.0),
            NavSegment(3, "transit", lineColor = "D4A017", startDistance = 6400.0, endDistance = 9600.0),
            NavSegment(4, "walking", startDistance = 9600.0, endDistance = 9900.0),
        ),
    )

    fun post(context: Context, container: AppContainer, kind: String) {
        val t = container.strings
        val now = System.currentTimeMillis()
        if (kind == "countdown") {
            container.departureCountdowns.show(DepartureCountdown("7th Street Station", "Blue", "0072CE", "FFFFFF", "I-485/South Blvd", 0, now + 6 * 60_000, true, "/place/node/1"))
            return
        }
        val notifications = GuidanceNotification(context, t, UnitSystem.Imperial)
        val content = when (kind) {
            "riding" -> GuidanceNotificationContent(
                null, t("guidance.transit.getOffAt", mapOf("stop" to "Carson")), t.plural("guidance.transit.stopsLeft", 4, mapOf("n" to "4")),
                t("guidance.background.eta", mapOf("time" to "4:32 PM")), false, 38, t.plural("platform.chip.stops", 4, mapOf("n" to "4")),
                NotificationLine("Blue", "0072CE", "FFFFFF"), transit, R.drawable.maki_rail_light,
            )
            "waiting" -> GuidanceNotificationContent(
                null, t("guidance.transit.voice.board", mapOf("line" to "Blue")), t("guidance.transit.from", mapOf("stop" to "7th Street Station")),
                t("guidance.background.eta", mapOf("time" to "4:32 PM")), false, 4, null,
                NotificationLine("Blue", "0072CE", "FFFFFF"), transit, R.drawable.ic_directions_walk, countdownAt = now + 4 * 60_000,
            )
            else -> GuidanceNotificationContent(
                ManeuverKind.Right, "0.3 mi", "Turn right onto South Tryon Street", t("guidance.background.eta", mapOf("time" to "4:18 PM")) + " · 14 min",
                false, 42, "0.3 mi", bar = drive, tracker = R.drawable.ic_directions_car,
            )
        }
        context.getSystemService(NotificationManager::class.java).notify(GuidanceNotification.ID, notifications.build(content))
    }
}
