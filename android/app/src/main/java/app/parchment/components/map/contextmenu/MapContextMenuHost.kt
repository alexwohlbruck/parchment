package app.parchment.components.map.contextmenu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.ContextPin
import app.parchment.components.map.MapCanvasState
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.ui.copyText
import app.parchment.components.ui.openExternally
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.directions.isMultistop
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.map.ContextMenuItem
import app.parchment.lib.map.ContextSpot
import app.parchment.lib.map.CopyValue
import app.parchment.lib.map.ExternalMapService
import app.parchment.lib.map.MapEditor
import app.parchment.lib.map.MeasureMenuRow
import app.parchment.stores.map.MapContextMenu
import app.parchment.stores.map.MapTool
import androidx.compose.runtime.rememberUpdatedState
import app.parchment.lib.map.contextMenuSections
import app.parchment.lib.map.coordinatesLabel
import app.parchment.lib.map.externalMapUrl
import app.parchment.lib.map.mapEditorUrl
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.stores.map.ContextPresentation
import app.parchment.types.Coordinates
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

private const val DEFAULT_ZOOM = 16.0

/** What the menu's items do. Each closes the menu first, which removes the pin. */
internal class ContextMenuActions(
    val open: (Route) -> Unit,
    val directionsFrom: () -> Unit,
    val directionsTo: () -> Unit,
    val addStop: () -> Unit,
    val addNote: () -> Unit,
    val addPlace: () -> Unit,
    val copy: (CopyValue) -> Unit,
    val viewIn: (ExternalMapService) -> Unit,
    val edit: (MapEditor) -> Unit,
    val measure: (MeasureMenuRow) -> Unit,
) {
    fun run(item: ContextMenuItem) = when (item) {
        is ContextMenuItem.OpenPlace -> open(item.route)
        is ContextMenuItem.OpenCoords -> open(item.route)
        ContextMenuItem.DirectionsFrom -> directionsFrom()
        ContextMenuItem.DirectionsTo -> directionsTo()
        ContextMenuItem.AddStop -> addStop()
        ContextMenuItem.AddNote -> addNote()
        else -> Unit
    }
}

/**
 * The map's tap-and-hold menu, while the map's own UI shows: a long press drops a pin and raises the dropped-pin
 * sheet ([sheetState]), a mouse opens a menu at the pointer instead. Leaving the map (guidance, a full-screen page) closes it.
 */
@Composable
fun MapContextMenuHost(canvas: MapCanvasState, sheetState: BottomSheetState, onMeasure: (MeasureMenuRow, MapContextMenu) -> Unit) {
    val container = LocalAppContainer.current
    val store = container.mapContextMenuStore
    val directions = container.directionsStore
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val menu by store.state.collectAsStateWithLifecycle()
    val measuring by remember { container.mapToolsStore.state.map { it.active == MapTool.Measure }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val currentOnMeasure by rememberUpdatedState(onMeasure)
    val multistop by remember { directions.state.map { isMultistop(it.waypoints) }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val dropPin = stringResource(R.string.map__contextMenu__dropPin)

    DisposableEffect(canvas, store) {
        canvas.onContextMenu = { point, screen, pointer ->
            store.open(point, screen.x, screen.y, if (pointer) ContextPresentation.Pointer else ContextPresentation.Sheet)
        }
        canvas.onDismissTap = {
            val open = store.state.value != null
            if (open) store.close()
            open
        }
        onDispose {
            canvas.onContextMenu = null
            canvas.onDismissTap = null
            canvas.accessibilityActions = emptyList()
            canvas.contextPin = null
            store.close()
        }
    }
    LaunchedEffect(dropPin) {
        canvas.accessibilityActions = listOf(
            CustomAccessibilityAction(dropPin) {
                val (point, screen) = canvas.visibleCenter() ?: return@CustomAccessibilityAction false
                store.open(point, screen.x, screen.y, ContextPresentation.Sheet)
                true
            },
        )
    }
    val preview = LocalLaunchOptions.current.contextMenu
    if (preview != null) LaunchedEffect(Unit) {
        snapshotFlow { canvas.isStyleLoaded }.first { it }
        val (x, y) = canvas.screenLocation(preview.point) ?: return@LaunchedEffect
        store.open(preview.point, x, y, if (preview.pointer) ContextPresentation.Pointer else ContextPresentation.Sheet)
    }
    val pinned = menu
    LaunchedEffect(pinned?.id) {
        canvas.contextPin = pinned?.let { ContextPin(it.id, it.spot.point, drop = it.presentation == ContextPresentation.Sheet) }
    }

    val actions = remember(navigator, directions, context, t) {
        val toDirections = {
            val route = Route.Directions(directions.query())
            if (navigator.current is Route.Directions) navigator.replace(route) else navigator.navigate(route)
        }
        fun act(block: (Coordinates) -> Unit) {
            val point = store.state.value?.spot?.point ?: return
            store.close()
            block(point)
        }
        ContextMenuActions(
            open = { route -> act { navigator.navigate(route) } },
            directionsFrom = { act { directions.directionsFrom(it); toDirections() } },
            directionsTo = { act { directions.directionsTo(it); toDirections() } },
            addStop = { act { directions.fillFromMap(it, null); toDirections() } },
            addNote = { act { navigator.navigate(Route.NoteCreate(it.lat, it.lng)) } },
            addPlace = { act { navigator.navigate(Route.QuickEditNew(it.lat, it.lng)) } },
            copy = { value -> act { copyText(context, value.value, t(value.message)) } },
            viewIn = { service ->
                val zoom = canvas.map?.cameraPosition?.zoom ?: DEFAULT_ZOOM
                act { openExternally(context, externalMapUrl(service, it, zoom)) }
            },
            edit = { editor -> act { openInAppBrowser(context, mapEditorUrl(editor, it)) } },
            measure = { row ->
                store.state.value?.let { opened ->
                    store.close()
                    currentOnMeasure(row, opened)
                }
            },
        )
    }

    val sections = pinned?.let { contextMenuSections(it.spot, multistop, measuring) }
    DroppedPinSheet(
        state = sheetState,
        menu = pinned?.takeIf { it.presentation == ContextPresentation.Sheet },
        sections = sections,
        actions = actions,
        onDismiss = store::close,
    )
    PointerMenu(
        menu = pinned?.takeIf { it.presentation == ContextPresentation.Pointer },
        sections = sections,
        actions = actions,
        onDismiss = store::close,
    )
    pinned?.let { PinLabel(canvas, it.spot) }
}

/** The dropped pin as TalkBack finds it on the map: an element over the pin, named as the sheet's title. */
@Composable
private fun PinLabel(canvas: MapCanvasState, spot: ContextSpot) {
    val label = spot.name ?: spot.address ?: coordinatesLabel(spot.point)
    val half = with(LocalDensity.current) { 14.dp.toPx() }
    val height = with(LocalDensity.current) { 41.dp.toPx() }
    Box(
        Modifier
            .offset {
                canvas.cameraMoves
                val (x, y) = canvas.screenLocation(spot.point) ?: (-1000f to -1000f)
                IntOffset((x - half).roundToInt(), (y - height).roundToInt())
            }
            .size(28.dp, 41.dp)
            .semantics { contentDescription = label },
    )
}
