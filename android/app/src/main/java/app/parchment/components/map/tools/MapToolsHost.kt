package app.parchment.components.map.tools

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.router.LocalLaunchOptions
import kotlinx.coroutines.flow.first
import app.parchment.components.map.MapCanvasState
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.lib.map.interaction.placementModeFor
import app.parchment.lib.measure.CrosshairActionKind
import app.parchment.lib.measure.MeasureClick
import app.parchment.lib.measure.ScreenPoint
import app.parchment.lib.measure.TOUCH_THRESHOLDS
import app.parchment.lib.measure.isClosedPath
import app.parchment.lib.measure.measureCrosshairAction
import app.parchment.lib.measure.moveMeasurePoint
import app.parchment.lib.measure.scaled
import app.parchment.stores.map.MapTool
import app.parchment.stores.map.MapToolsState
import app.parchment.types.Coordinates
import kotlin.math.roundToInt

/**
 * The open tool's screen state: the drags in progress (drawn on the overlay until they're dropped), the tool's
 * sheet, and the part of the map the crosshair centres on.
 */
@Stable
class MapToolsUi(val controller: MapToolController, val sheet: BottomSheetState, private val canvas: MapCanvasState) {
    var measureDrag by mutableStateOf<Pair<Int, Coordinates>?>(null)
    var centerDrag by mutableStateOf<Coordinates?>(null)
    var edgeDrag by mutableStateOf<Coordinates?>(null)
    var originDrag by mutableStateOf<Coordinates?>(null)

    /** The top and bottom of the map left visible between the top bar and the sheets, in view pixels. */
    var visibleTop: () -> Float = { 0f }
    var visibleBottom: () -> Float = { 0f }

    /** The centre of the visible map and the coordinate under it. */
    fun crosshair(): MeasureClick? {
        val (width, _) = canvas.size ?: return null
        val x = (width / 2).toFloat()
        val y = (visibleTop() + visibleBottom()) / 2
        val at = canvas.coordinatesAt(x, y) ?: return null
        return MeasureClick(at, ScreenPoint(x.toDouble(), y.toDouble()))
    }

    val dragging get() = measureDrag != null || centerDrag != null || edgeDrag != null

    /** The measurement as it stands, with a dot mid-drag where the finger is. */
    fun livePoints(state: MapToolsState) = measureDrag?.let { (i, at) -> moveMeasurePoint(state.measurePoints, i, at) } ?: state.measurePoints

    /** The radius while the edge is dragged; null otherwise. */
    fun liveRadius(state: MapToolsState): Double? {
        val center = state.radius.center ?: return null
        val edge = edgeDrag ?: return null
        return haversineMeters(center.lat, center.lng, edge.lat, edge.lng)
    }
}

@Composable
fun rememberMapToolsUi(canvas: MapCanvasState): MapToolsUi {
    val container = LocalAppContainer.current
    val view = LocalView.current
    val sheet = rememberBottomSheetState(SheetDetent.Hidden)
    return remember(canvas) {
        MapToolsUi(MapToolController(container.mapToolsStore, container.isochroneStore, canvas) { view }, sheet, canvas)
    }
}

/** Whether the open tool shows the crosshair and its placing button. */
fun MapToolsState.crosshairShown() = active != MapTool.None && placement == PlacementMode.Crosshair &&
    !(active == MapTool.Radius && radius.confirmed)

/**
 * The circle's radius while the crosshair stands in for the web's pointer: the distance from the centre to the
 * crosshair, live as the map moves. Null once confirmed, or when there's no centre.
 */
@Composable
internal fun rememberRadiusPreview(ui: MapToolsUi, canvas: MapCanvasState, state: MapToolsState): Double? {
    val preview by remember(ui, canvas, state) {
        derivedStateOf {
            val center = state.radius.center
            if (state.active != MapTool.Radius || state.placement != PlacementMode.Crosshair || state.radius.confirmed || center == null) {
                null
            } else {
                canvas.cameraMoves
                ui.crosshair()?.at?.let { haversineMeters(center.lat, center.lng, it.lat, it.lng) }
            }
        }
    }
    return preview
}

/**
 * The open tool's sheet, its placing button, its claim on map taps, and its layers. Hidden routes (guidance) leave
 * it out of the composition with its state kept, which takes its layers down until they come back.
 */
