package app.parchment.components.map.accessibility

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import app.parchment.components.ui.focusOutline
import app.parchment.lib.map.MapKeyMove
import app.parchment.lib.map.mapKeyMove
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.controls.rememberLocate
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.map.accessibility.MapFeatureKind
import app.parchment.lib.map.accessibility.MapFeatureSpot
import app.parchment.lib.map.accessibility.VisibleArea
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.parchment.lib.map.accessibility.featureLabel
import app.parchment.lib.map.accessibility.orderMapFeatures
import app.parchment.lib.search.getSearchResultName
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.types.TransitVehiclePosition
import java.time.Instant
import kotlin.math.roundToInt

private val TARGET = 48.dp

/** One feature a screen reader reaches: its name, what a double tap does, and its custom actions. */
private class MapFeature(val label: String, val selected: Boolean = false, val onActivate: (() -> Unit)?, val actions: List<CustomAccessibilityAction> = emptyList())

/**
 * The map's features as accessible elements, which the GL canvas can't expose: invisible 48 dp targets at each
 * selected place, trip stop, search result, saved place and vehicle, read after the sheets and grouped by kind so
 * TalkBack's container navigation walks each group. Rebuilt when the camera comes to rest.
 */
@Composable
fun MapAccessibilityLayer(state: MapCanvasState, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val layoutDirection = LocalLayoutDirection.current
    val navigator = LocalAppNavigator.current
    val directions = LocalAppContainer.current.directionsStore
    val directionsLabel = stringResource(R.string.directions__directionsHere)
    val from = stringResource(R.string.directions__from)
    val to = stringResource(R.string.directions__to)
    val groupTitles = mapOf(
        MapFeatureKind.Stop to stringResource(R.string.map__features__stops),
        MapFeatureKind.Result to stringResource(R.string.search__results__title),
        MapFeatureKind.Saved to stringResource(R.string.map__features__saved),
        MapFeatureKind.Vehicle to stringResource(R.string.map__features__vehicles),
    )
    val idles = state.cameraIdles
    val selection = state.selection
    val stops = state.directions?.stops
    val results = state.searchResults
    val vehicles = state.transitVehicles
    val inset = with(LocalDensity.current) { (TARGET / 2).toPx() }
    val spots = remember(idles, selection, stops, results, vehicles, t, state.startPadding, state.bottomPadding) {
        val (width, height) = state.size ?: return@remember emptyList()
        fun spot(kind: MapFeatureKind, at: Coordinates?, feature: () -> MapFeature) = at?.let { Triple(kind, it, feature) }
        val candidates = buildList {
            selection?.let { s -> spot(MapFeatureKind.Selected, s.center) { MapFeature(s.label.orEmpty(), selected = true, onActivate = state.returnToSelection) }?.let(::add) }
            stops?.forEachIndexed { i, mark ->
                val role = when (i) { 0 -> from; stops.lastIndex -> to; else -> null }
                spot(MapFeatureKind.Stop, mark.point) { MapFeature(featureLabel(mark.place?.let(::getSearchResultName) ?: mark.label, role), onActivate = null) }?.let(::add)
            }
            results?.forEach { place ->
                val center = place.geometry?.value?.center
                spot(MapFeatureKind.Result, center) {
                    MapFeature(
                        featureLabel(getSearchResultName(place), place.placeType?.value),
                        onActivate = { state.onSearchResultTap?.invoke(place.id) },
                        actions = listOfNotNull(center?.let {
                            CustomAccessibilityAction(directionsLabel) {
                                directions.directionsTo(place, it)
                                navigator.navigate(Route.Directions(directions.query()))
                                true
                            }
                        }),
                    )
                }?.let(::add)
            }
            state.savedPlaceLookup.values.forEach { bookmark ->
                spot(MapFeatureKind.Saved, Coordinates(bookmark.lat, bookmark.lng)) {
                    MapFeature(featureLabel(bookmark.name, bookmark.address), onActivate = { state.onSavedPlaceTap?.invoke(bookmark) })
                }?.let(::add)
            }
            vehicles?.vehicles?.forEach { vehicle ->
                spot(MapFeatureKind.Vehicle, vehicle.position) {
                    MapFeature(vehicleLabel(vehicle, t), selected = vehicle.vehicleId == vehicles.selected, onActivate = vehicles.onTap?.let { tap -> { tap(vehicle.vehicleId) } })
                }?.let(::add)
            }
        }
        val spotted = candidates.zip(state.screenLocations(candidates.map { it.second })) { (kind, _, feature), at ->
            at?.let { (x, y) -> MapFeatureSpot(kind, x, y, feature) }
        }.filterNotNull()
        // Whole targets only, clear of the sheets and the side panel.
        val start = state.startPadding.toFloat()
        val rtl = layoutDirection == LayoutDirection.Rtl
        val area = VisibleArea(
            left = (if (rtl) 0f else start) + inset,
            top = inset,
            right = width.toFloat() - (if (rtl) start else 0f) - inset,
            bottom = height.toFloat() - state.bottomPadding - inset,
        )
        orderMapFeatures(spotted, area)
    }
    val half = with(LocalDensity.current) { (TARGET / 2).roundToPx() }
    // After the sheets and panel, so reading order runs search, content, then the map.
    Box(modifier.fillMaxSize().semantics { isTraversalGroup = true; traversalIndex = 1f }) {
        spots.groupBy { it.kind }.forEach { (kind, group) ->
            Box(
                Modifier.fillMaxSize().semantics {
                    isTraversalGroup = true
                    groupTitles[kind]?.let { paneTitle = it }
                },
            ) {
                group.forEach { spot ->
                    val feature = spot.item()
                    Box(
                        Modifier
                            .offset { IntOffset(spot.x.roundToInt() - half, spot.y.roundToInt() - half) }
                            .size(TARGET)
                            .semantics {
                                contentDescription = feature.label
                                role = Role.Button
                                if (feature.selected) selected = true
                                feature.onActivate?.let { activate -> onClick { activate(); true } }
                                if (feature.actions.isNotEmpty()) customActions = feature.actions
                            },
                    )
                }
            }
        }
    }
}

