package app.parchment.components.library.canvas.editor

import android.graphics.PointF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.R
import app.parchment.components.map.CanvasRenderKey
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.AnnotationNode
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.DEFAULT_ANNOTATION_COLOR
import app.parchment.lib.canvas.DEFAULT_NOTE_COLOR
import app.parchment.lib.canvas.DrawStep
import app.parchment.lib.canvas.DrawingState
import app.parchment.lib.canvas.Position
import app.parchment.lib.canvas.TOOL_AUTOCOMPLETES
import app.parchment.lib.canvas.TOOL_MINIMUM
import app.parchment.lib.canvas.addAnnotation
import app.parchment.lib.canvas.annotationFeature
import app.parchment.lib.canvas.annotationMidpoints
import app.parchment.lib.canvas.annotationNodes
import app.parchment.lib.canvas.annotationStyle
import app.parchment.lib.canvas.createAnnotation
import app.parchment.lib.canvas.drawStep
import app.parchment.lib.canvas.geometryPositions
import app.parchment.lib.canvas.hasHandles
import app.parchment.lib.canvas.insertNode
import app.parchment.lib.canvas.isAreaTool
import app.parchment.lib.canvas.mercatorLerp
import app.parchment.lib.canvas.moveNode
import app.parchment.lib.canvas.patchAnnotation
import app.parchment.lib.canvas.patched
import app.parchment.lib.canvas.removeAnnotation
import app.parchment.lib.canvas.removeNode
import app.parchment.lib.canvas.render.scopedId
import app.parchment.lib.canvas.smoothStroke
import app.parchment.types.Coordinates
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val CLOSE_DP = 22f
private const val ERASE_BOX_DP = 44f
private val GUIDE = Color(0xFF6B7280)
private const val SEGMENT_DEGREES = 0.002

/** A tool bar slot: one tool, or a group that remembers the last tool used from it. */
private data class ToolSlot(val tools: List<String>)

private val SLOTS = listOf(
    ToolSlot(listOf("pin")), ToolSlot(listOf("line")), ToolSlot(listOf("polygon", "rectangle", "circle")),
    ToolSlot(listOf("doodle")), ToolSlot(listOf("text", "note")), ToolSlot(listOf("erase")),
)

private val TOOL_ICONS = mapOf(
    "pin" to "MapPin", "line" to "Minus", "route" to "Waypoints", "polygon" to "Pentagon", "rectangle" to "Square", "circle" to "Circle",
    "isochrone" to "Timer", "doodle" to "Pencil", "text" to "Type", "note" to "StickyNote", "erase" to "Eraser",
)

/** A handle mid-drag: which mark (or the draft), which node, and where the finger is. */
private data class HandleDrag(val markId: String?, val node: AnnotationNode, val inserting: Int?, val at: Position)

/**
 * `useCanvasAnnotations` and `useAnnotationEditing` for touch: arming tools, placing points, committing marks, erasing,
 * dragging handles on the overlay (the mark held out of the style meanwhile), and typing text on the map.
 */
@Stable
class CanvasTools(private val model: CanvasEditorModel, private val map: MapCanvasState, private val view: () -> View?) {
    private val remembered = mutableMapOf<Int, String>()
    var typing by mutableStateOf<String?>(null)
    private var drag by mutableStateOf<HandleDrag?>(null)
    var deletePoint by mutableStateOf<Pair<String, Int>?>(null)
    val stroke = mutableStateListOf<Position>()
    var destination: String? = null

    val armed: String? get() = model.drawing.tool
    val suppressed: String? get() = drag?.markId

    private fun haptic(constant: Int) {
        view()?.performHapticFeedback(constant)
    }

    fun slotTool(index: Int): String = remembered[index] ?: SLOTS[index].tools.first()

    fun arm(tool: String?) {
        if (tool == armed) return disarm()
        SLOTS.indexOfFirst { tool in it.tools }.takeIf { it >= 0 }?.let { remembered[it] = tool!! }
        model.setDrawingState(DrawingState(tool), record = false)
        model.history.checkpoint()
        applyGestures()
    }

    fun disarm() {
        model.setDrawingState(DrawingState(), record = false)
        stroke.clear()
        applyGestures()
    }

