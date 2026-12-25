package app.parchment.components.map.portolan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.BuildConfig
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.router.RoutePath
import app.parchment.lib.transit.TRANSIT_GROUP_ID
import app.parchment.lib.transit.TransitClassGroup
import app.parchment.lib.transit.classVisibilityFor
import app.parchment.lib.transit.BulletLookup
import app.parchment.lib.transit.FocusedLeg
import app.parchment.lib.transit.StopRouteRef
import app.parchment.lib.transit.focusedLegs
import app.parchment.lib.transit.stopBullets
import app.parchment.lib.transit.portolan.DrawnBullet
import app.parchment.lib.transit.portolan.DrawnRoute
import app.parchment.lib.transit.portolan.DrawnStop
import app.parchment.lib.transit.portolan.FocusRoute
import app.parchment.types.Coordinates
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.lib.transit.portolan.PortolanRouteRef
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The map time only ticks while a temporal layer shows, so a live network checks the clock itself; it redraws only on a new hour. */
private const val HOUR_CHECK_MS = 60_000L

private fun serviceHourOf(time: ZonedDateTime) = ServiceHour(time.dayOfWeek.value - 1, time.hour)

/** The Transit layer's network (`portolan-transit.store.ts`): on with its row, filtered by its chips and appearance. */
@Composable
fun TransitNetworkSession(state: MapCanvasState, layers: PortolanLayers?, deck: Boolean, navigator: AppNavigator) {
    val container = LocalAppContainer.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val overrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val chosen by container.layerAppearanceStore.chosen.collectAsStateWithLifecycle()
    val time by container.mapTimeStore.time.collectAsStateWithLifecycle()
    val live by container.mapTimeStore.isLive.collectAsStateWithLifecycle()
    val enabled = library.group(TRANSIT_GROUP_ID)?.visible == true
    val fullService = remember(chosen) { container.layerAppearanceStore.appearanceOf(TRANSIT_GROUP_ID)?.id == "full-service" }
    val classesOff = classVisibilityFor(TransitClassGroup.entries.associateWith { overrides[it.rowId] ?: true })
        .filterValues { !it }.keys
    val clockHour by produceState(serviceHourOf(ZonedDateTime.now()), live, enabled) {
        value = serviceHourOf(ZonedDateTime.now())
        while (live && enabled) {
            delay(HOUR_CHECK_MS)
            value = serviceHourOf(ZonedDateTime.now())
        }
    }
    val hour = if (live) clockHour else serviceHourOf(time)
    val linePage = navigator.contentStack.lastOrNull() is Route.TransitRoute
    val segments = state.directions?.trip?.segments
    val version by container.portolanStore.version.collectAsStateWithLifecycle()
    val legs = remember(segments, version) { focusLegs(focusedLegs(segments), container.portolanStore::bullet) }
    val focus = NetworkFocus(linePage, state.transitLine, segments?.map { it.mode }, legs)
    val filters = NetworkFilters(classesOff, hour.takeUnless { fullService }, hour)
    val onStation = { path: String -> navigator.navigate(RoutePath.parse(path, includeDeveloper = BuildConfig.DEBUG)) }
    val onRoute = { feedId: String, routeId: String -> navigator.navigate(Route.TransitRoute(feedId, routeId)) }
    val scope = rememberCoroutineScope()
    SideEffect {
        state.transitNetwork = if (!enabled) null else TransitNetworkWishes(
            filters, focus, onStation,
            onBullet = { ref -> scope.launch { container.transitRoutesService.resolveRoute(ref)?.let { (feed, route) -> onRoute(feed, route) } } },
        )
    }
    DisposableEffect(state) { onDispose { state.transitNetwork = null } }
    TransitNetworkEffect(state, layers, enabled, filters, deck, onStation, onRoute, focus)
}

/** What an engine that draws the network by itself is asked for. Two are equal when they show the same. */
class TransitNetworkWishes(
    val filters: NetworkFilters,
    val focus: NetworkFocus,
    val onStation: (String) -> Unit,
    val onBullet: (PortolanRouteRef) -> Unit,
) {
    override fun equals(other: Any?) = other is TransitNetworkWishes && filters == other.filters && focus == other.focus
    override fun hashCode() = 31 * filters.hashCode() + focus.hashCode()
}

/** The trip's transit legs as the network finds them: each line's route ids, and its stops with the line's bullet. */
private fun focusLegs(legs: List<FocusedLeg>, lookup: BulletLookup): List<FocusRoute> = legs.filter { it.stops.size >= 2 }.map { leg ->
    val route = StopRouteRef(leg.routeIds.firstOrNull().orEmpty(), leg.shortName, leg.longName, null, leg.color)
    val stops = leg.stops.map { stop ->
        val bullet = stopBullets(listOf(route), Coordinates(stop.lat, stop.lng), lookup).map { (_, b) -> DrawnBullet(b.label, b.color, b.shape.id) }
        DrawnStop(stop.name, stop.lng, stop.lat, bullet)
    }
    FocusRoute(leg.routeIds, DrawnRoute(leg.color, null, stops))
}
