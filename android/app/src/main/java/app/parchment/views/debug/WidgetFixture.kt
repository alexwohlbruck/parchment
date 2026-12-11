package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.LineProblem
import app.parchment.lib.widgets.WatchedLine
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.types.FrequentType
import kotlinx.coroutines.launch

/** Widgets, shortcuts and the tile (23d, 23e) filled from fixtures, for the design pass. */
object WidgetFixture {
    private fun nearbyStations(at: (Int) -> Long): List<NearbyStation> {
        fun line(label: String, color: String, headsign: String, minutes: List<Int>, live: Boolean, alert: Boolean = false) =
            NearbyLine(label, label, WidgetBullet(label, color), headsign, minutes.map(at), live, alert)
        return listOf(
            NearbyStation(
                "Grand Central – 42 St", 40.7518, -73.9765, distance = 80.0,
                lines = listOf(
                    line("S", "808183", "Times Sq – 42 St", listOf(1, 6, 11), true),
                    line("6", "00933C", "Pelham Bay Park", listOf(3, 8, 14), true),
                    line("7", "B933AD", "Flushing – Main St", listOf(4, 10, 17), true, alert = true),
                    line("4", "00933C", "Woodlawn", listOf(6, 13, 21), false),
                    line("5", "00933C", "Flatbush Av", listOf(9, 18), true),
                ),
            ),
            NearbyStation(
                "Grand Central", 40.7527, -73.9772, distance = 150.0,
                lines = listOf(
                    line("Hudson", "009B3A", "Poughkeepsie", listOf(7, 37), false),
                    line("Harlem", "0039A6", "Southeast", listOf(12, 42), true),
                    line("New Haven", "EE0034", "Stamford", listOf(18, 33), false, alert = true),
                ),
            ),
        )
    }

    private val home = SnapshotPlace("home", "Home", "1 Main St", 35.2101, -80.8590, FrequentType.HOME, "/place/node/1")
    private val work = SnapshotPlace("work", "Work", "Bank of America Plaza", 35.2271, -80.8431, FrequentType.WORK, "/place/node/2")
    private val stop = SnapshotPlace("stop", "7th Street Station", "7th Street Station", 35.2290, -80.8380, null, "/place/node/3", stop = true)

    fun install(container: AppContainer) {
        val now = System.currentTimeMillis()
        val at = { minutes: Int -> now + minutes * 60_000L }
        val four = WidgetBullet("4", "00933C")
        val five = WidgetBullet("5", "00933C")
        val leaveBy = LeaveByCache(
            now,
            destinations = listOf(home, work).map { LeaveByDestination(it.id, if (it == home) LeaveByKind.Home else LeaveByKind.Work, it.label, it.lat, it.lng, it.path) },
            shown = home.id,
            mode = "transit",
            plans = listOf(
                LeavePlan(at(6), at(38), "transit", listOf(LeaveRide(four, at(9), "Grand Central – 42 St"))),
                LeavePlan(at(11), at(44), "transit", listOf(LeaveRide(five, at(14), "Grand Central – 42 St"))),
                LeavePlan(at(15), at(51), "transit", listOf(LeaveRide(WidgetBullet("S", "808183"), at(18)), LeaveRide(WidgetBullet("A", "0062CF"), at(26)))),
            ),
        )
        container.widgetStore.fixture = true
        val lines = listOf("4" to "00933C", "5" to "00933C", "6" to "00933C", "7" to "B933AD", "S" to "808183")
            .map { (label, color) -> WatchedLine("nyct", label, label, WidgetBullet(label, color)) }
        val problems = listOf(
            LineProblem(
                WatchedLine("mnr", "2", "Hudson", WidgetBullet("Hudson", "009B3A")), container.strings.t("place.transit.alerts.effect.SIGNIFICANT_DELAYS"),
                "Trains are running up to 15 minutes late after an earlier signal problem near Croton-Harmon.", severe = false,
            ),
            LineProblem(lines[3].copy(name = "7 Flushing Local"), container.strings.t("place.transit.alerts.effect.DETOUR"), "No 7 trains between Queensboro Plaza and 74 St.", severe = false),
        )
        container.widgetStore.update {
            it.copy(leaveBy = leaveBy, nearby = NearbyCache(now, nearbyStations(at)), lines = lines, linesAtMs = now, problems = problems, problemsAtMs = now)
        }
        container.platformSnapshot.useFixture(PlatformSnapshot(true, listOf(home, work, stop)))
        container.scope.launch { container.widgetSurfaces.redraw() }
    }
}