@Composable
fun MapToolsHost(canvas: MapCanvasState, ui: MapToolsUi, containerHeight: Float) {
    val container = LocalAppContainer.current
    val tools = container.mapToolsStore
    val state by tools.state.collectAsStateWithLifecycle()
    val iso by container.isochroneStore.state.collectAsStateWithLifecycle()
    val active = state.active != MapTool.None
    val accent = MaterialTheme.colorScheme.primary

    val placement by rememberUpdatedState(state.placement)
    DisposableEffect(canvas, active) {
        if (active) {
            canvas.onToolTap = { at, screen -> ui.controller.tap(MeasureClick(at, ScreenPoint(screen.x.toDouble(), screen.y.toDouble()))) }
            canvas.onGestureStart = { byMouse ->
                val next = placementModeFor(byMouse)
                if (next != placement) tools.setPlacement(next)
            }
        }
        onDispose {
            canvas.onToolTap = null
            canvas.onGestureStart = null
        }
    }

    val drawing = if (!active) null else ToolDrawing(
        measure = if (ui.measureDrag != null || state.active != MapTool.Measure) emptyList() else state.measurePoints,
        radius = state.radius.takeIf { state.active == MapTool.Radius && it.confirmed && !ui.dragging },
        bands = if (state.active == MapTool.Isochrone) iso.bands else emptyList(),
    )
    MapToolLayersEffect(canvas, drawing, accent)

    MapToolSheet(ui, state, iso, canvas, containerHeight)

    val preview = LocalLaunchOptions.current.mapTool
    if (preview != null) LaunchedEffect(Unit) {
        snapshotFlow { canvas.isStyleLoaded }.first { it }
        val tool = MapTool.entries.find { it.name.equals(preview.tool, ignoreCase = true) } ?: return@LaunchedEffect
        tools.setActiveTool(tool, if (preview.pointer) PlacementMode.Tap else PlacementMode.Crosshair)
        preview.points.forEach { point ->
            val (x, y) = canvas.screenLocation(point) ?: return@forEach
            ui.controller.tap(MeasureClick(point, ScreenPoint(x.toDouble(), y.toDouble())))
        }
    }
}

/** The placing button at the bottom end of the visible map, Google Maps' Add point. */
@Composable
fun BoxScope.MapToolPlaceButton(ui: MapToolsUi, canvas: MapCanvasState, containerHeight: Float) {
    val container = LocalAppContainer.current
    val state by container.mapToolsStore.state.collectAsStateWithLifecycle()
    val shown = state.crosshairShown()
    val label = placeLabel(state)
    val enabled by remember(ui, canvas, state) {
        derivedStateOf {
            if (state.active != MapTool.Measure || !isClosedPath(state.measurePoints)) return@derivedStateOf true
            canvas.cameraMoves
            val target = ui.crosshair() ?: return@derivedStateOf false
            measureCrosshairAction(state.measurePoints, target, ui.controller::project, TOUCH_THRESHOLDS.scaled(canvas.density)).kind != CrosshairActionKind.None
        }
    }
    AnimatedVisibility(
        visible = shown,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .offset { IntOffset(0, (ui.visibleBottom() - containerHeight).roundToInt()) }
            .padding(end = 16.dp, bottom = 16.dp),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        ExtendedFloatingActionButton(
            onClick = { if (enabled) ui.crosshair()?.let(ui.controller::placeAt) },
            icon = { Icon(painterResource(if (state.active == MapTool.Measure) R.drawable.ic_add else R.drawable.ic_my_location), contentDescription = null) },
            text = { Text(label) },
            modifier = Modifier.semantics { contentDescription = label },
            containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

@Composable
private fun placeLabel(state: MapToolsState): String = when (state.active) {
    MapTool.Measure -> stringResource(R.string.measure__addPoint)
    MapTool.Radius -> stringResource(if (state.radius.center == null) R.string.radius__setCenter else R.string.radius__setRadius)
    else -> stringResource(R.string.library__routeBuilder__point__startHere)
}

/** Back, the close button or dragging the sheet down closes the tool. */
@Composable
internal fun ToolSheetDismissal(ui: MapToolsUi, active: Boolean) {
    val isActive by rememberUpdatedState(active)
    LaunchedEffect(active) { ui.sheet.animateTo(if (active) SheetDetent.Peek else SheetDetent.Hidden) }
    LaunchedEffect(ui.sheet) {
        var previous = ui.sheet.detent
        snapshotFlow { ui.sheet.detent }.collect { detent ->
            if (detent == SheetDetent.Hidden && previous != SheetDetent.Hidden && isActive) ui.controller.close()
            previous = detent
        }
    }
    PredictiveBackHandler(enabled = active) { events ->
        events.collect { }
        ui.controller.close()
    }
}

