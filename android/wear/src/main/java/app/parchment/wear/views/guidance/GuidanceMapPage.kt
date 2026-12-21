package app.parchment.wear.views.guidance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.guidance.CameraMode
import app.parchment.wear.components.map.GuidanceMap
import app.parchment.wear.lib.guidance.localCamera
import app.parchment.wear.lib.guidance.mirroredCamera
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.stores.ImageStore
import app.parchment.wear.stores.guidance.WatchGuidanceSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The map page's camera: the watch's own trip from its engine's dot, the phone's from the watch's fix and compass,
 * which it reads only while the page shows.
 */
@Composable
fun GuidanceMapPage(
    route: List<List<Double>>,
    local: WatchGuidanceSession.Local?,
    travelMode: String,
    fixes: () -> Flow<MapFix>,
    mode: CameraMode,
    setMode: (CameraMode) -> Unit,
    style: String?,
    images: ImageStore,
    metric: Boolean,
) {
    val height = LocalConfiguration.current.screenHeightDp.toDouble()
    val nav = local?.nav
    val puck = local?.puck
    val mirrored = nav == null
    val fix by remember(mirrored) { if (mirrored) fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
    val guide = when {
        nav != null && puck != null -> localCamera(nav, puck, mode, height)
        mirrored -> fix?.let { mirroredCamera(it.lat, it.lng, it.headingDeg?.toDouble(), travelMode, mode, height) }
        else -> null
    }
    GuidanceMap(route, guide, mode, setMode, style, images, metric)
}
