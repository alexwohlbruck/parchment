package app.parchment.wear.views.map

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Row
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.DownloadForOffline
import app.parchment.lib.map.GeoBounds
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.TileId
import app.parchment.lib.map.TilePyramid
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.saveAreaBounds
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.components.map.MapCameraState
import app.parchment.wear.components.map.MapCanvas
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapCreditsButton
import app.parchment.wear.components.map.MapPin
import app.parchment.wear.components.map.UNPLACED_ZOOM
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.services.map.TileLoader
import app.parchment.wear.stores.ImageStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * The full map (31i *The map screen*): the canvas edge to edge under the scaffold's time, Recentre at the end edge,
 * Search or the selected pin's name as the edge button. Only a swipe from the left edge leaves; drags elsewhere pan.
 */
@Composable
fun MapScreen(
    content: MapContent,
    loader: TileLoader,
    fixes: () -> Flow<MapFix>,
    locationGranted: () -> Boolean,
    lastKnown: Coordinates?,
    images: ImageStore,
    metric: Boolean,
    swipeState: SwipeToDismissBoxState,
    search: () -> Unit,
    offline: Boolean = false,
    saved: (GeoBounds) -> Boolean = { false },
    saveArea: ((WorldCamera, Viewport) -> Unit)? = null,
    openOptions: (() -> Unit)? = null,
    /** Touch and hold marks where you stand (31n); the new pin's id. */
    markHere: ((MapFix) -> String)? = null,
    /** On the Outdoors map: *Elevation 214 m* for TalkBack, and the height alone to show. */
    elevation: Pair<String, String>? = null,
    open: (MapPin) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(locationGranted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = locationGranted() }
    LaunchedEffect(Unit) { if (!granted) ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    val fix by remember(granted) { if (granted) fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
    val state = remember {
        val start = lastKnown?.takeIf { content.follow }?.let { WorldCamera.centredOn(it.lat, it.lng, MapContent.FOCUS_ZOOM) }
        MapCameraState(start ?: WorldCamera(0.5, 0.5, UNPLACED_ZOOM), following = content.follow)
    }
    var selected by remember { mutableStateOf(content.focus) }
    val pin = content.pins.firstOrNull { it.id == selected }
    val manifest by loader.manifest.collectAsState()
    ScreenScaffold {
        Box(Modifier.fillMaxSize()) {
            MapCanvas(
                state, content, loader, fix, images, metric,
                modifier = Modifier.fillMaxSize().edgeSwipeToDismiss(swipeState),
                selected = selected,
                select = { selected = it },
                offline = offline,
                longPress = markHere?.let { mark ->
                    {
                        fix?.let { here ->
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            selected = mark(here)
                        }
                    }
                },
            )
            val viewport = state.viewport
            val centre = TilePyramid.idealZoom(state.camera.zoom).coerceIn(0, MAX_TILE_ZOOM).let { z ->
                TileId(z, (state.camera.x * (1 shl z)).toInt(), (state.camera.y * (1 shl z)).toInt())
            }
            val notSaved = offline && !loader.offlineCovers(centre)
            if (saveArea != null && viewport != null) {
                val already = saved(saveAreaBounds(state.camera, viewport, marginM = 0.0))
                FilledTonalIconButton(
                    onClick = { saveArea(state.camera, viewport) },
                    enabled = !already,
                    modifier = Modifier.align(Alignment.CenterStart).then(
                        if (openOptions != null) Modifier.padding(start = STACKED_INSET).offset(y = -(IconButtonDefaults.DefaultButtonSize + 4.dp))
                        else Modifier.padding(start = 8.dp),
                    ),
                ) {
                    Icon(
                        if (already) Icons.Filled.DownloadDone else Icons.Filled.DownloadForOffline,
                        stringResource(if (already) R.string.watch__offline__saved else R.string.watch__offline__saveArea),
                    )
                }
            }
            openOptions?.let { options ->
                FilledTonalIconButton(onClick = options, modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp)) {
                    Icon(Icons.Filled.Layers, stringResource(R.string.watch__map__options))
                }
            }
            FilledTonalIconButton(
                onClick = {
                    state.following = true
                    fix?.let { here ->
                        val zoom = if (state.camera.zoom < RECENTRE_BELOW) MapContent.FOCUS_ZOOM else state.camera.zoom
                        scope.launch { state.animateTo(WorldCamera.centredOn(here.lat, here.lng, zoom)) }
                    }
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            ) {
                Icon(if (state.following) Icons.Filled.MyLocation else Icons.Filled.LocationSearching, stringResource(R.string.watch__map__recentre))
            }
            if (!notSaved) MapCreditsButton(manifest?.creditLines.orEmpty())
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                if (notSaved) {
                    Text(
                        stringResource(R.string.watch__map__offlineArea),
                        Modifier.widthIn(max = LocalConfiguration.current.screenWidthDp.dp - SIDE_BUTTONS_WIDTH * 2),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
                if (pin == null) elevation?.let { (spoken, height) ->
                    Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Terrain, null, Modifier.size(14.dp))
                        Text(height, Modifier.padding(start = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                EdgeButton(onClick = { pin?.let(open) ?: search() }, buttonSize = EdgeButtonSize.Small) {
                    Text(pin?.name ?: stringResource(R.string.general__search), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private const val RECENTRE_BELOW = 13.0
private const val MAX_TILE_ZOOM = 18
/** A side button with its edge margin and 4 dp of air. */
private val SIDE_BUTTONS_WIDTH = 8.dp + IconButtonDefaults.DefaultButtonSize + 4.dp
/** The face narrows above the middle, so the upper of two stacked buttons sits further in. */
private val STACKED_INSET = 24.dp

