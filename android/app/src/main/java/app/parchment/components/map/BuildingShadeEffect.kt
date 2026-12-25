package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.look.SUN_TICK_MS
import app.parchment.lib.map.ShadowMode
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The 3D buildings' shading after every style load, with the sun recomputed when the camera rests and every minute. [now] is the clock, which a debug launch can fix. */
@Composable
internal fun BuildingShadeEffect(state: MapCanvasState, buildings3d: Boolean, shadows: ShadowMode, now: () -> Long) {
    val screenScale = LocalDensity.current.density.toDouble()
    val overrides by LocalAppContainer.current.shadeTuner.overrides.collectAsStateWithLifecycle()
    LaunchedEffect(state.loadedStyle, buildings3d, shadows, screenScale, overrides) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val refresh = state.look?.shade(loaded, buildings3d, shadows, screenScale, overrides, now) ?: return@LaunchedEffect
        coroutineScope {
            launch {
                while (true) {
                    delay(SUN_TICK_MS)
                    refresh()
                }
            }
            snapshotFlow { state.isMoving }.filter { !it }.collect { refresh() }
        }
    }
}
