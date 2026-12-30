package app.parchment.views.debug

import android.app.NotificationManager
import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.NavSegment
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.liveProgress
import app.parchment.lib.transit.DepartureCountdown
import app.parchment.services.guidance.GuidanceNotification
import app.parchment.services.guidance.GuidanceNotificationContent
import app.parchment.services.guidance.GuidanceProgressStyle
import app.parchment.services.guidance.NotificationLine
import app.parchment.stores.UnitSystem

/**
 * The live notifications (23c) posted from fixtures, for the design pass: no route, session or service needed. Each
 * fixture runs through the notification's own content builders, so it shows the copy a real trip would.
 */
object NotificationFixture {
    private class Leg(val mode: String, val metres: Double, val line: NotificationLine? = null, val routeType: String? = null)

    private fun bar(legs: List<Leg>): LiveProgress {
        var at = 0.0
        return liveProgress(
            legs.mapIndexed { i, leg -> NavSegment(i, leg.mode, leg.line?.color, startDistance = at, endDistance = (at + leg.metres).also { at = it }) },
        )
    }

    private val blue = NotificationLine("Blue", "0072CE", "FFFFFF", "0")
    private val gold = NotificationLine("Gold", "D4A017", "000000", "0")
    private val charlotte = listOf(Leg("walking", 450.0), Leg("transit", 5750.0, blue, "0"), Leg("walking", 200.0), Leg("transit", 3200.0, gold, "0"), Leg("walking", 300.0))
    private val q = NotificationLine("Q", "FCCC0A", "000000", "1")
    private val seven = NotificationLine("7", "B933AD", "FFFFFF", "1")
    private val nyc = listOf(Leg("walking", 300.0), Leg("transit", 5200.0, q, "1"), Leg("walking", 150.0), Leg("transit", 3000.0, seven, "1"), Leg("walking", 200.0))
    private val elizabeth = NotificationLine("Elizabeth", "6950A1", "FFFFFF", "2")
    private val london = listOf(Leg("walking", 600.0), Leg("transit", 8000.0, elizabeth, "2"), Leg("walking", 400.0))
    private val buses = listOf("38L", "14", "22", "5", "49").map { NotificationLine(it, null, null, "3") }
    private val busTrip = buses.flatMap { listOf(Leg("walking", 250.0), Leg("transit", 1800.0, it, "3")) } + Leg("walking", 250.0)
    private val f1 = NotificationLine("F1", "00839C", "FFFFFF", "4")
    private val ferry = listOf(Leg("walking", 500.0), Leg("transit", 4000.0, f1, "4"), Leg("walking", 300.0))
    private val white = NotificationLine("W", "FFFFFF", "000000", "0")
    private val black = NotificationLine("K", "000000", "FFFFFF", "1")
    private val mono = listOf(Leg("walking", 300.0), Leg("transit", 3000.0, white, "0"), Leg("walking", 200.0), Leg("transit", 3000.0, black, "1"), Leg("walking", 300.0))