    fun applyGestures() {
        val tool = armed
        map.setGestures(scroll = tool != "doodle", doubleTap = tool == null)
    }

    private fun style(tool: String): Map<String, kotlinx.serialization.json.JsonElement> = model.styles[tool].orEmpty()

    private fun commit(tool: String, positions: List<Position>) {
        val annotation = createAnnotation(tool, positions, style(tool))
        model.setDrawingState(DrawingState(tool), record = false)
        model.edit(addAnnotation(model.body, annotation.json, destination))
        model.freshId = annotation.id
        model.selectedId = annotation.id
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        if (tool == "text" || tool == "note") typing = annotation.id
    }

    private fun position(c: Coordinates): Position = listOf(c.lng, c.lat)

    private fun screen(p: Position): Offset? = map.screenLocation(Coordinates(p[1], p[0]))?.let { (x, y) -> Offset(x, y) }

    /** A tap on the map with a tool armed; false leaves it to selecting and inspecting. */
    fun tap(at: Coordinates, point: PointF): Boolean {
        val tool = armed ?: return false
        if (tool == "erase") {
            erase(point)
            return true
        }
        if (tool == "doodle") return true
        val positions = model.drawing.positions
        val closes = tool == "polygon" && positions.size >= 3 && screen(positions[0])?.let { hypot(it.x - point.x, it.y - point.y) <= CLOSE_DP * map.density } == true
        when (val step = drawStep(tool, positions, position(at), closes)) {
            is DrawStep.Commit -> commit(tool, step.positions)
            is DrawStep.Continue -> {
                model.setDrawingState(model.drawing.copy(positions = step.positions))
                haptic(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        return true
    }

    private fun erase(point: PointF) {
        val prefix = scopedId(CanvasRenderKey.EDITOR, model.id, "annotations:")
        val id = map.featuresAt(point, prefix, ERASE_BOX_DP).firstNotNullOfOrNull { f -> f.takeIf { it.hasProperty("id") }?.getStringProperty("id") } ?: return
        if (model.selectedId == id) model.selectedId = null
        model.edit(removeAnnotation(model.body, id))
        haptic(HapticFeedbackConstants.CONFIRM)
    }

    /** The shape in progress has enough points to keep. */
    val canFinish: Boolean get() = armed?.let { tool -> tool !in TOOL_AUTOCOMPLETES && model.drawing.positions.size >= (TOOL_MINIMUM[tool] ?: 1) } == true
    val drawingInProgress: Boolean get() = model.drawing.positions.isNotEmpty()

    fun finish() {
        val tool = armed ?: return
        if (!canFinish) return
        commit(tool, model.drawing.positions)
        haptic(HapticFeedbackConstants.CONFIRM)
    }

    /** Doodle draws from raw touches with one finger; a second finger or a system cancel drops the stroke. */
    fun touch(event: MotionEvent) {
        if (armed != "doodle") return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stroke.clear()
                model.history.busy = true
                map.coordinatesAt(event.x, event.y)?.let { stroke += position(it) }
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1 && stroke.isNotEmpty()) map.coordinatesAt(event.x, event.y)?.let { stroke += position(it) }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                stroke.clear()
                model.history.busy = false
            }
            MotionEvent.ACTION_UP -> {
                model.history.busy = false
                val points = smoothStroke(stroke.toList())
                stroke.clear()
                if (points.size >= 2) commit("doodle", points)
            }
        }
    }

    fun finishTyping(text: String) {
        val id = typing ?: return
        typing = null
        model.edit(if (text.isBlank()) removeAnnotation(model.body, id) else patchAnnotation(model.body, id, mapOf("label" to JsonPrimitive(text))))
        if (text.isBlank() && model.selectedId == id) model.selectedId = null
    }

    fun grab() = haptic(HapticFeedbackConstants.SEGMENT_TICK)

    fun dragHandle(markId: String?, node: AnnotationNode, inserting: Int?, at: Position) {
        drag = HandleDrag(markId, node, inserting, at)
    }

