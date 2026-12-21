package app.parchment.wear

import app.parchment.lib.guidance.LivePoint
import app.parchment.lib.guidance.LivePointKind
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.LiveSegment
import app.parchment.lib.guidance.LiveSegmentKind
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.lib.watch.WatchStep
import app.parchment.lib.watch.WatchStop
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.LeaveRide
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.nearbyStations
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import app.parchment.types.TransitTrip
import app.parchment.types.AlertActivePeriod
import app.parchment.types.InformedEntity
import app.parchment.wear.lib.search.SearchRow
import app.parchment.wear.lib.transit.routeBullet
import app.parchment.wear.stores.GlanceTime
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.launch
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchAccount
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchLine
import app.parchment.lib.watch.WatchLane
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchSession
import app.parchment.lib.watch.WatchSettings
import app.parchment.lib.watch.WatchTransit
import app.parchment.wear.lib.directions.FirstRide
import app.parchment.wear.lib.directions.RouteLine
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.RouteStep
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.services.auth.DeviceCode
import app.parchment.wear.services.location.Here
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapPin
import kotlinx.coroutines.flow.flowOf
import app.parchment.wear.views.signin.SignInState
import java.time.Instant

/**
 * Debug launches for screenshots without a phone or server (`adb shell am start … --es watch-fixture home`): Grand
 * Central and the same places as the phone's widget fixture. `live` signs in to the native test server (`--es server`)
 * with the real services, for guiding on the watch against a replayed walk.
 */
object WatchFixtures {
    private val here = Here(40.7527, -73.9772)
    private val homePlace = WatchPlace("home", "Home", 40.7306, -73.9866, kind = "home")
    private val workPlace = WatchPlace("work", "Work", 40.7484, -73.9857, kind = "work")
    private val favourites = listOf(
        WatchPlace("gct", "Grand Central Terminal", 40.7527, -73.9772, collection = "Saved"),
        WatchPlace("bryant", "Bryant Park", 40.7536, -73.9832, collection = "Saved"),
        WatchPlace("moma", "The Museum of Modern Art", 40.7614, -73.9776, collection = "Museums"),
        WatchPlace("katz", "Katz's Delicatessen", 40.7223, -73.9874, collection = "Food"),
    )
    private val now = System.currentTimeMillis()
    private val friends = listOf(
        WatchFriend("grace", "Grace Hopper", 40.7580, -73.9855, updatedAt = now - 4 * 60_000, avatarKey = "grace", place = "Midtown", battery = 72),
        WatchFriend("alan", "Alan Turing", 40.7411, -73.9897, updatedAt = now - 12 * 60_000, avatarKey = "alan", place = "Flatiron"),
        WatchFriend("katherine", "Katherine Johnson", 40.7061, -74.0087, updatedAt = now - 50 * 60_000, avatarKey = "katherine", place = "Financial District"),
    )
    private val savedStops = listOf(
        WatchStop("stop-gct", "Grand Central–42 St", lat = 40.7527, lng = -73.9772),
        WatchStop("stop-union", "14 St–Union Sq", lat = 40.7347, lng = -73.9904),
    )
    private val recents = listOf(
        WatchRecent("place", "Blue Bottle Coffee", "Bryant Park", 40.7537, -73.9846, path = "/place/blue-bottle"),
        WatchRecent("search", "pharmacy", query = "pharmacy"),
        WatchRecent("place", "The Morgan Library", "Madison Ave", 40.7492, -73.9814, path = "/place/morgan"),
        WatchRecent("place", "Whitney Museum", "Meatpacking", 40.7396, -74.0089, path = "/place/whitney"),
    )
    private val context = WatchContext(
        account = WatchAccount("ada", "Ada Lovelace"),
        settings = WatchSettings(units = "imperial"),
        frequents = listOf(homePlace, workPlace),
        favourites = favourites,
        savedStops = savedStops,
        recents = recents,
        friends = friends,
        lastModes = mapOf("home" to "transit", "work" to "walking"),
        sentAt = now,
    )

