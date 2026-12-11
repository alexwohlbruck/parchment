package app.parchment.components.library.canvas.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.placement.PlacementButton
import app.parchment.components.map.placement.drawPlacementCrosshair
import app.parchment.components.map.placement.placementAim
import app.parchment.components.map.placement.rememberAimable
import app.parchment.lib.canvas.CrosshairAction
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.Coordinates

private val GUIDE = Color(0xFF6B7280)

/**
 * Touch places the armed tool's points as the map tools do: aim with the crosshair, with a guide from the last point,
 * then Add point. A mouse keeps placing where it clicks.
 */
@Composable
fun BoxScope.CanvasPlacement(
    tools: CanvasTools,
    model: CanvasEditorModel,
    map: MapCanvasState,
    visibleTop: () -> Float,
    visibleBottom: () -> Float,
    containerHeight: Float,
) {
    val t = rememberTranslate()
    val aimable = rememberAimable(visibleTop, visibleBottom, containerHeight)
    val action by remember(tools) {
        derivedStateOf {
            map.cameraMoves
            map.placementAim(visibleTop(), visibleBottom())?.let(tools::crosshairAction)
        }
    }
    val placing = aimable && action != null
    if (placing) {
        val ink = MaterialTheme.colorScheme.onSurface
        val halo = MaterialTheme.colorScheme.surface
        Canvas(Modifier.fillMaxSize()) {
            map.cameraMoves
            val aim = map.placementAim(visibleTop(), visibleBottom()) ?: return@Canvas
            val last = model.drawing.positions.lastOrNull()?.takeIf { action == CrosshairAction.AddPoint && model.drawing.tool in GUIDED }
            last?.let { map.screenLocation(Coordinates(it[1], it[0])) }?.let { (x, y) ->
                drawLine(GUIDE, Offset(x, y), aim, 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            }
            drawPlacementCrosshair(aim, ink, halo)
        }
    }
    PlacementButton(
        visible = placing,
        label = t(
            when (action) {
                CrosshairAction.Close -> "library.routeBuilder.closeLoop"
                CrosshairAction.SetCenter -> "radius.setCenter"
                CrosshairAction.SetRadius -> "radius.setRadius"
                CrosshairAction.StartHere -> "library.routeBuilder.point.startHere"
                CrosshairAction.AddPoint, null -> "measure.addPoint"
            },
        ),
        icon = if (action == CrosshairAction.StartHere) R.drawable.ic_my_location else R.drawable.ic_add,
        visibleBottom = visibleBottom,
        containerHeight = containerHeight,
    ) {
        map.placementAim(visibleTop(), visibleBottom())?.let(tools::tapAt)
    }
}

private val GUIDED = setOf("line", "route", "polygon")
