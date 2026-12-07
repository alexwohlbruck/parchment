package app.parchment.components.map.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.map.CompassVisibility
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.MapCanvasState
import kotlinx.coroutines.delay

/** The needle's north half: a data colour, the red every compass uses, which the error role turns pink in dark. */
val COMPASS_NORTH = Color(0xFFE53935)

/** How long the compass stays after the map comes back to north and flat, as the web's `CONTROL_HIDE_DELAY`. */
private const val HIDE_DELAY_MS = 1_500L

/**
 * The web's `CompassControl` in Google Maps' form: a two-tone needle, red to the north, turned with the map and laid back
 * with its pitch, shown as the compass setting says. A tap faces north and flattens it.
 */
@Composable
fun CompassControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val settings by LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle()
    val tilted = state.isRotatedOrPitched
    var lingering by remember { mutableStateOf(false) }
    LaunchedEffect(tilted) {
        if (tilted) lingering = true
        else {
            delay(HIDE_DELAY_MS)
            lingering = false
        }
    }
    AnimatedVisibility(
        visible = when (settings.compassVisibility) {
            CompassVisibility.Always -> true
            CompassVisibility.Never -> false
            CompassVisibility.WhileRotating -> tilted || lingering
        },
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier,
    ) {
        val label = stringResource(R.string.map__controls__resetNorth)
        MapControlButton(onClick = state::resetNorth, modifier = Modifier.semantics { contentDescription = label }, shape = CircleShape) {
            Box(
                Modifier.size(30.dp).graphicsLayer {
                    rotationX = state.pitch
                    cameraDistance = 12 * density
                },
            ) {
                CompassNeedle(
                    north = COMPASS_NORTH,
                    south = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.matchParentSize().graphicsLayer { rotationZ = -state.bearing },
                )
            }
        }
    }
}

/** A diamond split across its middle: [north] above, [south] below. */
@Composable
fun CompassNeedle(north: Color, south: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2
        val halfWidth = size.width * 0.21f
        val tip = size.height * 0.04f
        val mid = size.height / 2
        fun half(end: Float) = Path().apply {
            moveTo(cx, end)
            lineTo(cx + halfWidth, mid)
            lineTo(cx - halfWidth, mid)
            close()
        }
        drawPath(half(tip), north)
        drawPath(half(size.height - tip), south)
    }
}
