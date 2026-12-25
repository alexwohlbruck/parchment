package app.parchment.components.library.canvas.editor

import app.parchment.lib.canvas.CrosshairAction
import app.parchment.lib.map.interaction.PlacementMode

import android.graphics.PointF
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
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
import androidx.compose.runtime.mutableIntStateOf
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
import app.parchment.lib.canvas.canvasIsochrone
import app.parchment.lib.canvas.canvasRouted
import app.parchment.lib.canvas.translateAnnotation
import app.parchment.lib.canvas.with
import app.parchment.lib.directions.SnappedPath
import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.lib.isochrone.MIN_CONTOUR_MINUTES
import app.parchment.lib.isochrone.maxMinutesForMode
import app.parchment.types.Coordinates
import app.parchment.types.IsochroneMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val CLOSE_DP = 22f
private const val ERASE_BOX_DP = 44f
private val GUIDE = Color(0xFF6B7280)
private const val SEGMENT_DEGREES = 0.002
private const val LIFT_BOX_DP = 32f
private const val LIFT_SLOP_DP = 8f

private val ENGINE_TOOLS = setOf("route", "isochrone")

/** The web's single-key shortcuts. */
private val TOOL_KEYS = mapOf(
    KeyEvent.KEYCODE_P to "pin", KeyEvent.KEYCODE_L to "line", KeyEvent.KEYCODE_R to "route", KeyEvent.KEYCODE_O to "polygon",
    KeyEvent.KEYCODE_E to "rectangle", KeyEvent.KEYCODE_I to "circle", KeyEvent.KEYCODE_T to "isochrone", KeyEvent.KEYCODE_D to "doodle",
    KeyEvent.KEYCODE_X to "erase", KeyEvent.KEYCODE_A to "text", KeyEvent.KEYCODE_N to "note",
)

/** A handle mid-drag: which mark (or the draft), which node, and where the finger is. */
private data class HandleDrag(val markId: String?, val node: AnnotationNode, val inserting: Int?, val at: Position)

/** A selected mark held by a long press: where it was picked up, where the finger is now, and whether it has moved. */
private data class Lift(val markId: String, val from: Position, val at: Position, val down: Offset, val moved: Boolean = false)

/** The engine calls Route and Travel time make (17d), and where their failures are reported. */
class CanvasEngines(
    val snap: suspend (waypoints: List<Position>, mode: String) -> SnappedPath?,
    val reach: suspend (origin: Position, mode: IsochroneMode, minutes: Int) -> List<IsochroneBand>,
    val error: (key: String) -> Unit,
)

/** What a mark's long-press menu does beyond the tools themselves. */
class MarkMenuActions(val select: (String) -> Unit, val rename: (String) -> Unit, val zoomTo: (String) -> Unit)

/**
 * `useCanvasAnnotations` and `useAnnotationEditing` for touch: arming tools, placing points, committing marks, erasing,
 * dragging handles and lifting marks on the overlay (the mark held out of the style meanwhile), typing text on the map,
 * and the Route and Travel time engine calls.
 */
