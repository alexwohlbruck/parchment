package app.parchment.components.map

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.placement.PlacementButton
import app.parchment.components.map.placement.PlacementCrosshair
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.lib.map.interaction.crosshairPoint

// Touch places the route builder's points as the map tools do: aim with the crosshair, then Add point.

/** Touch is placing and the sheets leave enough map to aim at, unlike a sheet at full height. */
@Composable
private fun rememberPlacing(visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float): Boolean {
    val state by LocalAppContainer.current.routeBuilderStore.state.collectAsStateWithLifecycle()
    val roomy by remember(containerHeight) { derivedStateOf { visibleBottom() - visibleTop() >= containerHeight / 4 } }
    return state.active && state.placement == PlacementMode.Crosshair && roomy
}

private fun aim(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float): Offset? {
    val (width, _) = canvas.size ?: return null
    val (x, y) = crosshairPoint(width.toFloat(), visibleTop(), visibleBottom())
    return Offset(x, y)
}

/** The crosshair over the map, under the sheets, while touch is placing. */
@Composable
fun RouteBuilderCrosshair(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float) {
    if (rememberPlacing(visibleTop, visibleBottom, containerHeight)) PlacementCrosshair { canvas.cameraMoves; aim(canvas, visibleTop, visibleBottom) }
}

/** Add point, above the sheets, while touch is placing. */
@Composable
fun BoxScope.RouteBuilderPlaceButton(canvas: MapCanvasState, visibleTop: () -> Float, visibleBottom: () -> Float, containerHeight: Float) {
    val store = LocalAppContainer.current.routeBuilderStore
    val t = rememberTranslate()
    PlacementButton(rememberPlacing(visibleTop, visibleBottom, containerHeight), t("measure.addPoint"), R.drawable.ic_add, visibleBottom, containerHeight) {
        val at = aim(canvas, visibleTop, visibleBottom) ?: return@PlacementButton
        canvas.coordinatesAt(at.x, at.y)?.let(store::add)
    }
}