    private val lex = TransitRoute("MTA:6", "6", "Lexington Av Local", "00933C", "FFFFFF", type = 1)
    private val four = TransitRoute("MTA:4", "4", "Lexington Av Express", "00933C", "FFFFFF", type = 1)
    private val seven = TransitRoute("MTA:7", "7", "Flushing Local", "B933AD", "FFFFFF", type = 1)
    private val shuttle = TransitRoute("MTA:GS", "S", "42 St Shuttle", "808183", "FFFFFF", type = 1)
    private fun run(route: TransitRoute, headsign: String, minutes: Int, live: Boolean, direction: Int = 0) = TransitDeparture(
        departureAt = java.time.Instant.ofEpochMilli(now + minutes * 60_000L + 20_000).toString(),
        realTime = live,
        headsign = headsign,
        trip = TransitTrip(headsign = headsign, directionId = direction, routeId = route.id),
        route = route,
    )
    private val boards = listOf(
        NearbyBoard("Grand Central–42 St", 40.7527, -73.9772, "MTA", 60.0, listOf(
            run(lex, "Brooklyn Bridge", 2, true), run(lex, "Brooklyn Bridge", 9, true), run(lex, "Brooklyn Bridge", 17, false),
            run(lex, "Pelham Bay Park", 4, true, 1), run(lex, "Pelham Bay Park", 12, false, 1),
            run(four, "Crown Hts–Utica Av", 6, true), run(four, "Crown Hts–Utica Av", 14, true),
            run(seven, "34 St–Hudson Yards", 3, false), run(seven, "34 St–Hudson Yards", 8, false),
            run(shuttle, "Times Sq–42 St", 1, true), run(shuttle, "Times Sq–42 St", 5, true),
        )),
        NearbyBoard("5 Av", 40.7536, -73.9818, "MTA", 320.0, listOf(run(seven, "Flushing–Main St", 5, true, 1), run(seven, "Flushing–Main St", 11, false, 1))),
    )
    private val alerts = listOf(
        ServiceAlert("a1", "MTA", effect = "SIGNIFICANT_DELAYS", header = "4 trains are running with delays after a signal problem at Bowling Green.",
            informedEntities = listOf(InformedEntity(routeId = "MTA:4"))),
    )
    private val results = listOf(
        SearchRow("bb", "Blue Bottle Coffee", "Coffee shop", 40.7537, -73.9846),
        SearchRow("joe", "Joe Coffee", "Coffee shop", 40.7507, -73.9785),
        SearchRow("ralph", "Ralph's Coffee", "Café", 40.7559, -73.9749),
        SearchRow("starbucks", "Starbucks", "Coffee shop", 40.7542, -73.9779),
    )
    private val times = mapOf("home" to 1_380.0, "work" to 840.0, "gct" to 120.0, "bryant" to 420.0, "moma" to 660.0, "katz" to 1_500.0)

    private val walkLine = listOf(
        listOf(-73.9772, 40.7527), listOf(-73.9795, 40.7536), listOf(-73.9812, 40.7512), listOf(-73.9839, 40.7476), listOf(-73.9852, 40.7486), listOf(-73.9857, 40.7484),
    )
    private val walk = RoutePlan(
        durationSeconds = 840.0,
        arriveAt = Instant.now().plusSeconds(840),
        leaveBy = null,
        lines = emptyList(),
        firstRide = null,
        steps = listOf(
            RouteStep(ManeuverKind.Straight, "Head west on E 42nd St", 160.0),
            RouteStep(ManeuverKind.Left, "Turn left onto Madison Ave", 650.0),
            RouteStep(ManeuverKind.Right, "Turn right onto W 34th St", 220.0),
            RouteStep(ManeuverKind.Arrive, "Arrive at Work", 0.0),
        ),
        geometry = walkLine,
        via = "Madison Ave",
    )
    private val six = RouteLine("6", "00933C", "FFFFFF", "1")
    private val transit = RoutePlan(
        durationSeconds = 1_380.0,
        arriveAt = Instant.now().plusSeconds(1_380),
        leaveBy = Instant.now().plusSeconds(6 * 60 + 30),
        lines = listOf(six, RouteLine("L", "A7A9AC", "FFFFFF", "1")),
        firstRide = FirstRide(six, Instant.now().plusSeconds(9 * 60), "Grand Central–42 St"),
        steps = listOf(
            RouteStep(ManeuverKind.Straight, "Walk to Grand Central–42 St", 120.0),
            RouteStep(ManeuverKind.Board, "6 · Brooklyn Bridge", 2_400.0),
            RouteStep(ManeuverKind.Board, "L · Canarsie", 1_100.0),
            RouteStep(ManeuverKind.Arrive, "Arrive at Home", 0.0),
        ),
    )

    private class Deps(override val phoneInReach: Boolean = true, private val startReply: WatchReply = WatchReply(true), private val empty: Boolean = false) : WatchDeps {
        override val locationGranted = true
        override suspend fun here() = here
        override fun fixes() = flowOf(MapFix(here.lat, here.lng, accuracyM = 35f, headingDeg = 300f))
        override fun mapLocationGranted() = true
        override suspend fun estimate(from: Here, to: Here, mode: TravelMode) =
            times.entries.firstOrNull { (id) -> (listOf(homePlace, workPlace) + favourites).first { it.id == id }.let { it.lat == to.lat && it.lng == to.lng } }?.value
        override suspend fun plans(from: Here, to: Here, name: String, mode: TravelMode) =
            if (mode == TravelMode.Transit) listOf(transit) else listOf(walk, walk.copy(durationSeconds = 960.0, arriveAt = Instant.now().plusSeconds(960), via = "5th Ave"))
        override suspend fun start(destination: WatchDestination, mode: String) = startReply
        override suspend fun boards(at: Coordinates, radiusM: Int, nowMs: Long) = if (empty) emptyList() else boards.take(if (radiusM < 100) 1 else 2)
        override suspend fun alerts(query: AlertQuery) = alerts
        override suspend fun autocomplete(query: String, at: Coordinates) = results
        override suspend fun category(presetId: String, at: Coordinates) = results
    }

