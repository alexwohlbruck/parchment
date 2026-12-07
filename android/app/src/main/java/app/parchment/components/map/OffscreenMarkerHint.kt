package app.parchment.components.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.map.camera.Rect
import app.parchment.lib.mapmarker.EdgeHint
import app.parchment.lib.mapmarker.Point
import app.parchment.lib.mapmarker.edgeHint
import kotlin.math.roundToInt

private val EDGE_INSET = 36.dp
private val SIZE = 44.dp

/** The selected pin's colour, MapLibre's default marker in `SELECTED_MARKER_COLOR`. */
private val PIN_COLOR = Color(0xFF2563EB)

/**
 * The web's `OffscreenMarkerHint`: while the open place's pin is outside the map left visible above the sheet,
 * a pin-coloured button on that area's edge points at it. Tapping re-frames the place.
 */
@Composable
fun OffscreenMarkerHint(state: MapCanvasState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val hint by remember(state) {
        derivedStateOf {
            state.cameraMoves
            val center = state.selection?.center ?: return@derivedStateOf null
            val (width, height) = state.size ?: return@derivedStateOf null
            val (x, y) = state.screenLocation(center) ?: return@derivedStateOf null
            val area = Rect(0.0, 0.0, width, (height - state.bottomPadding).coerceAtLeast(0.0))
            edgeHint(Point(x.toDouble(), y.toDouble()), area, with(density) { EDGE_INSET.toPx().toDouble() })
        }
    }
    var last by remember { mutableStateOf<EdgeHint?>(null) }
    hint?.let { last = it }
    val label = stringResource(R.string.map__returnToPlace)
    AnimatedVisibility(hint != null, modifier, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
        val shown = hint ?: last ?: return@AnimatedVisibility
        val half = with(density) { (SIZE / 2).roundToPx() }
        Box(
            Modifier
                .offset { IntOffset(shown.x.roundToInt() - half, shown.y.roundToInt() - half) }
                .size(SIZE)
                .semantics { contentDescription = label },
        ) {
            // The arrowhead, on the rim facing the pin.
            Box(Modifier.size(SIZE).graphicsLayer { rotationZ = Math.toDegrees(shown.angle).toFloat() }) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 4.dp)
                        .size(12.dp)
                        .rotate(45f)
                        .shadow(4.dp, RoundedCornerShape(2.dp))
                        .background(Color.White, RoundedCornerShape(2.dp)),
                )
            }
            Box(
                Modifier
                    .size(SIZE)
                    .shadow(4.dp, CircleShape)
                    .background(PIN_COLOR, CircleShape)
                    .border(3.dp, Color.White, CircleShape)
                    .clickable(role = Role.Button) { state.returnToSelection?.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                LucideIcon("MapPin", 20.dp, tint = Color.White)
            }
        }
    }
}
