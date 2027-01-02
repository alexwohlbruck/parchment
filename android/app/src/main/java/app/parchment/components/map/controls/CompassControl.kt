package app.parchment.components.map.controls

import androidx.compose.ui.graphics.compositeOver
import app.parchment.components.ui.onFloatingContainer
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.ui.floatingContainer
import app.parchment.components.ui.focusOutline
import app.parchment.lib.map.CompassVisibility
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The guidance needle's north half, light and shaded sides: data colours, the red every compass uses. */
private val NORTH_LIGHT = Color(0xFFE53935)
private val NORTH_DARK = Color(0xFFB71C1C)

/** iOS's system red, which its dial points north with. */
private val POINTER_LIGHT = Color(0xFFFF383C)
private val POINTER_DARK = Color(0xFFFF4245)

/** How long the compass stays after the map comes back to north and flat, as the web's `CONTROL_HIDE_DELAY`. */
private const val HIDE_DELAY_MS = 1_500L

/** The dial is drawn in iOS's points, on its 44 pt disc, and scaled to this. */
private val DISC = MapControlMetrics.size
private const val DISC_POINTS = 44f

private const val FADE_MS = 250
private const val MAX_TILT = 60f

/** The coin's edge at the tilt cap, in points; it scales with sin(pitch) down to a hairline. */
private const val EDGE = 7f
private const val HAIRLINE = 0.5f
private const val REEDS = 28

/** How far a blur mask reaches for one point of SwiftUI's `blur(radius:)`. */
private const val BLUR_REACH = 1.73f

/**
 * The compass of the iOS app as one of the map controls: a dial with a ring of ticks, a red pointer over north and the N,
 * that leans back with the map's pitch like a coin while its face turns with the bearing. Shown as the compass setting
 * says; a tap faces north and flattens the map.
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
        enter = fadeIn(tween(FADE_MS)),
        exit = fadeOut(tween(FADE_MS)),
        modifier = modifier,
    ) {
        HoverTooltip(stringResource(R.string.map__controls__resetNorth)) { CompassDisc(state) }
    }
}

@Composable
private fun CompassDisc(state: MapCanvasState) {
    val label = stringResource(R.string.map__controls__resetNorth)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .focusOutline(CircleShape, gap = (-2).dp)
            .clip(CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = state::resetNorth)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        CompassDial(bearing = { state.bearing }, pitch = { state.pitch }, Modifier.size(DISC))
    }
}

/**
 * The dial itself (`CompassControl.swift`), as wide as its box. [bearing] and [pitch] are read while drawing, so a turning
 * map only redraws it. The lean is an ellipse cos([pitch]) tall whose centre stays put, with the coin's side wall below.
 */
@Composable
internal fun CompassDial(bearing: () -> Float, pitch: () -> Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val north = stringResource(R.string.map__controls__compassNorth)
    val measurer = rememberTextMeasurer()
    val shadow = remember { Paint().apply { isAntiAlias = true } }
    Canvas(modifier) {
        val pt = size.minDimension / DISC_POINTS
        val lean = Math.toRadians(pitch().coerceIn(0f, MAX_TILT).toDouble())
        val squash = cos(lean).toFloat()
        val sine = sin(lean).toFloat()
        val face = Size(size.width, size.height * squash)
        val top = center.y - face.height / 2
        val thickness = max(HAIRLINE, EDGE * sine / sin(Math.toRadians(MAX_TILT.toDouble())).toFloat()) * pt

        drawIntoCanvas { canvas ->
            shadow.color = android.graphics.Color.argb(((0.14f + 0.12f * sine) * 255).roundToInt(), 0, 0, 0)
            shadow.maskFilter = BlurMaskFilter((2 + 2 * sine) * BLUR_REACH * pt, BlurMaskFilter.Blur.NORMAL)
            val drop = top + pt + thickness
            canvas.nativeCanvas.drawOval(0f, drop, face.width, drop + face.height, shadow)
        }
        coinEdge(face, thickness, pt, dark)
        drawOval(colors.floatingContainer, Offset(0f, top), face)
        scale(1f, squash) {
            rotate(-bearing()) { dialFace(north, measurer, pt, colors.onFloatingContainer, if (dark) POINTER_DARK else POINTER_LIGHT) }
        }
        // The specular lip along the far edge, so that it reads as a raised disc.
        val lip = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), top, center.y)
        inset(pt / 2, top + pt / 2, pt / 2, size.height - top - face.height + pt / 2) {
            drawOval(lip, style = Stroke(pt), alpha = if (sine > 0f) 1f else 0.4f)
        }
    }
}

/** The face, north up: a ring of ticks, longer at the cardinals, a red pointer over north and the N. */
private fun DrawScope.dialFace(north: String, measurer: TextMeasurer, pt: Float, ink: Color, pointer: Color) {
    val outer = size.minDimension / 2 - 4 * pt
    val rim = center.y - outer
    for (i in 1 until 24) {
        val cardinal = i % 6 == 0
        rotate(i * 15f) {
            drawLine(
                if (cardinal) ink else ink.copy(alpha = 0.6f),
                Offset(center.x, rim),
                Offset(center.x, rim + (if (cardinal) 4f else 2.5f) * pt),
                (if (cardinal) 1.5f else 1f) * pt,
            )
        }
    }
    drawPath(
        Path().apply {
            moveTo(center.x, rim - pt)
            lineTo(center.x + 3.5f * pt, rim + 5 * pt)
            lineTo(center.x - 3.5f * pt, rim + 5 * pt)
            close()
        },
        pointer,
    )
    // Part of the drawing, so it keeps its size at any text size.
    val letter = measurer.measure(north, TextStyle(color = ink, fontSize = (13 * pt).toSp(), fontWeight = FontWeight.Bold))
    drawText(letter, topLeft = Offset(center.x - letter.size.width / 2f, center.y + pt - letter.size.height / 2f))
}

/** The coin's side wall: the band between the [face]'s near half and the same curve [thickness] lower, with fine reeding. */
private fun DrawScope.coinEdge(face: Size, thickness: Float, pt: Float, dark: Boolean) {
    val rx = face.width / 2
    val ry = face.height / 2
    val near = Rect(0f, center.y - ry, face.width, center.y + ry)
    val band = Path().apply {
        arcTo(near, 180f, -180f, forceMoveTo = true)
        lineTo(face.width, center.y + thickness)
        arcTo(near.translate(0f, thickness), 0f, 180f, forceMoveTo = false)
        close()
    }
    val (light, shade) = if (dark) Color(0xFF5C5C5C) to Color(0xFF1F1F1F) else Color(0xFFD6D6D6) to Color(0xFF999999)
    drawPath(band, Brush.verticalGradient(listOf(light, shade), center.y, center.y + ry + thickness))
    if (thickness <= 2 * pt) return
    for (i in 1 until REEDS) {
        val angle = Math.PI * i / REEDS
        val x = center.x - rx * cos(angle).toFloat()
        val y = center.y + ry * sin(angle).toFloat()
        drawLine(Color.Black.copy(alpha = 0.12f), Offset(x, y + pt / 2), Offset(x, y + thickness - pt / 2), pt / 2)
    }
}

/** Google Maps' needle: slim and pointed, each half split down its length into a lit and a shaded side, with a hub. */
@Composable
fun CompassNeedle(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val southLight = colors.onFloatingContainer.copy(alpha = 0.7f).compositeOver(colors.floatingContainer)
    val southDark = lerp(southLight, colors.floatingContainer, 0.35f)
    val hub = colors.floatingContainer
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