    fun dropHandle(at: Position?) {
        val held = drag ?: return
        drag = null
        if (at == null) return
        if (held.markId == null) {
            val moved = model.drawing.positions.mapIndexed { i, p -> if (i == held.node.index) at else p }
            model.setDrawingState(model.drawing.copy(positions = moved))
            return
        }
        val mark = model.body.annotations.firstOrNull { it.id == held.markId } ?: return
        val patch = if (held.inserting != null) insertNode(mark, held.inserting, at) else moveNode(mark, held.node, at)
        model.edit(patchAnnotation(model.body, mark.id, patch))
    }

    fun removePoint() {
        val (id, index) = deletePoint ?: return
        deletePoint = null
        val mark = model.body.annotations.firstOrNull { it.id == id } ?: return
        removeNode(mark, index)?.let {
            model.edit(patchAnnotation(model.body, id, it))
            haptic(HapticFeedbackConstants.CONFIRM)
        }
    }

    /** The mark being reshaped as it looks right now, for the overlay. */
    fun liveMark(): CanvasAnnotation? {
        val held = drag ?: return null
        val mark = model.body.annotations.firstOrNull { it.id == held.markId } ?: return null
        val patch = if (held.inserting != null) insertNode(mark, held.inserting, held.at) else moveNode(mark, held.node, held.at)
        return CanvasAnnotation(mark.json.patched(patch))
    }

    fun liveDraft(): List<Position> {
        val held = drag
        val positions = model.drawing.positions
        return if (held != null && held.markId == null) positions.mapIndexed { i, p -> if (i == held.node.index) held.at else p } else positions
    }
}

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

