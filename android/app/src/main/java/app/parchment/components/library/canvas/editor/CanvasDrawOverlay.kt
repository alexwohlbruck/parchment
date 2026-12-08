package app.parchment.components.library.canvas.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.AnnotationNode
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.DEFAULT_ANNOTATION_COLOR
import app.parchment.lib.canvas.DEFAULT_NOTE_COLOR
import app.parchment.lib.canvas.Position
import app.parchment.lib.canvas.annotationFeature
import app.parchment.lib.canvas.annotationMidpoints
import app.parchment.lib.canvas.annotationNodes
import app.parchment.lib.canvas.annotationStyle
import app.parchment.lib.canvas.geometryPositions
import app.parchment.lib.canvas.hasHandles
import app.parchment.lib.canvas.isAreaTool
import app.parchment.lib.canvas.isTextTool
import app.parchment.lib.canvas.mercatorLerp
import app.parchment.lib.canvas.positionsOf
import app.parchment.lib.canvas.rectangleRing
import app.parchment.lib.canvas.removeNode
import app.parchment.types.Coordinates
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val GUIDE = Color(0xFF6B7280)
private const val SEGMENT_DEGREES = 0.002
private const val PENDING_ALPHA = 0.5f

/** Splits long edges along the Mercator line, so a hand-drawn edge sits on what the map draws. */
private fun densify(points: List<Position>): List<Position> = if (points.size < 2) points else buildList {
    add(points[0])
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val steps = (hypot(b[0] - a[0], b[1] - a[1]) / SEGMENT_DEGREES).toInt().coerceIn(1, 64)
        for (s in 1..steps) add(if (s == steps) b else mercatorLerp(a, b, s.toDouble() / steps))
    }
}

/**
 * What's not yet committed, over the map and under the sheet (`useDrawOverlay`): the draft, a mark being reshaped or
 * carried, handles, the mark menu and text being typed. Only this view redraws as a finger moves; the map's style
 * changes when a drag starts and when it lands.
 */