    private val transitBar = LiveProgress(
        listOf(LiveSegment(400, LiveSegmentKind.Walk), LiveSegment(2_600, LiveSegmentKind.Ride, "00933C"), LiveSegment(300, LiveSegmentKind.Walk)),
        listOf(LivePoint(3_000, LivePointKind.GetOff, "00933C")),
    )

    private fun guidance(
        headline: String = "W 34th St",
        icon: ManeuverKind? = ManeuverKind.Left,
        then: Boolean = false,
        transit: WatchTransit? = null,
        road: String? = headline,
        arrived: Boolean = false,
    ) = WatchGuidanceState(
        active = !arrived,
        mode = if (transit != null) "transit" else "walking",
        destinationName = "Work",
        headline = headline,
        road = road,
        distanceText = icon?.let { "500 ft" },
        distanceMeters = 152.0,
        maneuverIcon = icon?.id,
        nextHeadline = if (then) "5th Ave" else null,
        nextManeuverIcon = if (then) ManeuverKind.Right.id else null,
        arrivalTime = "Arrive 9:14 AM",
        remainingText = "12 min",
        progress = 38,
        transit = transit,
        bar = if (transit != null) transitBar else null,
        chip = if (transit == null && icon != null) "500 ft" else null,
        arrived = arrived,
        cue = WatchCue(CueKind.Prepare, CueTurn.Left, "fixture"),
        sentAt = System.currentTimeMillis(),
    )