/** What's not yet committed, over the map and under the sheet: the draft, a mark being reshaped, handles, text being typed. */
@Composable
fun CanvasDrawOverlay(tools: CanvasTools, model: CanvasEditorModel, map: MapCanvasState) {
    val tool = model.drawing.tool
    val draftColor = cssColor(themeColorHex((model.styles[tool]?.get("color") as? JsonPrimitive)?.content ?: if (tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR))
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
        if (tool != null && draft.size >= 2) {
            val closed = tool == "polygon" || tool == "rectangle"
            val shape = when (tool) {
                "rectangle" -> if (draft.size >= 2) app.parchment.lib.canvas.rectangleRing(draft) else draft
                else -> draft
            }
            path(shape, closed)?.let {
                if (isAreaTool(tool) && shape.size > 2) drawPath(it, draftColor.copy(alpha = 0.18f))
                drawPath(it, draftColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (tool == "polygon" && draft.size >= 2) {
                val a = project(draft.last())
                val b = project(draft.first())
                if (a != null && b != null) drawLine(GUIDE, a, b, 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            }
        }
        tools.liveMark()?.let { mark ->
            val color = cssColor(themeColorHex(mark.color ?: DEFAULT_ANNOTATION_COLOR))
            val style = annotationStyle(mark)
            val geometry = annotationFeature(mark)?.get("geometry") as? JsonObject ?: return@let
            val rings = when (geometry["type"].let { (it as? JsonPrimitive)?.content }) {
                "Polygon" -> (geometry["coordinates"] as JsonArray).map { app.parchment.lib.canvas.positionsOf(it) }
                else -> listOf(geometryPositions(geometry))
            }
            for (ring in rings) path(ring, false)?.let {
                if (isAreaTool(mark.tool)) drawPath(it, color.copy(alpha = style.fillOpacity.toFloat()))
                drawPath(it, color.copy(alpha = style.strokeOpacity.toFloat()), style = Stroke(style.strokeWidth.toFloat().dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    val selected = model.body.annotations.firstOrNull { it.id == model.selectedId }?.takeIf { tool == null && hasHandles(it) && tools.typing == null }
    if (tool != null && tool != "doodle" && tool != "erase") {
        val positions = model.drawing.positions
        positions.forEachIndexed { i, p ->
            val closes = i == 0 && tool == "polygon" && positions.size >= 3
            Handle(map, tools, p, draftColor, first = closes, onTap = if (closes) tools::finish else null) { at -> tools.dragHandle(null, AnnotationNode(i, p), null, at) }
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
    tools.typing?.let { id ->
        val mark = model.body.annotations.firstOrNull { it.id == id } ?: return@let
        TextOnMap(map, mark, tools)
    }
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

/** A vertex (9 dp, 44 dp to grab) or a hollow midpoint (6 dp, 32 dp to grab) that takes a drag before the map can pan. */
@Composable
private fun Handle(
    map: MapCanvasState,
    tools: CanvasTools,
    at: Position,
    color: Color,
    midpoint: Boolean = false,
    first: Boolean = false,
    onTap: (() -> Unit)?,
    onDrag: (Position) -> Unit,
) {
    val hit = if (midpoint) 32.dp else 44.dp
    val half = with(LocalDensity.current) { hit.toPx() / 2 }
    val current by rememberUpdatedState(at)
    val drag by rememberUpdatedState(onDrag)
    val tap by rememberUpdatedState(onTap)
    var held by remember { mutableStateOf(false) }
    Box(
        Modifier
            .offset {
                map.cameraMoves
                val (x, y) = map.screenLocation(Coordinates(at[1], at[0])) ?: (-1000f to -1000f)
                IntOffset((x - half).roundToInt(), (y - half).roundToInt())
            }
            .size(hit)
            .pointerInput(Unit) { detectTapGestures { tap?.invoke() } }
            .pointerInput(Unit) {
                var position = Offset.Zero
                var last: Position? = null
                detectDragGestures(
                    onDragStart = { start ->
                        held = true
                        tools.grab()
                        val (x, y) = map.screenLocation(Coordinates(current[1], current[0])) ?: return@detectDragGestures
                        position = Offset(x, y) + (start - Offset(half, half))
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
    androidx.compose.runtime.LaunchedEffect(mark.id) { focus.requestFocus() }
}

/** The floating tool bar above the sheet, with its hint, and Undo with Redo or Done at its end. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CanvasToolbar(tools: CanvasTools, model: CanvasEditorModel, modifier: Modifier = Modifier) {
    val armed = model.drawing.tool
    model.historyVersion
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val hint = armed?.takeIf { it !in setOf("pin", "erase") && model.drawing.positions.isEmpty() && tools.stroke.isEmpty() }
        if (hint != null) {
            val text = t("canvases.toolbar.tapHints.$hint")
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        HorizontalFloatingToolbar(expanded = true) {
            SLOTS.forEachIndexed { index, slot ->
                val tool = if (armed != null && armed in slot.tools) armed else tools.slotTool(index)
                ToolButton(tools, slot, tool, selected = armed == tool)
            }
            IconButton(onClick = { model.undo() }, enabled = model.history.canUndo) {
                Icon(painterResource(R.drawable.ic_undo), contentDescription = t("canvases.toolbar.undoEdit"))
            }
            if (tools.drawingInProgress && armed !in TOOL_AUTOCOMPLETES) {
                FilledIconButton(onClick = tools::finish, enabled = tools.canFinish) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = t("general.done"))
                }
            } else {
                IconButton(onClick = { model.redo() }, enabled = model.history.canRedo) {
                    Icon(painterResource(R.drawable.ic_redo), contentDescription = t("canvases.toolbar.redoEdit"))
                }
            }
        }
    }
}

@Composable
private fun ToolButton(tools: CanvasTools, slot: ToolSlot, tool: String, selected: Boolean) {
    var menu by remember { mutableStateOf(false) }
    val name = t("canvases.toolbar.tools.$tool")
    Box {
        IconToggleButton(
            checked = selected,
            onCheckedChange = { if (slot.tools.size > 1 && selected) menu = true else tools.arm(tool) },
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .semantics { contentDescription = name }
                .pointerInput(slot) { detectTapGestures(onLongPress = { if (slot.tools.size > 1) menu = true }) },
        ) {
            LucideIcon(TOOL_ICONS[tool] ?: "MapPin", 20.dp, tint = LocalContentColor.current)
        }
        if (slot.tools.size > 1) Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).size(4.dp)
                .background(LocalContentColor.current.copy(alpha = 0.6f), RoundedCornerShape(topStart = 4.dp)),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            slot.tools.forEach { option ->
                DropdownMenuItem(
                    text = { Text(t("canvases.toolbar.tools.$option")) },
                    leadingIcon = { LucideIcon(TOOL_ICONS[option] ?: "MapPin", 20.dp, tint = LocalContentColor.current) },
                    onClick = {
                        menu = false
                        tools.arm(option)
                    },
                )
            }
        }
    }
}
