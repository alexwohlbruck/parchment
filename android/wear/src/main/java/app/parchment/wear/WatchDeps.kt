package app.parchment.wear

import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.BulletIndex
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.ServiceAlert
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.search.SearchRow
import app.parchment.wear.lib.search.autocompleteRows
import app.parchment.wear.lib.search.boundsAround
import app.parchment.wear.lib.search.categoryRows
import app.parchment.wear.lib.search.MAX_RESULTS
import app.parchment.wear.services.location.Here
import app.parchment.wear.services.location.MapFix
import kotlinx.coroutines.flow.Flow
import app.parchment.wear.views.signin.SignInState

/** What the screens fetch, swappable for a debug fixture so every screen can be shot without a phone or server. */
interface WatchDeps {
    val phoneInReach: Boolean?
    val locationGranted: Boolean
    suspend fun here(): Here?
    /** The map's live dot: a fix a second with heading, only while collected. */
    fun fixes(): Flow<MapFix>
    fun mapLocationGranted(): Boolean
    suspend fun estimate(from: Here, to: Here, mode: TravelMode): Double?
    suspend fun plans(from: Here, to: Here, name: String, mode: TravelMode): List<RoutePlan>
    suspend fun start(destination: WatchDestination, mode: String): WatchReply?
    suspend fun boards(at: Coordinates, radiusM: Int, nowMs: Long): List<NearbyBoard>
    suspend fun alerts(query: AlertQuery): List<ServiceAlert>
    suspend fun bullets(at: Coordinates): BulletIndex = BulletIndex()
    suspend fun autocomplete(query: String, at: Coordinates): List<SearchRow>
    suspend fun category(presetId: String, at: Coordinates): List<SearchRow>
    suspend fun details(place: WatchPlace): Place? = null
}

/** A debug launch's starting point (`--es watch-fixture <name>`). */
data class Fixture(val deps: WatchDeps, val start: String = "home", val signIn: SignInState = SignInState.Idle, val signingInAs: String? = null, val map: MapContent? = null)

class LiveDeps(private val container: WearContainer) : WatchDeps {
    override val phoneInReach: Boolean? = null
    override val locationGranted get() = container.location.granted
    override suspend fun here() = container.location.current()
    override fun fixes() = container.location.fixes()
    override fun mapLocationGranted() = container.location.granted
    override suspend fun estimate(from: Here, to: Here, mode: TravelMode) = container.directions.estimate(from, to, mode)
    override suspend fun plans(from: Here, to: Here, name: String, mode: TravelMode) = container.directions.plans(from, to, name, mode)
    override suspend fun start(destination: WatchDestination, mode: String) = container.phone.send(WatchCommand.StartGuidance(destination, mode))
    override suspend fun boards(at: Coordinates, radiusM: Int, nowMs: Long) = container.transit.boards(at, radiusM, nowMs)
    override suspend fun alerts(query: AlertQuery) = container.transit.alerts(query)
    override suspend fun bullets(at: Coordinates) = container.transit.bullets(at)
    override suspend fun autocomplete(query: String, at: Coordinates) = autocompleteRows(container.search.autocomplete(query, at).results)
    override suspend fun category(presetId: String, at: Coordinates) =
        categoryRows(container.search.category(presetId, boundsAround(at, CATEGORY_HALF_SIDE_M), MAX_RESULTS).results, container.store.context.value?.settings?.metric ?: true)
    override suspend fun details(place: WatchPlace) = container.places.details(place)

    private companion object {
        const val CATEGORY_HALF_SIDE_M = 1_500.0
    }
}
