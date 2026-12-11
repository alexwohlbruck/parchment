package app.parchment.components.map.controls

import androidx.compose.ui.semantics.role
import app.parchment.components.shell.LocalScreenLayout
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.ui.focusOutline
import app.parchment.lib.map.CompassVisibility
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.map.MapCanvasState
import kotlinx.coroutines.delay

/** The needle's north half, light and shaded sides: data colours, the red every compass uses. */
private val NORTH_LIGHT = Color(0xFFE53935)
private val NORTH_DARK = Color(0xFFB71C1C)

/** How long the compass stays after the map comes back to north and flat, as the web's `CONTROL_HIDE_DELAY`. */
private const val HIDE_DELAY_MS = 1_500L

private val DISC = 40.dp
private const val NEEDLE_LENGTH = 0.62f
private const val MAX_TILT = 30f

/**
 * The web's `CompassControl` as one of the map controls: Google Maps' needle, red to the north, over a ring of ticks on a
 * `surfaceContainer` disc at the controls' elevation, leaning back with the map's pitch. Shown as the compass setting says;
 * a tap faces north and flattens the map.
 */
@Composable
fun CompassControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val settings by LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle()
    val tilted by remember(state) { derivedStateOf { state.isRotatedOrPitched } }
    var lingering by remember { mutableStateOf(false) }
    LaunchedEffect(tilted) {
        if (tilted) lingering = true
        else {
            delay(HIDE_DELAY_MS)
            lingering = false
        }
    }
    // A narrow window has room for the compass only while the map is turned.
    val narrow = LocalScreenLayout.current.narrow
    AnimatedVisibility(
        visible = when (settings.compassVisibility) {
            CompassVisibility.Always -> !narrow || tilted || lingering
            CompassVisibility.Never -> false
            CompassVisibility.WhileRotating -> tilted || lingering
        },
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier,
    ) {
        HoverTooltip(stringResource(R.string.map__controls__resetNorth)) { CompassDisc(state) }
    }
}

@Composable
private fun CompassDisc(state: MapCanvasState) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.map__controls__resetNorth)
    val lean = { state.pitch.coerceIn(0f, 60f) / 60f }
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .focusOutline(CircleShape, gap = (-2).dp)
            .clip(CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = state::resetNorth)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(DISC).graphicsLayer {
                rotationX = lean() * MAX_TILT
                cameraDistance = 12 * density
            },
            shape = CircleShape,
            color = colors.surfaceContainer,
            shadowElevation = 3.dp,
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -state.bearing }, contentAlignment = Alignment.Center) {
                Dial(colors.onSurface, colors.onSurfaceVariant.copy(alpha = 0.6f), Modifier.matchParentSize())
                CompassNeedle(Modifier.size(DISC * NEEDLE_LENGTH))
            }
        }
    }
}

/** The dial's ring of ticks, longer at the cardinals; north's is left to the needle. */
@Composable
private fun Dial(cardinal: Color, minor: Color, modifier: Modifier) {
    Canvas(modifier) {
        val outer = size.minDimension / 2 - 3.dp.toPx()
        for (i in 1 until 24) {
            val major = i % 6 == 0
            val length = (if (major) 4f else 2.5f).dp.toPx()
            rotate(i * 15f) {
                drawLine(
                    if (major) cardinal else minor,
                    Offset(center.x, center.y - outer),
                    Offset(center.x, center.y - outer + length),
                    (if (major) 1.5f else 1f).dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
    }
}

/** Google Maps' needle: slim and pointed, each half split down its length into a lit and a shaded side, with a hub. */
@Composable
fun CompassNeedle(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val southLight = colors.onSurfaceVariant
    val southDark = lerp(colors.onSurfaceVariant, colors.surfaceContainer, 0.35f)
    val hub = colors.surfaceContainer
    Canvas(modifier) {
        val cx = size.width / 2
        val cy = size.height / 2
        val half = size.height / 2
        val w = size.height * 0.11f
        fun side(tipY: Float, edgeX: Float) = Path().apply {
            moveTo(cx, tipY)
            lineTo(edgeX, cy)
            lineTo(cx, cy)
            close()
        }
        drawPath(side(cy - half, cx - w), NORTH_LIGHT)
        drawPath(side(cy - half, cx + w), NORTH_DARK)
        drawPath(side(cy + half, cx - w), southLight)
        drawPath(side(cy + half, cx + w), southDark)
        drawCircle(hub, radius = w * 0.45f, center = Offset(cx, cy))
    }
}
