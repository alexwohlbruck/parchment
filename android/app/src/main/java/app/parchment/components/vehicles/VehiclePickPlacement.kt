package app.parchment.components.vehicles

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.placement.PlacementButton
import app.parchment.components.map.placement.PlacementCrosshair
import app.parchment.components.map.placement.placementAim
import app.parchment.components.map.placement.rememberAimable
import app.parchment.components.ui.errorMessage
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.types.Coordinates
import kotlinx.coroutines.launch

// Touch sets a vehicle's location as the map tools place points: aim with the crosshair, then Set location.

/** Saves [point] as the picked vehicle's location; a failure keeps the pick open and says why. */
@Composable
internal fun rememberPickSaver(): (Coordinates) -> Unit {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { point ->
        scope.launch {
            try {
                container.vehiclesStore.picked(point)
            } catch (e: Exception) {
                container.historyStore.error(errorMessage(e, context.resources))
            }
        }
    }
}

@Composable
private fun rememberPlacing(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float): Boolean {
    val pick by LocalAppContainer.current.vehiclesStore.pick.collectAsStateWithLifecycle()
    return pick != null && canvas.placement == PlacementMode.Crosshair && rememberAimable(visibleTop, visibleBottom, containerHeight)
}

/** The crosshair over the map, under the sheets, while touch picks a vehicle's location. */
@Composable
fun VehiclePickCrosshair(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float) {
    if (rememberPlacing(canvas, visibleTop, visibleBottom, containerHeight)) PlacementCrosshair { canvas.cameraMoves; canvas.placementAim(visibleTop(), visibleBottom()) }
}

/** Set location, above the sheets, while touch picks a vehicle's location. */
@Composable
fun BoxScope.VehiclePickPlaceButton(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float) {
    val t = rememberTranslate()
    val save = rememberPickSaver()
    PlacementButton(rememberPlacing(canvas, visibleTop, visibleBottom, containerHeight), t("lookout.trackers.setLocation"), R.drawable.ic_location_on, visibleBottom, containerHeight) {
        val at = canvas.placementAim(visibleTop(), visibleBottom()) ?: return@PlacementButton
        canvas.coordinatesAt(at.x, at.y)?.let(save)
    }
}
