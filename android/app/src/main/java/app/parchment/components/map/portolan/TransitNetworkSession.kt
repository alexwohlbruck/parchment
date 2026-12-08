package app.parchment.components.map.portolan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.BuildConfig
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.router.RoutePath
import app.parchment.lib.transit.TRANSIT_GROUP_ID
import app.parchment.lib.transit.TransitClassGroup
import app.parchment.lib.transit.classVisibilityFor
import app.parchment.lib.transit.portolan.PortolanLayers
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.router.AppNavigator
import app.parchment.router.Route

/** The Transit layer's network (`portolan-transit.store.ts`): on with its row, filtered by its chips and appearance. */
@Composable
fun TransitNetworkSession(state: MapCanvasState, layers: PortolanLayers?, deck: Boolean, navigator: AppNavigator) {
    val container = LocalAppContainer.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val overrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val chosen by container.layerAppearanceStore.chosen.collectAsStateWithLifecycle()
    val time by container.mapTimeStore.time.collectAsStateWithLifecycle()
    val enabled = library.group(TRANSIT_GROUP_ID)?.visible == true
    val fullService = remember(chosen) { container.layerAppearanceStore.appearanceOf(TRANSIT_GROUP_ID)?.id == "full-service" }
    val classesOff = classVisibilityFor(TransitClassGroup.entries.associateWith { overrides[it.rowId] ?: true })
        .filterValues { !it }.keys
    val hour = ServiceHour(time.dayOfWeek.value - 1, time.hour)
    TransitNetworkEffect(
        state, layers, enabled, NetworkFilters(classesOff, hour.takeUnless { fullService }, hour), deck,
        onStation = { path -> navigator.navigate(RoutePath.parse(path, includeDeveloper = BuildConfig.DEBUG)) },
        onRoute = { feedId, routeId -> navigator.navigate(Route.TransitRoute(feedId, routeId)) },
    )
}