    /** A stand-in picture for a friend: their initial on a colour, as the phone would send a photo. */
    private fun avatar(friend: WatchFriend, colour: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colour)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 48f; textAlign = Paint.Align.CENTER }
        canvas.drawText(friend.name.take(1), 48f, 64f, ink)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun glance(container: WearContainer) {
        val t = container.translate
        val home = LeaveByDestination("home", LeaveByKind.Home, "Home", homePlace.lat, homePlace.lng)
        val ride = LeaveRide(WidgetBullet("6", "00933C", "FFFFFF"), now + 9 * 60_000, "Grand Central–42 St")
        container.glance.update {
            it.copy(
                nearby = NearbyCache(now, nearbyStations(boards, Coordinates(here.lat, here.lng), now, "", runs = 3) { route, at -> routeBullet(route, at, t) }),
                leaveBy = LeaveByCache(now, listOf(home), "home", "transit", listOf(LeavePlan(now + 6 * 60_000 + 30_000, now + 23 * 60_000, "transit", listOf(ride)))),
                times = mapOf("home" to GlanceTime(1_380.0, "transit", now), "work" to GlanceTime(840.0, "walking", now)),
            )
        }
        val colours = listOf(0xFF6750A4.toInt(), 0xFF00796B.toInt(), 0xFFB3261E.toInt())
        friends.forEachIndexed { i, friend ->
            container.scope.launch { container.images.save(friend.avatarImage!!, avatar(friend, colours[i])) }
        }
    }

    fun apply(name: String, container: WearContainer): Fixture {
        val session = WatchSession(container.signInServer, "fixture", "2027-01-10T00:00:00.000Z", "fixture", "ada")
        fun signedIn(store: WatchContext? = context) {
            container.sessions.adopt(session)
            if (store != null) container.store.setPhoneContext(store) else container.store.clear()
            glance(container)
        }
        fun signedOut() = container.auth.wipe()
        fun mirror(state: WatchGuidanceState, ageMs: Long = 0) {
            signedIn()
            container.store.setGuidance(state, System.currentTimeMillis() - ageMs)
            container.ongoing.guidance(state)
        }
        val code = DeviceCode("fixture", "H7KM3Q", "https://map.parchment.app/link", 5, 600)
        val now = System.currentTimeMillis()
        return when (name) {
            "signed-out" -> Fixture(Deps()).also { signedOut() }
            "finish-on-phone" -> Fixture(Deps(), signIn = SignInState.FinishOnPhone).also { signedOut() }
            "code" -> Fixture(Deps(), signIn = SignInState.Code(code)).also { signedOut() }
            "code-expired" -> Fixture(Deps(), signIn = SignInState.Expired).also { signedOut() }
            "signing-in" -> Fixture(Deps(), signingInAs = "ada").also { signedIn() }
            "home-empty" -> Fixture(Deps()).also { signedIn(context.copy(frequents = emptyList(), favourites = emptyList())) }
            "watch-only" -> Fixture(Deps(phoneInReach = false)).also { signedIn(null) }
            "saved" -> Fixture(Deps(), start = "saved").also { signedIn() }
            "route-walk" -> Fixture(Deps(), start = "route/work").also { signedIn() }
            "route-transit" -> Fixture(Deps(), start = "route/home").also { signedIn() }
            "steps" -> Fixture(Deps(), start = "steps/work").also { signedIn() }
            "start-on-phone" -> Fixture(Deps(phoneInReach = false), start = "route/work").also { signedIn() }
            "needs-phone" -> Fixture(Deps(startReply = WatchReply(false, WatchError.needsPhone)), start = "route/work").also { signedIn() }
            "account" -> Fixture(Deps(), start = "account").also { signedIn() }
            "guidance-turn" -> Fixture(Deps(), start = "guidance").also { mirror(guidance()) }
            "guidance-then" -> Fixture(Deps(), start = "guidance").also { mirror(guidance(then = true)) }
            "guidance-lanes" -> Fixture(Deps(), start = "guidance").also {
                mirror(
                    guidance("Hawthorne Ln", ManeuverKind.Roundabout).copy(
                        mode = "driving",
                        exit = 2,
                        lanes = listOf(WatchLane(listOf("left"), false), WatchLane(listOf("through"), true), WatchLane(listOf("through", "right"), true)),
                    ),
                )
            }
            "guidance-home" -> Fixture(Deps()).also { mirror(guidance()) }
            "transit-waiting" -> Fixture(Deps(), start = "guidance").also {
                mirror(guidance("Board the 6", icon = null, road = "Grand Central–42 St", transit = WatchTransit("wait", WatchLine("6", "00933C", "FFFFFF", "1"), departureAt = now + 4 * 60_000 + 30_000, boardStop = "Grand Central–42 St")))
            }
            "transit-riding" -> Fixture(Deps(), start = "guidance").also {
                mirror(guidance("Get off at Astor Pl", icon = null, road = "3 stops left", transit = WatchTransit("riding", WatchLine("6", "00933C", "FFFFFF", "1"), stopsLeft = 3, alightStop = "Astor Pl")))
            }
            "get-off" -> Fixture(Deps(), start = "guidance").also {
                mirror(guidance("Get off now", icon = null, road = "Astor Pl", transit = WatchTransit("riding", WatchLine("6", "00933C", "FFFFFF", "1"), stopsLeft = 1, alightStop = "Astor Pl")))
            }
            "arrived" -> Fixture(Deps(), start = "guidance").also { mirror(guidance(arrived = true)) }
            "phone-away" -> Fixture(Deps(), start = "guidance").also { mirror(guidance(), ageMs = 120_000) }
            "guidance-steps" -> Fixture(Deps(), start = "guidance").also {
                mirror(guidance())
                container.store.setSteps(WatchRouteSteps("fixture", walk.steps.map { WatchStep(it.kind.id, it.text, it.distanceMeters) }))
            }
            "light" -> Fixture(Deps()).also { signedIn(context.copy(settings = context.settings.copy(appearance = "light"))) }
            "nearby" -> Fixture(Deps(), start = "nearby").also { signedIn() }
            "nearby-empty" -> Fixture(Deps(empty = true), start = "nearby").also { signedIn(context.copy(savedStops = emptyList())) }
            "search" -> Fixture(Deps(), start = "search").also { signedIn() }
            "friends" -> Fixture(Deps(), start = "friends").also { signedIn() }
            "map" -> Fixture(Deps(), start = "map").also { signedIn() }
            "map-route" -> Fixture(Deps(), start = "map", map = MapContent(listOf(MapPin("work", "Work", workPlace.lat, workPlace.lng, "work")), walkLine)).also { signedIn() }
            "map-pins" -> Fixture(Deps(), start = "map", map = MapContent(favourites.map { MapPin(it.id, it.name, it.lat, it.lng) } + friends.take(1).map { MapPin("friend-${it.handle}", it.name, it.lat, it.lng, avatarKey = it.avatarImage) }, focus = "bryant")).also { signedIn() }
            "guidance-map" -> Fixture(Deps(), start = "guidance").also {
                mirror(guidance())
                container.store.setSteps(WatchRouteSteps("fixture", walk.steps.map { WatchStep(it.kind.id, it.text, it.distanceMeters) }, walkLine))
            }
            "friends-empty" -> Fixture(Deps(), start = "friends").also { signedIn(context.copy(friends = emptyList())) }
            "live" -> Fixture(LiveDeps(container)).also {
                container.sessions.adopt(WatchSession(container.signInServer, "native-test-session", "2027-01-10T00:00:00.000Z", "native-test", "magellan"))
            }
            else -> Fixture(Deps()).also { signedIn() }
        }
    }
}
