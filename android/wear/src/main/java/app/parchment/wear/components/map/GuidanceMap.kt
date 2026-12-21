package app.parchment.wear.components.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Route
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.fitCamera
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.lib.guidance.GuideCamera
import app.parchment.wear.lib.guidance.routeAhead
import app.parchment.wear.stores.ImageStore

/**
 * Guidance's map page (31c page 3): the route with the dot, the view following heading up or north up and looking
 * ahead; Overview shows the rest of the route until it's tapped again.
 */
@Composable
fun GuidanceMap(
    route: List<List<Double>>,
    guide: GuideCamera?,
    mode: CameraMode,
    setMode: (CameraMode) -> Unit,
    style: String?,
    images: ImageStore,
    metric: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = remember { MapCameraState(WorldCamera(0.5, 0.5, UNPLACED_ZOOM), following = true) }
    val content = remember(route) { MapContent(route = route, follow = true) }
    var overview by rememberSaveable { mutableStateOf(false) }
    val padding = with(LocalDensity.current) { OVERVIEW_PADDING.toPx().toDouble() }
    LaunchedEffect(overview, state.viewport) {
        state.following = !overview
        if (!overview) return@LaunchedEffect
        val viewport = state.viewport ?: return@LaunchedEffect
        val ahead = routeAhead(route, guide?.let { Coordinates(it.lat, it.lng) }).map { Coordinates(it[1], it[0]) }
        fitCamera(ahead, viewport, padding, maxZoom = MapContent.FOCUS_ZOOM)?.let { state.moveTo(it, MapCameraState.ZOOM_MS) }
    }
    Box(modifier.fillMaxSize()) {
        MapCanvas(state, content, style, fix = null, images, metric, Modifier.fillMaxSize(), interactive = false, guide = guide.takeUnless { overview })
        FilledTonalIconButton(
            onClick = { setMode(if (mode == CameraMode.HeadingUp) CameraMode.NorthUp else CameraMode.HeadingUp) },
            enabled = !overview,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
        ) {
            val headingUp = mode == CameraMode.HeadingUp
            Icon(
                if (headingUp) Icons.Filled.Navigation else Icons.Filled.Explore,
                stringResource(if (headingUp) R.string.guidance__camera__modes__heading_up else R.string.guidance__camera__modes__north_up),
            )
        }
        FilledTonalIconButton(onClick = { overview = !overview }, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
            Icon(
                if (overview) Icons.Filled.Navigation else Icons.Filled.Route,
                stringResource(if (overview) R.string.guidance__camera__resume else R.string.guidance__camera__overview),
            )
        }
        MapCreditsButton(state.credits)
    }
}

private val OVERVIEW_PADDING = 36.dp
