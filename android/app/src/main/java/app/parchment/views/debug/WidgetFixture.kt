package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.widgets.StopBoard
import app.parchment.lib.widgets.TripTime
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.WidgetDeparture
import app.parchment.types.FrequentType
import kotlinx.coroutines.launch

/** Widgets, shortcuts and the tile (23d, 23e) filled from fixtures, for the design pass. */
object WidgetFixture {
    private val home = SnapshotPlace("home", "Home", "1 Main St", 35.2101, -80.8590, FrequentType.HOME, "/place/node/1")
    private val work = SnapshotPlace("work", "Work", "Bank of America Plaza", 35.2271, -80.8431, FrequentType.WORK, "/place/node/2")
    private val stop = SnapshotPlace("stop", "7th Street Station", "7th Street Station", 35.2290, -80.8380, null, "/place/node/3")

    fun install(container: AppContainer) {
        val now = System.currentTimeMillis()
        fun run(line: String, color: String, headsign: String, minutes: Int, live: Boolean) =
            WidgetDeparture(line, color, "FFFFFF", headsign, now + minutes * 60_000L, live)
        container.widgetStore.update {
            it.copy(
                boards = mapOf(
                    stop.id to StopBoard(
                        now,
                        listOf(
                            run("Blue", "0072CE", "I-485/South Blvd", 3, true),
                            run("Gold", "D4A017", "French Street", 7, false),
                            run("Blue", "0072CE", "UNC Charlotte", 11, true),
                            run("Blue", "0072CE", "I-485/South Blvd", 18, false),
                        ),
                    ),
                ),
                trips = mapOf(home.id to TripTime(now, 21 * 60.0, "driving"), work.id to TripTime(now, 34 * 60.0, "transit")),
            )
        }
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
        container.widgetStore.update { it.copy(leaveBy = leaveBy) }
        container.platformSnapshot.useFixture(PlatformSnapshot(true, listOf(home, work, stop)))
        container.scope.launch { container.widgetSurfaces.redraw() }
    }
}
