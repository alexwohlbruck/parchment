package app.parchment.wear.views.map

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.parchment.lib.map.MapCamera
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.components.map.MapCameraState
import app.parchment.wear.components.map.MapCanvas
import app.parchment.wear.components.map.MapContent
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
    open: (MapPin) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(locationGranted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = locationGranted() }
    LaunchedEffect(Unit) { if (!granted) ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    val fix by remember(granted) { if (granted) fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
    val state = remember {
        val start = lastKnown?.takeIf { content.follow }?.let { MapCamera.centredOn(it.lat, it.lng, MapContent.FOCUS_ZOOM) }
        MapCameraState(start ?: MapCamera(0.5, 0.5, UNPLACED_ZOOM), following = content.follow)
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
            )
            FilledTonalIconButton(
                onClick = {
                    state.following = true
                    fix?.let { here ->
                        val zoom = if (state.camera.zoom < RECENTRE_BELOW) MapContent.FOCUS_ZOOM else state.camera.zoom
                        scope.launch { state.animateTo(MapCamera.centredOn(here.lat, here.lng, zoom)) }
                    }
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            ) {
                Icon(if (state.following) Icons.Filled.MyLocation else Icons.Filled.LocationSearching, stringResource(R.string.watch__map__recentre))
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                manifest?.attribution?.takeIf { it.isNotEmpty() }?.let { credit ->
                    Text(
                        credit,
                        Modifier.padding(bottom = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = CREDIT_SIZE),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                EdgeButton(onClick = { pin?.let(open) ?: search() }, buttonSize = EdgeButtonSize.Small) {
                    Text(pin?.name ?: stringResource(R.string.general__search), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private const val RECENTRE_BELOW = 13.0
private val CREDIT_SIZE = 8.sp

