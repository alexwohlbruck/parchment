package app.parchment.wear.components.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.parchment.wear.lib.guidance.GuideCamera
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.stores.ImageStore

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun WatchRessel(
    state: MapCameraState, content: MapContent, fix: MapFix?, images: ImageStore, metric: Boolean, modifier: Modifier,
    interactive: Boolean, selected: String?, select: (String?) -> Unit, longPress: (() -> Unit)?, guide: GuideCamera?,
): Boolean = false