    fun post(context: Context, container: AppContainer, kind: String) {
        val t = container.strings
        val now = System.currentTimeMillis()
        val minutes = { n: Int -> (now + n * 60_000L).toDouble() }
        when (kind) {
            "countdown" -> return container.departureCountdowns.show(DepartureCountdown("7th Street Station", "Blue", "0072CE", "FFFFFF", "I-485/South Blvd", 0, now + 6 * 60_000, true, "/place/node/1"))
            "countdown-nyc" -> return container.departureCountdowns.show(DepartureCountdown("Times Sq-42 St", "7", "B933AD", "FFFFFF", "34 St-Hudson Yards", 1, now + 3 * 60_000, true, null))
            "countdown-long" -> return container.departureCountdowns.show(
                DepartureCountdown("Downtown Transit Center Bay 14", "Airport Express", null, null, "Charlotte Douglas International Airport via Billy Graham Pkwy", 3, now + 12 * 60_000, false, null),
            )
        }
        // `pip-<kind>` shows the card in picture-in-picture instead of the shade.
        val pip = kind.startsWith("pip")
        val metric = kind == "drive-metric"
        val notifications = GuidanceNotification(context, t, if (metric) UnitSystem.Metric else UnitSystem.Imperial)

        fun transit(legs: List<Leg>, percent: Int, stage: TransitStage, remaining: Double): GuidanceNotificationContent {
            val model = bar(legs)
            val ride = legs[stage.segmentIndex]
            val glyph = GuidanceProgressStyle.glyph(model, percent, "transit", ride.routeType)
            return notifications.transitContent(stage, ride.line, remaining, false, percent, model, glyph)
        }

        fun travel(mode: String, legs: List<Leg>, percent: Int, kind: ManeuverKind, road: String, metres: Double, remaining: Double): GuidanceNotificationContent {
            val model = bar(legs)
            return notifications.maneuverContent(ManeuverLook(kind), road, metres, remaining, false, percent, model, GuidanceProgressStyle.glyph(model, percent, mode, null))
        }

        fun riding(index: Int, stops: Int, alight: String, alighting: Boolean = false) =
            TransitStage.Riding(index, stops, 2, "Next", alight, null, 1200.0, alighting)

        val content = when (kind.removePrefix("pip").removePrefix("-")) {
            "riding" -> transit(charlotte, 38, riding(1, 4, "Carson"), 1800.0)
            "waiting" -> transit(charlotte, 4, TransitStage.Wait(1, "7th Street Station", minutes(4)), 1800.0)
            "nyc-riding" -> transit(nyc, 30, riding(1, 6, "Times Sq-42 St"), 1500.0)
            "nyc-alighting" -> transit(nyc, 94, riding(3, 1, "Hudson Yards", alighting = true), 240.0)
            "london-waiting" -> transit(london, 6, TransitStage.Wait(1, "Tottenham Court Road", minutes(2)), 1500.0)
            "london-walking" -> transit(london, 2, TransitStage.ToStop(1, "Tottenham Court Road", minutes(7)), 1500.0)
            "bus-transfers" -> transit(busTrip, 30, riding(3, 3, "Main St & 5th Ave"), 2400.0)
            "ferry" -> transit(ferry, 50, riding(1, 1, "Ferry Terminal"), 900.0)
            "mono-white" -> transit(mono, 25, riding(1, 4, "Elm St"), 1500.0)
            "mono-black" -> transit(mono, 75, riding(3, 3, "Oak St"), 900.0)
            "walk" -> travel("walking", listOf(Leg("walking", 1400.0)), 35, ManeuverKind.Left, "Market Street", 120.0, 900.0)
            "cycle" -> travel("cycling", listOf(Leg("cycling", 4200.0), Leg("walking", 150.0)), 60, ManeuverKind.SlightRight, "Little Sugar Creek Greenway", 400.0, 720.0)
            "scooter" -> travel("scooter", listOf(Leg("walking", 120.0), Leg("scooter", 2600.0), Leg("walking", 80.0)), 50, ManeuverKind.KeepLeft, "East Boulevard", 250.0, 420.0)
            "drive-metric" -> travel("driving", listOf(Leg("driving", 18000.0)), 70, ManeuverKind.Roundabout, "Boulevard Périphérique Intérieur", 1200.0, 1100.0)
            "rerouting" -> notifications.statusContent(t("guidance.banner.rerouting"), null, null, false, false, 42, bar(listOf(Leg("driving", 7400.0))), GuidanceProgressStyle.glyph(null, null, "driving", null))
            "finding" -> notifications.statusContent(null, null, null, true, false, null, null, GuidanceProgressStyle.glyph(null, null, "driving", null))
            "drive-arrive" -> travel("driving", listOf(Leg("driving", 7400.0), Leg("walking", 400.0)), 92, ManeuverKind.Arrive, "Bank of America Stadium", 90.0, 120.0)
            else -> travel("driving", listOf(Leg("driving", 7400.0), Leg("walking", 400.0)), 42, ManeuverKind.Right, "South Tryon Street", 480.0, 840.0)
        }
        if (pip) return run { container.pipPreview.value = content }
        context.getSystemService(NotificationManager::class.java).notify(GuidanceNotification.ID, notifications.build(content))
    }
}