@Stable
class CanvasTools(
    private val model: CanvasEditorModel,
    private val map: MapCanvasState,
    private val scope: CoroutineScope,
    private val engines: CanvasEngines,
    private val view: () -> View?,
) {
    private val remembered = mutableMapOf<Int, String>()
    var typing by mutableStateOf<String?>(null)
    private var drag by mutableStateOf<HandleDrag?>(null)
    private var lift by mutableStateOf<Lift?>(null)
    var deletePoint by mutableStateOf<Pair<String, Int>?>(null)
    var markMenu by mutableStateOf<Pair<String, Offset>?>(null)
    val stroke = mutableStateListOf<Position>()
    var destination: String? = null
    var menuActions: MarkMenuActions? = null

    var canRoute by mutableStateOf(false)
    var routeMode by mutableStateOf("walking")
        private set
    var isochroneMode by mutableStateOf(IsochroneMode.Walk)
        private set
    var isochroneMinutes by mutableIntStateOf(15)
        private set
    private var drafting: Job? = null
    private val refetches = mutableMapOf<String, Job>()
    var pending by mutableStateOf(false)
        private set

    val armed: String? get() = model.drawing.tool
    val suppressed: String? get() = drag?.markId ?: lift?.takeIf { it.moved }?.markId
    val lifted: Boolean get() = lift != null

    private fun haptic(constant: Int) {
        view()?.performHapticFeedback(constant)
    }

    fun slotTool(index: Int): String = remembered[index]?.takeIf { canRoute || it !in ENGINE_TOOLS } ?: TOOL_SLOTS[index].first()

    fun arm(tool: String?) {
        if (tool == armed) return disarm()
        if (tool in ENGINE_TOOLS && !canRoute) return
        TOOL_SLOTS.indexOfFirst { tool in it }.takeIf { it >= 0 }?.let { remembered[it] = tool!! }
        cancelDraft()
        model.setDrawingState(DrawingState(tool), record = false)
        model.history.checkpoint()
        applyGestures()
    }

    fun disarm() {
        cancelDraft()
        model.setDrawingState(DrawingState(), record = false)
        stroke.clear()
        applyGestures()
    }

    fun applyGestures() {
        val tool = armed
        map.setGestures(scroll = tool != "doodle" && lift == null, doubleTap = tool == null && lift == null)
    }

    private fun style(tool: String): Map<String, kotlinx.serialization.json.JsonElement> = model.styles[tool].orEmpty()

    private fun commit(tool: String, positions: List<Position>, routed: JsonObject? = null, isochrone: JsonObject? = null) {
        var annotation = createAnnotation(tool, positions, style(tool), routed)
        if (isochrone != null) annotation = CanvasAnnotation(annotation.json.with("isochrone", isochrone))
        model.setDrawingState(DrawingState(tool), record = false)
        model.edit(addAnnotation(model.body, annotation.json, destination))
        model.freshId = annotation.id
        model.selectedId = annotation.id
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        if (tool == "text" || tool == "note") typing = annotation.id
    }

    private fun position(c: Coordinates): Position = listOf(c.lng, c.lat)

    private fun screen(p: Position): Offset? = map.screenLocation(Coordinates(p[1], p[0]))?.let { (x, y) -> Offset(x, y) }

    private fun markAt(point: PointF, boxDp: Float): String? {
        val prefix = scopedId(CanvasRenderKey.EDITOR, model.id, "annotations:")
        return map.featuresAt(point, prefix, boxDp).firstNotNullOfOrNull { f -> f.takeIf { it.hasProperty("id") }?.getStringProperty("id") }
    }

    /** A tap on the map with a tool armed; false leaves it to selecting and inspecting. */
    fun tap(at: Coordinates, point: PointF): Boolean {
        val tool = armed ?: return false
        if (tool == "erase") {
            erase(point)
            return true
        }
        if (tool == "doodle") return true
        if (tool == "isochrone") {
            if (pending && model.drawing.positions.isNotEmpty()) return true
            model.setDrawingState(model.drawing.copy(positions = listOf(position(at)), isochrone = null))
            haptic(HapticFeedbackConstants.CLOCK_TICK)
            reachDraft()
            return true
        }
        val positions = model.drawing.positions
        when (val step = drawStep(tool, positions, position(at), closesAt(point.x, point.y))) {
            is DrawStep.Commit -> commit(tool, step.positions)
            is DrawStep.Continue -> {
                model.setDrawingState(model.drawing.copy(positions = step.positions))
                haptic(HapticFeedbackConstants.CLOCK_TICK)
                if (tool == "route") snapDraft()
            }
        }
        return true
    }

    /** A tap here would close the polygon on its first point. */
    private fun closesAt(x: Float, y: Float): Boolean {
        val positions = model.drawing.positions
        return armed == "polygon" && positions.size >= 3 && screen(positions[0])?.let { hypot(it.x - x, it.y - y) <= CLOSE_DP * map.density } == true
    }

    /** Touch aims the armed tool with the crosshair and Add point; Doodle draws and Erase takes marks away. */
    val placesByCrosshair: Boolean
        get() = armed.let { it != null && it != "doodle" && it != "erase" } && map.placement == PlacementMode.Crosshair && typing == null

    /** What Add point would do with the crosshair at [aim], while touch places the armed tool's points. */
    fun crosshairAction(aim: Offset): CrosshairAction? {
        val tool = armed ?: return null
        if (!placesByCrosshair) return null
        return app.parchment.lib.canvas.crosshairAction(tool, model.drawing.positions.size, closesAt(aim.x, aim.y))
    }

    /** A tap on a placed point other than the first adds a point there, as a tap on the map would. */
    fun tapAt(screen: Offset) {
        val at = map.coordinatesAt(screen.x, screen.y) ?: return
        tap(at, PointF(screen.x, screen.y))
    }

    private fun erase(point: PointF) {
        val id = markAt(point, ERASE_BOX_DP) ?: return
        if (model.selectedId == id) model.selectedId = null
        model.edit(removeAnnotation(model.body, id))
        haptic(HapticFeedbackConstants.CONFIRM)
    }

    /** The shape in progress has enough points to keep. */
    val canFinish: Boolean get() = armed?.let { tool -> tool !in TOOL_AUTOCOMPLETES && tool != "isochrone" && model.drawing.positions.size >= (TOOL_MINIMUM[tool] ?: 1) } == true
    val drawingInProgress: Boolean get() = model.drawing.positions.isNotEmpty()

    fun finish() {
        val tool = armed ?: return
        if (!canFinish) return
        cancelDraft()
        commit(tool, model.drawing.positions, routed = model.drawing.routed.takeIf { tool == "route" })
        haptic(HapticFeedbackConstants.CONFIRM)
    }

    fun undo() {
        cancelDraft()
        model.undo()
        if (armed == "route" && model.drawing.positions.size >= 2 && model.drawing.routed == null) snapDraft()
    }

    fun redo() {
        cancelDraft()
        model.redo()
    }

    fun chooseRouteMode(mode: String) {
        routeMode = mode
        if (armed == "route") snapDraft()
    }

    fun setReach(mode: IsochroneMode, minutes: Int) {
        isochroneMode = mode
        isochroneMinutes = minutes.coerceIn(MIN_CONTOUR_MINUTES, maxMinutesForMode(mode))
        if (armed == "isochrone" && model.drawing.positions.isNotEmpty()) reachDraft()
    }

    private fun cancelDraft() {
        drafting?.cancel()
        drafting = null
        pending = false
    }

    /** Snaps the route in progress through its waypoints; a newer ask supersedes it, and a miss keeps the last path. */
    private fun snapDraft() {
        cancelDraft()
        val waypoints = model.drawing.positions
        if (waypoints.size < 2) {
            if (model.drawing.routed != null) model.setDrawingState(model.drawing.copy(routed = null), record = false)
            return
        }
        val mode = routeMode
        pending = true
        drafting = scope.launch {
            val path = runCatching { engines.snap(waypoints, mode) }.getOrNull()
            pending = false
            if (path == null || armed != "route" || model.drawing.positions != waypoints) return@launch
            model.setDrawingState(model.drawing.copy(routed = canvasRouted(path.geometry, mode, path.distance, path.duration)), record = false)
        }
    }

    /** Asks how far the origin reaches; the answer commits the mark, and a failure drops the origin. */
    private fun reachDraft() {
        cancelDraft()
        val origin = model.drawing.positions.firstOrNull() ?: return
        val mode = isochroneMode
        val minutes = isochroneMinutes
        pending = true
        drafting = scope.launch {
            val result = runCatching { engines.reach(origin, mode, minutes) }
            pending = false
            if (armed != "isochrone" || model.drawing.positions.firstOrNull() != origin) return@launch
            val isochrone = result.getOrNull()?.let { canvasIsochrone(it, mode.id, minutes) }
            if (isochrone == null) {
                model.setDrawingState(model.drawing.copy(positions = emptyList()), record = false)
                engines.error(if (result.isSuccess) "isochrone.unreachable" else "isochrone.errorGeneric")
                return@launch
            }
            commit("isochrone", listOf(origin), isochrone = isochrone)
        }
    }

    /** After a reshape: a route re-snaps in its own mode, a travel-time area asks again for its new origin. */
    private fun refetch(mark: CanvasAnnotation) {
        val routed = mark.routed
        val isochrone = mark.isochrone
        if (mark.tool == "route") {
            val mode = (routed?.get("mode") as? JsonPrimitive)?.content ?: "walking"
            refetches.remove(mark.id)?.cancel()
            refetches[mark.id] = scope.launch {
                val path = runCatching { engines.snap(mark.positions, mode) }.getOrNull() ?: return@launch
                model.edit(patchAnnotation(model.body, mark.id, mapOf("routed" to canvasRouted(path.geometry, mode, path.distance, path.duration))))
            }
        } else if (mark.tool == "isochrone" && isochrone != null) {
            val mode = IsochroneMode.entries.firstOrNull { it.id == (isochrone["mode"] as? JsonPrimitive)?.content } ?: IsochroneMode.Walk
            val minutes = (isochrone["minutes"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: 15
            val origin = mark.positions.firstOrNull() ?: return
            refetches.remove(mark.id)?.cancel()
            refetches[mark.id] = scope.launch {
                val bands = runCatching { engines.reach(origin, mode, minutes) }.getOrNull() ?: return@launch
                val geometry = canvasIsochrone(bands, mode.id, minutes)?.get("geometry") ?: return@launch
                val current = model.body.annotations.firstOrNull { it.id == mark.id }?.isochrone ?: return@launch
                model.edit(patchAnnotation(model.body, mark.id, mapOf("isochrone" to current.with("geometry", geometry))))
            }
        }
    }

    /** Raw touches: Doodle strokes with one finger, and a lifted mark following the finger. */
    fun touch(event: MotionEvent) {
        lift?.let { held ->
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val moved = held.moved || hypot(event.x - held.down.x, event.y - held.down.y) > LIFT_SLOP_DP * map.density
                    val at = map.coordinatesAt(event.x, event.y)?.let(::position) ?: held.at
                    lift = held.copy(at = at, moved = moved)
                }
                MotionEvent.ACTION_UP -> drop(held)
                MotionEvent.ACTION_CANCEL -> {
                    lift = null
                    applyGestures()
                }
            }
            return
        }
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

    /**
     * A long press with nothing armed: on the selected mark it lifts it to follow the finger, and a press that never moves
     * opens its menu instead. Any other mark is selected and gets its menu.
     */
    fun longPress(at: Coordinates, point: PointF): Boolean {
        if (armed != null || typing != null) return false
        val id = markAt(point, LIFT_BOX_DP) ?: return false
        haptic(HapticFeedbackConstants.LONG_PRESS)
        if (model.selectedId != id) {
            menuActions?.select?.invoke(id)
            markMenu = id to Offset(point.x, point.y)
            return true
        }
        lift = Lift(id, position(at), position(at), Offset(point.x, point.y))
        applyGestures()
        return true
    }

    private fun drop(held: Lift) {
        lift = null
        applyGestures()
        if (!held.moved) {
            markMenu = held.markId to held.down
            return
        }
        val mark = model.body.annotations.firstOrNull { it.id == held.markId } ?: return
        model.edit(patchAnnotation(model.body, mark.id, translateAnnotation(mark, held.from, held.at)))
        model.history.checkpoint()
        model.body.annotations.firstOrNull { it.id == mark.id }?.let { if (it.tool == "isochrone") refetch(it) }
    }

    /** Hardware keys: the tool shortcuts, Ctrl+Z and Ctrl+Shift+Z, Return for Done, Delete for the selected mark. */
    fun key(event: KeyEvent, back: () -> Boolean): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || typing != null) return false
        val ctrl = event.isCtrlPressed || event.isMetaPressed
        when {
            ctrl && event.keyCode == KeyEvent.KEYCODE_Z -> if (event.isShiftPressed) redo() else undo()
            ctrl && event.keyCode == KeyEvent.KEYCODE_Y -> redo()
            ctrl || event.isAltPressed -> return false
            event.keyCode == KeyEvent.KEYCODE_ESCAPE -> return back()
            event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (!canFinish) return false
                finish()
            }
            event.keyCode == KeyEvent.KEYCODE_DEL || event.keyCode == KeyEvent.KEYCODE_FORWARD_DEL -> {
                val id = model.selectedId?.takeIf { armed == null && model.body.annotations.any { m -> m.id == it } } ?: return false
                model.selectedId = null
                model.edit(removeAnnotation(model.body, id))
            }
            event.keyCode in TOOL_KEYS -> arm(TOOL_KEYS.getValue(event.keyCode))
            else -> return false
        }
        return true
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
            if (armed == "route") snapDraft()
            return
        }
        val mark = model.body.annotations.firstOrNull { it.id == held.markId } ?: return
        val patch = if (held.inserting != null) insertNode(mark, held.inserting, at) else moveNode(mark, held.node, at)
        model.edit(patchAnnotation(model.body, mark.id, patch))
        model.history.checkpoint()
        model.body.annotations.firstOrNull { it.id == mark.id }?.let(::refetch)
    }

    fun removePoint() {
        val (id, index) = deletePoint ?: return
        deletePoint = null
        val mark = model.body.annotations.firstOrNull { it.id == id } ?: return
        removeNode(mark, index)?.let {
            model.edit(patchAnnotation(model.body, id, it))
            haptic(HapticFeedbackConstants.CONFIRM)
            model.body.annotations.firstOrNull { m -> m.id == id }?.let(::refetch)
        }
    }

    fun removeMark(id: String) {
        if (model.selectedId == id) model.selectedId = null
        model.edit(removeAnnotation(model.body, id))
        haptic(HapticFeedbackConstants.CONFIRM)
    }

    /** The mark being reshaped or carried as it looks right now, for the overlay. */
    fun liveMark(): CanvasAnnotation? {
        lift?.takeIf { it.moved }?.let { held ->
            val mark = model.body.annotations.firstOrNull { it.id == held.markId } ?: return null
            return CanvasAnnotation(mark.json.patched(translateAnnotation(mark, held.from, held.at)))
        }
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
