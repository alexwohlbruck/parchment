package app.parchment.wear

import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.services.location.Here
import app.parchment.wear.views.signin.SignInState

/** What the screens fetch, swappable for a debug fixture so every screen can be shot without a phone or server. */
interface WatchDeps {
    val phoneInReach: Boolean?
    val locationGranted: Boolean
    suspend fun here(): Here?
    suspend fun estimate(from: Here, to: Here, mode: TravelMode): Double?
    suspend fun plan(from: Here, to: Here, name: String, mode: TravelMode): RoutePlan?
    suspend fun start(destination: WatchDestination, mode: String): WatchReply?
}

/** A debug launch's starting point (`--es watch-fixture <name>`). */
data class Fixture(val deps: WatchDeps, val start: String = "home", val signIn: SignInState = SignInState.Idle, val signingInAs: String? = null)

class LiveDeps(private val container: WearContainer) : WatchDeps {
    override val phoneInReach: Boolean? = null
    override val locationGranted get() = container.location.granted
    override suspend fun here() = container.location.current()
    override suspend fun estimate(from: Here, to: Here, mode: TravelMode) = container.directions.estimate(from, to, mode)
    override suspend fun plan(from: Here, to: Here, name: String, mode: TravelMode) = container.directions.plan(from, to, name, mode)
    override suspend fun start(destination: WatchDestination, mode: String) =
        container.phone.send(app.parchment.lib.watch.WatchCommand.StartGuidance(destination, mode))
}
