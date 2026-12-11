package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.OpenSpan
import app.parchment.lib.widgets.WantToGoPlace
import app.parchment.lib.widgets.WidgetFriend
import app.parchment.lib.widgets.WeekEntry
import app.parchment.lib.widgets.WeekSummary
import app.parchment.lib.widgets.weekStartMs
import app.parchment.lib.widgets.weekSummary
import app.parchment.lib.widgets.LineProblem
import app.parchment.lib.widgets.WatchedLine
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.types.Coordinates
import app.parchment.types.FrequentType
import kotlinx.coroutines.launch

/** Widgets, shortcuts and the tile (23d, 23e) filled from fixtures, for the design pass. */
object WidgetFixture {
    /** A week of commuting by train, walking at lunch and a weekend drive. */
    private fun fixtureWeek(now: Long): WeekSummary {
        val zone = java.time.ZoneId.systemDefault()
        val firstDay = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek
        val start = weekStartMs(now, zone, firstDay)
        val at = { day: Int, hour: Double -> start + day * 86_400_000L + (hour * 3_600_000).toLong() }
        val entries = (0 until 7).flatMap { day ->
            (if (day < 5) listOf(
                WeekEntry.Segment("walking", at(day, 8.0), 900.0), WeekEntry.Segment("transit", at(day, 8.2), 9_500.0),
                WeekEntry.Segment("walking", at(day, 12.5), 1_800.0), WeekEntry.Segment("transit", at(day, 17.5), 9_500.0),
                WeekEntry.Stop(Coordinates(40.7484 + day * 0.002, -73.9857), at(day, 12.6)),
            ) else listOf(WeekEntry.Segment("driving", at(day, 11.0), 32_000.0), WeekEntry.Segment("cycling", at(day, 15.0), 6_000.0))) +
                WeekEntry.Segment("walking", at(day - 7, 9.0), 22_000.0)
        }
        return weekSummary(entries, now, zone, firstDay)
    }

    /** Where the fixture's user is: Grand Central, as on iOS, so the two apps' shots compare one to one. */
    val HERE = Coordinates(40.7527, -73.9772)

    /** Places near Grand Central, open now, with drawn stand-in photos. */
    private fun wantToGo(container: AppContainer, now: Long): List<WantToGoPlace> = listOf(
        listOf("cafe", "Joe Coffee", 40.7547, -73.9780, 5.0, 0xFF8D5524, 0xFFF39C12),
        listOf("ramen", "Totto Ramen", 40.7563, -73.9855, 3.0, 0xFFC0392B, 0xFFF39C12),
        listOf("books", "Kinokuniya", 40.7540, -73.9840, 2.5, 0xFF1A73E8, 0xFF4FC3F7),
        listOf("park", "Bryant Park", 40.7536, -73.9832, 6.0, 0xFF27AE60, 0xFF52E3A1),
    ).map { row ->
        val id = row[0] as String
        val name = "want-to-go-$id.jpg"
        val bitmap = androidx.core.graphics.createBitmap(480, 480)
        android.graphics.Canvas(bitmap).drawPaint(android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 480f, 480f, (row[5] as Long).toInt(), (row[6] as Long).toInt(), android.graphics.Shader.TileMode.CLAMP)
        })
        container.widgetStore.picture(name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        WantToGoPlace(id, row[1] as String, "/place/coords/${row[2]}/${row[3]}", row[2] as Double, row[3] as Double, name, listOf(OpenSpan(now - 3_600_000L, now + ((row[4] as Double) * 3_600_000).toLong())))
    }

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

    private val home = SnapshotPlace("home", "Home", "Home", 40.6782, -73.9442, FrequentType.HOME, "/place/coords/40.6782/-73.9442")
    private val work = SnapshotPlace("work", "Work", "Work", 40.7484, -73.9857, FrequentType.WORK, "/place/coords/40.7484/-73.9857")
    private val gct = SnapshotPlace("gct", "Grand Central Terminal", "Grand Central Terminal", 40.7527, -73.9772, null, "/place/node/2017412013")
    private val cafe = SnapshotPlace("cafe", "Joe Coffee", "Joe Coffee", 40.7420, -73.9950, null, "/place/coords/40.742/-73.995")
    private val stops = listOf(
        SnapshotPlace("gct-stop", "Grand Central", "Grand Central", 40.7527, -73.9772, null, "/place/node/2017412013", stop = true),
        SnapshotPlace("union", "14 St – Union Sq", "14 St – Union Sq", 40.7347, -73.9897, null, "/place/location/14%20St%20%E2%80%93%20Union%20Sq/40.7347/-73.9897", stop = true),
    )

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
                LeavePlan(at(15), at(51), "transit", listOf(LeaveRide(WidgetBullet("S", "808183"), at(18), "Grand Central"), LeaveRide(WidgetBullet("A", "0062CF"), at(26), "Times Sq"))),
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
            it.copy(
                leaveBy = leaveBy, nearby = NearbyCache(now, nearbyStations(at)), lines = lines, linesAtMs = now, problems = problems, problemsAtMs = now,
                wantToGoList = "Want to go", wantToGo = wantToGo(container, now), wantToGoAtMs = now,
                friends = listOf(
                    WidgetFriend("sam", "Sam Rivera", "SR", "cobalt", lat = 40.7520, lng = -73.9800, updatedAtMs = now - 4 * 60_000L, place = "Midtown"),
                    WidgetFriend("jo", "Jo Park", "JP", "coral", lat = 40.7503, lng = -73.9722, updatedAtMs = now - 12 * 60_000L, place = "Murray Hill"),
                    WidgetFriend("ada", "Ada Okafor", "AO", "forest", lat = 40.7061, lng = -73.9969, updatedAtMs = now - 35 * 60_000L, place = "Financial District"),
                    WidgetFriend("lee", "Lee Chen", "LC", "violet", lat = 40.6782, lng = -73.9442, updatedAtMs = now - 90 * 60_000L, place = "Crown Heights"),
                ),
                friendsAtMs = now,
                week = fixtureWeek(now),
                weekAtMs = now,
            )
        }
        container.platformSnapshot.useFixture(PlatformSnapshot(true, listOf(home, work, gct, cafe) + stops))
        container.scope.launch { container.widgetSurfaces.redraw() }
    }
}
