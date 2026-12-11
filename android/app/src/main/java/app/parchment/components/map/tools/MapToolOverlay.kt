package app.parchment.components.map.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.color.adjustLightness
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.i18n.t
import app.parchment.lib.map.coordinatesLabel
import app.parchment.lib.measure.circleRing
import app.parchment.lib.measure.isClosedPath
import app.parchment.lib.measure.measureDots
import app.parchment.lib.measure.moveMeasurePoint
import app.parchment.stores.map.MapTool
import app.parchment.types.Coordinates
import kotlin.math.roundToInt

private val DOT_SIZE = 16.dp
private val DOT_INNER = 8.dp
private val DOT_HIT = 44.dp
private val CROSSHAIR_ARM = 12.dp
private const val HELD_SCALE = 1.25f
private val GUIDE = Color(0xFF6B7280)
private const val FILL_ALPHA = 0.18f

/**
 * Over the map, under the sheets: the drag in progress drawn live, the guide and the crosshair, and the tools' dots,
 * which take touches before the map can pan. Positions follow the camera without touching the map's style.
 */
@Composable
fun MapToolOverlay(canvas: MapCanvasState, ui: MapToolsUi) {
    val container = LocalAppContainer.current
    val state by container.mapToolsStore.state.collectAsStateWithLifecycle()
    val iso by container.isochroneStore.state.collectAsStateWithLifecycle()
    if (state.active == MapTool.None) return
    val accent = MaterialTheme.colorScheme.primary
    val accentCase = remember(accent) { Color(android.graphics.Color.parseColor(adjustLightness(accent.hex(), -22.0))) }
    val ink = MaterialTheme.colorScheme.onSurface
    val halo = MaterialTheme.colorScheme.surface
    val preview = rememberRadiusPreview(ui, canvas, state)
    val crosshair = state.crosshairShown()

    Canvas(Modifier.fillMaxSize()) {
        canvas.cameraMoves
        val project = { c: Coordinates -> canvas.screenLocation(c)?.let { (x, y) -> Offset(x, y) } }
        ui.measureDrag?.let { (index, at) -> drawPath(moveMeasurePoint(state.measurePoints, index, at), project, accent, accentCase) }
        val radius = state.radius
        val center = ui.centerDrag ?: radius.center
        val liveMeters = when {
            ui.centerDrag != null -> radius.meters
            ui.edgeDrag != null -> ui.liveRadius(state)
            else -> preview
        }
        if (state.active == MapTool.Radius && center != null && liveMeters != null && liveMeters > 0) {
            drawPath(circleRing(center, liveMeters), project, accent, null, outline = 3.dp)
        }
        val target = if (crosshair) ui.crosshair() else null
        if (target != null) {
            val tip = Offset(target.point.x.toFloat(), target.point.y.toFloat())
            val points = state.measurePoints
            if (state.active == MapTool.Measure && points.isNotEmpty() && !isClosedPath(points)) {
                project(points.last())?.let { from ->
                    drawLine(GUIDE, from, tip, 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
                }
            }
            drawCrosshair(tip, ink, halo)
        }
    }

    when (state.active) {
        MapTool.Measure -> {
            val points = ui.livePoints(state)
            val closed = isClosedPath(points)
            val remove = stringResource(R.string.library__routeBuilder__point__remove)
            val openLoop = stringResource(R.string.measure__openLoop)
            val closeLoop = stringResource(R.string.library__routeBuilder__closeLoop)
            measureDots(points).forEachIndexed { index, point ->
                MeasureDot(
                    canvas, point, first = index == 0,
                    label = t(R.string.library__routeBuilder__point__numbered, mapOf("n" to index + 1)),
                    actions = listOf(
                        when {
                            index > 0 || points.size < 3 -> remove
                            closed -> openLoop
                            else -> closeLoop
                        } to { ui.controller.tapMeasureDot(index) },
                    ),
                    onTap = { ui.controller.tapMeasureDot(index) },
                    onDrag = { at -> ui.measureDrag = index to at },
                    onDrop = { at ->
                        ui.measureDrag = null
                        if (at != null) ui.controller.dropMeasureDot(index, at)
                    },
                    onGrab = { ui.controller.haptic(ToolHaptic.Grabbed) },
                )
            }
        }
        MapTool.Radius -> {
            val radius = state.radius
            val center = ui.centerDrag ?: radius.center
            val remove = stringResource(R.string.library__routeBuilder__point__remove)
            if (center != null) MeasureDot(
                canvas, center, first = true, label = stringResource(R.string.radius__radius),
                actions = listOf(remove to ui.controller::clearRadius),
                onTap = ui.controller::clearRadius,
                onDrag = if (radius.confirmed) { at -> ui.centerDrag = at } else null,
                onDrop = { at ->
                    ui.centerDrag = null
                    if (at != null) ui.controller.dropRadiusCenter(at)
                },
                onGrab = { ui.controller.haptic(ToolHaptic.Grabbed) },
            )
            val edge = ui.edgeDrag ?: radius.edge?.let { e -> ui.centerDrag?.let { c -> radius.center?.let { o -> Coordinates(e.lat + c.lat - o.lat, e.lng + c.lng - o.lng) } } ?: e }
            if (radius.confirmed && edge != null) MeasureDot(
                canvas, edge, first = false, label = stringResource(R.string.radius__circumference),
                actions = emptyList(),
                onTap = {},
                onDrag = { at -> ui.edgeDrag = at },
                onDrop = { at ->
                    ui.edgeDrag = null
                    if (at != null) ui.controller.dropRadiusEdge(at)
                },
                onGrab = { ui.controller.haptic(ToolHaptic.Grabbed) },
            )
        }
        MapTool.Isochrone -> {
            val origin = ui.originDrag ?: iso.origin
            if (origin != null) MeasureDot(
                canvas, origin, first = true, label = stringResource(R.string.isochrone__title),
                actions = listOf(stringResource(R.string.library__routeBuilder__point__remove) to ui.controller::clearOrigin),
                onTap = ui.controller::clearOrigin,
                onDrag = { at -> ui.originDrag = at },
                onDrop = { at ->
                    ui.originDrag = null
                    if (at != null) ui.controller.dropOrigin(at)
                },
                onGrab = { ui.controller.haptic(ToolHaptic.Grabbed) },
            )
        }
        MapTool.None -> Unit
    }
}

private fun DrawScope.drawPath(points: List<Coordinates>, project: (Coordinates) -> Offset?, color: Color, case: Color?, outline: Dp = 3.dp) {
    val projected = points.mapNotNull(project)
    if (projected.size < 2) return
    val path = Path().apply {
        moveTo(projected[0].x, projected[0].y)
        projected.drop(1).forEach { lineTo(it.x, it.y) }
    }
    if (isClosedPath(points)) drawPath(path, color.copy(alpha = FILL_ALPHA))
    case?.let { drawPath(path, it, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    drawPath(path, color, style = Stroke(outline.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawCrosshair(at: Offset, ink: Color, halo: Color) {
    val arm = CROSSHAIR_ARM.toPx()
    listOf(halo to 4.dp.toPx(), ink to 2.dp.toPx()).forEach { (color, width) ->
        drawLine(color, at.copy(x = at.x - arm), at.copy(x = at.x + arm), width, StrokeCap.Round)
        drawLine(color, at.copy(y = at.y - arm), at.copy(y = at.y + arm), width, StrokeCap.Round)
    }
}

/**
 * A point's dot (`MeasureDot.vue`): 16 dp with a 44 dp touch area. A tap and a drag go to it, not the map; a drag
 * reports where it is as it moves and drops on release, or with null if cancelled.
 */
@Composable
private fun MeasureDot(
    canvas: MapCanvasState,
    point: Coordinates,
    first: Boolean,
    label: String,
    actions: List<Pair<String, () -> Unit>>,
    onTap: () -> Unit,
    onDrag: ((Coordinates) -> Unit)?,
    onDrop: (Coordinates?) -> Unit,
    onGrab: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val outer = if (first) scheme.primary else scheme.primaryContainer
    val inner = if (first) scheme.onPrimary else scheme.primary
    val half = with(LocalDensity.current) { DOT_HIT.toPx() / 2 }
    val currentPoint by rememberUpdatedState(point)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentTap by rememberUpdatedState(onTap)
    val currentDrop by rememberUpdatedState(onDrop)
    var held by remember { mutableStateOf(false) }
    Box(
        Modifier
            .offset {
                canvas.cameraMoves
                val (x, y) = canvas.screenLocation(point) ?: (-1000f to -1000f)
                IntOffset((x - half).roundToInt(), (y - half).roundToInt())
            }
            .size(DOT_HIT)
            .semantics {
                contentDescription = label
                stateDescription = coordinatesLabel(point)
                customActions = actions.map { (name, run) -> CustomAccessibilityAction(name) { run(); true } }
            }
            .pointerInput(Unit) { detectTapGestures { currentTap() } }
            .pointerInput(Unit) {
                var position = Offset.Zero
                var last: Coordinates? = null
                detectDragGestures(
                    onDragStart = { start ->
                        if (currentDrag == null) return@detectDragGestures
                        held = true
                        onGrab()
                        val (x, y) = canvas.screenLocation(currentPoint) ?: return@detectDragGestures
                        position = Offset(x, y) + (start - Offset(half, half))
                    },
                    onDrag = { change, amount ->
                        val drag = currentDrag ?: return@detectDragGestures
                        change.consume()
                        position += amount
                        canvas.coordinatesAt(position.x, position.y)?.let { last = it; drag(it) }
                    },
                    onDragEnd = {
                        held = false
                        currentDrop(last)
                        last = null
                    },
                    onDragCancel = {
                        held = false
                        currentDrop(null)
                        last = null
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .scale(if (held) HELD_SCALE else 1f)
                .size(DOT_SIZE)
                .shadow(1.dp, CircleShape)
                .background(outer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(DOT_INNER).background(inner, CircleShape))
        }
    }
}
