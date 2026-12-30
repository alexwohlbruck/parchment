package app.parchment.components.guidance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.parchment.LocalAppContainer
import app.parchment.components.guidance.panels.GuidanceMenuRow
import app.parchment.components.guidance.panels.ParkingOfferCard
import app.parchment.components.guidance.panels.ParkingSearch
import app.parchment.components.guidance.panels.nearRideEnd
import app.parchment.components.guidance.panels.rideParkingDestination
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.guidance.GuidanceCameraState
import app.parchment.lib.guidance.ParkedVehicle
import app.parchment.lib.guidance.fitFlat
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.guidance.canReroute
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.types.Coordinates

private const val FRAME_MS = 600

/** Search along the route and parking (14f parts 6 and 7): the parking search, and framing what a panel finds. */
@Stable
class GuidanceExtras internal constructor(
    private val store: GuidanceStore,
    private val canvas: MapCanvasState,
    private val camera: GuidanceCameraState,
    private val density: Float,
    private val window: () -> ClosedFloatingPointRange<Float>,
    val parking: ParkingSearch,
) {
    private var framed = false

    /** Frames [points] and the traveller in the map left between the banner and the sheet, until [release]. */
    fun frame(points: List<Coordinates>) {
        val bounds = boundsOfPoints(points + listOfNotNull(store.state.value.progress?.puck?.position)) ?: return
        val width = canvas.size?.first ?: return
        val area = window()
        val fit = fitFlat(bounds, width / density, ((area.endInclusive - area.start) / density).toDouble())
        camera.overview()
        framed = true
        canvas.easeGuidanceCamera(fit.center, fit.zoom, 0.0, 0.0, ((area.start + area.endInclusive) / 2).toDouble(), FRAME_MS)
    }

    /** Back to following the traveller, if [frame] took the camera. */
    fun release() {
        if (framed) camera.follow()
        framed = false
    }
}

/** [window] is the map left visible, top to bottom in pixels. */
@Composable
fun rememberGuidanceExtras(store: GuidanceStore, canvas: MapCanvasState, camera: GuidanceCameraState, window: () -> ClosedFloatingPointRange<Float>): GuidanceExtras {
    val container = LocalAppContainer.current
    val density = LocalDensity.current.density
    val area by rememberUpdatedState(window)
    return remember(store, canvas, camera, density) {
        GuidanceExtras(store, canvas, camera, density, { area() }, ParkingSearch(container.routeSearchService, store.stops))
    }
}

/** The menu's Search along route and, near the end of a drive or ride, Find parking. */
@Composable
fun GuidanceExtrasMenu(state: GuidanceState, parking: ParkingSearch, onSearch: () -> Unit, onParking: () -> Unit) {
    val t = rememberTranslate()
    val route = state.route ?: return
    if (canReroute(travelModeAt(route, state.progress?.puck?.s ?: 0.0))) GuidanceMenuRow("Search", t("guidance.menu.searchAlongRoute"), onSearch)
    val destination = rideParkingDestination(state)?.takeIf { nearRideEnd(state) } ?: return
    if (!parking.available(destination)) return
    GuidanceMenuRow(if (destination.vehicle == ParkedVehicle.Bike) "Bike" else "SquareParking", t("guidance.menu.parking"), onParking)
}

/** Parking offered under the banner near the end of the ride, unless [hidden] by another offer or the open panel. */
@Composable
fun ParkingOfferSlot(extras: GuidanceExtras, state: GuidanceState, hidden: Boolean, onFind: () -> Unit) {
    if (hidden || !extras.parking.offered(state)) return
    val destination = rideParkingDestination(state) ?: return
    ParkingOfferCard(destination, onFind = onFind, onDismiss = { extras.parking.dismiss(destination) })
}
