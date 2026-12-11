package app.parchment.wear

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchAccount
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchLine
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
import app.parchment.wear.views.signin.SignInState
import java.time.Instant

/**
 * Debug launches for screenshots without a phone or server (`adb shell am start … --es watch-fixture home`): Grand
 * Central and the same places as the phone's widget fixture.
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
    private val context = WatchContext(
        account = WatchAccount("ada", "Ada Lovelace"),
        settings = WatchSettings(units = "imperial"),
        frequents = listOf(homePlace, workPlace),
        favourites = favourites,
        lastModes = mapOf("home" to "transit", "work" to "walking"),
        sentAt = System.currentTimeMillis(),
    )
    private val times = mapOf("home" to 1_380.0, "work" to 840.0, "gct" to 120.0, "bryant" to 420.0, "moma" to 660.0, "katz" to 1_500.0)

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

    private class Deps(override val phoneInReach: Boolean = true, private val startReply: WatchReply = WatchReply(true)) : WatchDeps {
        override val locationGranted = true
        override suspend fun here() = here
        override suspend fun estimate(from: Here, to: Here, mode: TravelMode) =
            times.entries.firstOrNull { (id) -> (listOf(homePlace, workPlace) + favourites).first { it.id == id }.let { it.lat == to.lat && it.lng == to.lng } }?.value
        override suspend fun plan(from: Here, to: Here, name: String, mode: TravelMode) = if (mode == TravelMode.Transit) transit else walk
        override suspend fun start(destination: WatchDestination, mode: String) = startReply
    }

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
        arrived = arrived,
        cue = WatchCue(CueKind.Prepare, CueTurn.Left, "fixture"),
        sentAt = System.currentTimeMillis(),
    )

    fun apply(name: String, container: WearContainer): Fixture {
        val session = WatchSession(container.api.baseUrl, "fixture", "2027-01-10T00:00:00.000Z", "fixture", "ada")
        fun signedIn(store: WatchContext? = context) {
            container.sessions.adopt(session)
            if (store != null) container.store.setContext(store) else container.store.clear()
        }
        fun signedOut() = container.auth.wipe()
        fun mirror(state: WatchGuidanceState, ageMs: Long = 0) {
            signedIn()
            container.store.setGuidance(state, System.currentTimeMillis() - ageMs)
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
            else -> Fixture(Deps()).also { signedIn() }
        }
    }
}