/**
 * The map element itself: named, zoomed one level and panned a third of the view at a time by custom actions and by
 * TalkBack's scroll gestures, faced north when it's turned, and centred on the user.
 */
@Composable
fun rememberMapSemantics(state: MapCanvasState): Modifier {
    val title = stringResource(R.string.map__title)
    val labels = listOf(
        R.string.map__controls__zoomIn, R.string.map__controls__zoomOut, R.string.map__controls__panNorth, R.string.map__controls__panSouth,
        R.string.map__controls__panEast, R.string.map__controls__panWest, R.string.map__controls__resetNorth, R.string.map__controls__locate,
    ).map { stringResource(it) }
    val locate = rememberLocate(state)
    val extra = state.accessibilityActions
    val rotated = state.isRotatedOrPitched
    val actions = remember(labels, extra, rotated, locate) {
        fun action(label: String, run: () -> Unit) = CustomAccessibilityAction(label) { run(); true }
        listOfNotNull(
            action(labels[0]) { state.zoomBy(1.0) },
            action(labels[1]) { state.zoomBy(-1.0) },
            action(labels[2]) { state.panBy(0f, -PAN_STEP) },
            action(labels[3]) { state.panBy(0f, PAN_STEP) },
            action(labels[4]) { state.panBy(PAN_STEP, 0f) },
            action(labels[5]) { state.panBy(-PAN_STEP, 0f) },
            if (rotated) action(labels[6], state::resetNorth) else null,
            action(labels[7], locate),
        ) + extra
    }
    return Modifier
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (val move = mapKeyMove(event.nativeKeyEvent.keyCode, event.isShiftPressed, event.isCtrlPressed || event.isMetaPressed, event.isAltPressed)) {
                is MapKeyMove.Pan -> state.panBy(move.dx, move.dy)
                is MapKeyMove.Rotate -> state.rotateBy(move.degrees)
                is MapKeyMove.Tilt -> state.tiltBy(move.degrees)
                null -> return@onKeyEvent false
            }
            true
        }
        .focusOutline(RectangleShape, gap = (-4).dp)
        .focusable()
        .semantics {
        contentDescription = title
        customActions = actions
        scrollBy { x, y ->
            val (width, height) = state.size ?: return@scrollBy false
            state.panBy((x / width).toFloat(), (y / height).toFloat())
            true
        }
    }
}

private const val PAN_STEP = 1f / 3

internal fun vehicleLabel(vehicle: TransitVehiclePosition, t: Translate, now: Instant = Instant.now()): String {
    val mode = t.plural("place.transit.vehicleType.${getRouteTypeKey(vehicle.routeType?.let(RouteTypeValue::Gtfs))}", 1)
    val name = listOfNotNull(vehicle.routeShortName?.ifEmpty { null }, mode).joinToString(" · ")
    val updated = parseIsoMillis(vehicle.timestamp)?.let { t("place.transit.updatedAgo", mapOf("ago" to formatTimeAgo(Instant.ofEpochMilli(it), t, now))) }
    return listOfNotNull(name, updated).joinToString(", ")
}