@Composable
fun CanvasDrawOverlay(tools: CanvasTools, model: CanvasEditorModel, map: MapCanvasState) {
    val tool = model.drawing.tool
    val draftColor = cssColor(themeColorHex((model.styles[tool]?.get("color") as? JsonPrimitive)?.content ?: if (tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR))
    val measurer = rememberTextMeasurer()
    val textColor = MaterialTheme.colorScheme.onSurface
    val plate = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(Modifier.fillMaxSize()) {
        map.cameraMoves
        val project = { p: Position -> map.screenLocation(Coordinates(p[1], p[0]))?.let { (x, y) -> Offset(x, y) } }
        fun path(points: List<Position>, close: Boolean): Path? {
            val projected = densify(if (close && points.size > 2) points + listOf(points[0]) else points).mapNotNull(project)
            if (projected.size < 2) return null
            return Path().apply {
                moveTo(projected[0].x, projected[0].y)
                projected.drop(1).forEach { lineTo(it.x, it.y) }
            }
        }
        val draft = if (tool == "doodle") tools.stroke.toList() else tools.liveDraft()
        val alpha = if (tools.pending) PENDING_ALPHA else 1f
        if (tool != null && draft.size >= 2) {
            val closed = tool == "polygon" || tool == "rectangle"
            val shape = when (tool) {
                "rectangle" -> rectangleRing(draft)
                "route" -> model.drawing.routed?.let { positionsOf(it["geometry"]) }?.takeIf { it.size >= 2 } ?: draft
                else -> draft
            }
            path(shape, closed)?.let {
                if (isAreaTool(tool) && shape.size > 2) drawPath(it, draftColor.copy(alpha = 0.18f * alpha))
                drawPath(it, draftColor.copy(alpha = alpha), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (tool == "polygon") {
                val a = project(draft.last())
                val b = project(draft.first())
                if (a != null && b != null) drawLine(GUIDE, a, b, 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            }
        }
        tools.liveMark()?.let { mark ->
            val color = cssColor(themeColorHex(mark.color ?: if (mark.tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR))
            val style = annotationStyle(mark)
            if (isTextTool(mark.tool)) {
                project(mark.positions.firstOrNull() ?: return@let)?.let { at -> carriedText(mark, at, measurer, if (mark.tool == "note") Color(0xFFFEF9C3) else plate, if (mark.tool == "note") Color(0xFF1F2937) else textColor) }
                return@let
            }
            val geometry = annotationFeature(mark)?.get("geometry") as? JsonObject ?: return@let
            when ((geometry["type"] as? JsonPrimitive)?.content) {
                "Point" -> project(geometryPositions(geometry).first())?.let { at ->
                    val radius = style.markerSize.toFloat().dp.toPx()
                    drawCircle(color, radius, at)
                    drawCircle(Color.White, radius, at, style = Stroke(1.5.dp.toPx()))
                }
                "Polygon" -> (geometry["coordinates"] as JsonArray).map(::positionsOf).forEach { ring -> strokeAndFill(path(ring, false), mark, color, style.fillOpacity, style.strokeOpacity, style.strokeWidth) }
                else -> strokeAndFill(path(geometryPositions(geometry), false), mark, color, style.fillOpacity, style.strokeOpacity, style.strokeWidth)
            }
        }
    }

    val selected = model.body.annotations.firstOrNull { it.id == model.selectedId }?.takeIf { tool == null && hasHandles(it) && tools.typing == null && !tools.lifted }
    if (tool != null && tool != "doodle" && tool != "erase") {
        val positions = model.drawing.positions
        positions.forEachIndexed { i, p ->
            val closes = i == 0 && tool == "polygon" && positions.size >= 3
            Handle(map, tools, p, draftColor, first = closes, onTap = { at -> if (closes) tools.finish() else tools.tapAt(at) }) { at -> tools.dragHandle(null, AnnotationNode(i, p), null, at) }
        }
    }
    selected?.let { mark ->
        val live = tools.liveMark() ?: mark
        val color = cssColor(themeColorHex(mark.color ?: DEFAULT_ANNOTATION_COLOR))
        annotationMidpoints(live).forEach { (index, p) ->
            Handle(map, tools, p, color, midpoint = true, onTap = null) { at -> tools.dragHandle(mark.id, AnnotationNode(index, p), index, at) }
        }
        annotationNodes(live).forEach { node ->
            Handle(map, tools, node.position, color, onTap = if (node.radius) null else ({ tools.deletePoint = mark.id to node.index })) { at -> tools.dragHandle(mark.id, node, null, at) }
        }
        tools.deletePoint?.takeIf { it.first == mark.id }?.let { (_, index) ->
            val p = mark.positions.getOrNull(index) ?: return@let
            val canRemove = removeNode(mark, index) != null
            Anchored(map, p) {
                DropdownMenu(expanded = true, onDismissRequest = { tools.deletePoint = null }) {
                    DropdownMenuItem(
                        text = { Text(t("canvases.annotations.removePoint"), color = if (canRemove) MaterialTheme.colorScheme.error else LocalContentColor.current) },
                        leadingIcon = { LucideIcon("Trash2", 20.dp, tint = MaterialTheme.colorScheme.error) },
                        enabled = canRemove,
                        onClick = tools::removePoint,
                    )
                }
            }
        }
    }
    tools.markMenu?.let { (id, at) ->
        val mark = model.body.annotations.firstOrNull { it.id == id } ?: return@let
        MarkMenu(tools, mark, at)
    }
    tools.typing?.let { id ->
        val mark = model.body.annotations.firstOrNull { it.id == id } ?: return@let
        TextOnMap(map, mark, tools)
    }
}

private fun DrawScope.strokeAndFill(path: Path?, mark: CanvasAnnotation, color: Color, fillOpacity: Double, strokeOpacity: Double, width: Double) {
    path ?: return
    if (isAreaTool(mark.tool)) drawPath(path, color.copy(alpha = fillOpacity.toFloat()))
    drawPath(path, color.copy(alpha = strokeOpacity.toFloat()), style = Stroke(width.toFloat().dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.carriedText(mark: CanvasAnnotation, at: Offset, measurer: androidx.compose.ui.text.TextMeasurer, plate: Color, ink: Color) {
    val laid = measurer.measure(mark.label.orEmpty(), TextStyle(color = ink, fontSize = (annotationStyle(mark).labelSize).sp))
    val pad = 6.dp.toPx()
    val topLeft = Offset(at.x - laid.size.width / 2f - pad, at.y - laid.size.height / 2f - pad)
    drawRoundRect(plate, topLeft, androidx.compose.ui.geometry.Size(laid.size.width + pad * 2, laid.size.height + pad * 2), androidx.compose.ui.geometry.CornerRadius(pad))
    drawText(laid, topLeft = topLeft + Offset(pad, pad))
}

/** A zero-size box at a point on the map, for a menu or field to hang from. */
@Composable
private fun Anchored(map: MapCanvasState, at: Position, content: @Composable () -> Unit) {
    Box(Modifier.offset {
        map.cameraMoves
        val (x, y) = map.screenLocation(Coordinates(at[1], at[0])) ?: (-1000f to -1000f)
        IntOffset(x.roundToInt(), y.roundToInt())
    }) { content() }
}

/** A long-pressed mark's menu at the touch point: Edit text, Rename, Zoom to, Delete. */
@Composable
private fun MarkMenu(tools: CanvasTools, mark: CanvasAnnotation, at: Offset) {
    val actions = tools.menuActions ?: return
    fun close() { tools.markMenu = null }
    Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
        DropdownMenu(expanded = true, onDismissRequest = ::close) {
            if (isTextTool(mark.tool)) DropdownMenuItem(
                text = { Text(t("canvases.annotations.editText")) },
                leadingIcon = { LucideIcon("Type", 20.dp, tint = LocalContentColor.current) },
                onClick = { close(); tools.typing = mark.id },
            )
            DropdownMenuItem(
                text = { Text(t("canvases.annotations.rename")) },
                leadingIcon = { LucideIcon("Pencil", 20.dp, tint = LocalContentColor.current) },
                onClick = { close(); actions.rename(mark.id) },
            )
            DropdownMenuItem(
                text = { Text(t("canvases.annotations.zoomTo")) },
                leadingIcon = { LucideIcon("Crosshair", 20.dp, tint = LocalContentColor.current) },
                onClick = { close(); actions.zoomTo(mark.id) },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("canvases.annotations.remove"), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { LucideIcon("Trash2", 20.dp, tint = MaterialTheme.colorScheme.error) },
                onClick = { close(); tools.removeMark(mark.id) },
            )
        }
    }
}

/**
 * A vertex (9 dp, 44 dp to grab) or a hollow midpoint (6 dp, 32 dp to grab) that takes a drag before the map can pan.
 * [onTap] gets the tap's point on the map view.
 */
@Composable
private fun Handle(
    map: MapCanvasState,
    tools: CanvasTools,
    at: Position,
    color: Color,
    midpoint: Boolean = false,
    first: Boolean = false,
    onTap: ((Offset) -> Unit)?,
    onDrag: (Position) -> Unit,
) {
    val hit = if (midpoint) 32.dp else 44.dp
    val half = with(LocalDensity.current) { hit.toPx() / 2 }
    val current by rememberUpdatedState(at)
    val drag by rememberUpdatedState(onDrag)
    val tap by rememberUpdatedState(onTap)
    var held by remember { mutableStateOf(false) }
    fun origin(): Offset? = map.screenLocation(Coordinates(current[1], current[0]))?.let { (x, y) -> Offset(x - half, y - half) }
    Box(
        Modifier
            .offset {
                map.cameraMoves
                val (x, y) = map.screenLocation(Coordinates(at[1], at[0])) ?: (-1000f to -1000f)
                IntOffset((x - half).roundToInt(), (y - half).roundToInt())
            }
            .size(hit)
            .pointerInput(Unit) { detectTapGestures { local -> origin()?.let { tap?.invoke(it + local) } } }
            .pointerInput(Unit) {
                var position = Offset.Zero
                var last: Position? = null
                detectDragGestures(
                    onDragStart = { start ->
                        held = true
                        tools.grab()
                        position = (origin() ?: return@detectDragGestures) + start
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        position += amount
                        map.coordinatesAt(position.x, position.y)?.let { c -> listOf(c.lng, c.lat).also { last = it; drag(it) } }
                    },
                    onDragEnd = { held = false; tools.dropHandle(last); last = null },
                    onDragCancel = { held = false; tools.dropHandle(null); last = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val size = if (midpoint) 6.dp else if (held) 14.dp else 9.dp
        Box(
            Modifier
                .size(size)
                .then(if (first) Modifier.scale(1.5f) else Modifier)
                .background(if (midpoint) Color.White.copy(alpha = 0.85f) else Color.White, CircleShape)
                .border(if (midpoint) 1.5.dp else 2.dp, color, CircleShape),
        )
    }
}

@Composable
private fun TextOnMap(map: MapCanvasState, mark: CanvasAnnotation, tools: CanvasTools) {
    var text by remember(mark.id) { mutableStateOf(mark.label.orEmpty()) }
    val focus = remember { FocusRequester() }
    val note = mark.tool == "note"
    Anchored(map, mark.positions[0]) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 3.dp,
            modifier = Modifier.offset(y = (-24).dp).widthIn(min = 160.dp, max = 260.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                    singleLine = !note,
                    keyboardOptions = KeyboardOptions(imeAction = if (note) ImeAction.Default else ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { tools.finishTyping(text) }),
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text(t(if (note) "canvases.annotations.notePlaceholder" else "canvases.annotations.textPlaceholder"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    },
                    modifier = Modifier.focusRequester(focus),
                )
                if (note) TextButton(onClick = { tools.finishTyping(text) }, modifier = Modifier.align(Alignment.End)) { Text(t("general.done")) }
            }
        }
    }
    LaunchedEffect(mark.id) { focus.requestFocus() }
}
