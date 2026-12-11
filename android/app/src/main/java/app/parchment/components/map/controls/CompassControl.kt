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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import app.parchment.styles.LocalDarkTheme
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
private const val NEEDLE_LENGTH = 0.48f
private const val MAX_TILT = 30f
private val MAX_RIM = 3.dp

/**
 * The web's `CompassControl` in Google Maps' form: a ridged needle, red to the north, on a raised disc that leans back with
 * the map's pitch and shows its near edge. Shown as the compass setting says; a tap faces north and flattens the map.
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
    val lean = { (state.pitch.coerceIn(0f, 60f) / 60f) }
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .focusOutline(CircleShape, gap = (-2).dp)
            .clickable(onClick = state::resetNorth)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
    Box(
        Modifier
            .size(DISC, DISC + MAX_RIM)
            .graphicsLayer {
                rotationX = lean() * MAX_TILT
                cameraDistance = 10 * density
            },
    ) {
        Box(
            Modifier
                .size(DISC)
                .graphicsLayer { translationY = lean() * MAX_RIM.toPx() }
                .shadow(3.dp, CircleShape)
                .background(if (LocalDarkTheme.current) colors.surfaceContainerLowest else colors.outlineVariant, CircleShape),
        )
        Box(
            Modifier
                .size(DISC)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.matchParentSize().graphicsLayer {
                    rotationX = lean() * (60f - MAX_TILT)
                    rotationZ = -state.bearing
                    cameraDistance = 10 * density
                },
                contentAlignment = Alignment.Center,
            ) {
                CardinalTicks(colors.outlineVariant, Modifier.matchParentSize())
                CompassNeedle(Modifier.size(DISC * NEEDLE_LENGTH))
            }
        }
    }
    }
}

@Composable
private fun CardinalTicks(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val inset = 3.dp.toPx()
        val length = 2.5.dp.toPx()
        repeat(4) { i ->
            rotate(i * 90f) {
                drawLine(color, Offset(center.x, inset), Offset(center.x, inset + length), 1.25.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** Google Maps' needle: slim and pointed, each half split down its length into a lit and a shaded side, with a hub. */
@Composable
fun CompassNeedle(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val southLight = colors.onSurfaceVariant
    val southDark = lerp(colors.onSurfaceVariant, colors.surfaceContainerHigh, 0.35f)
    val hub = colors.surfaceContainerHigh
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
