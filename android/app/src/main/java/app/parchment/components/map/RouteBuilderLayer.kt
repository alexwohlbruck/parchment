package app.parchment.components.map

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.directions.getTravelModeCaseColor
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.library.STRAIGHT
import app.parchment.lib.library.splitLegs
import app.parchment.stores.library.LayerPreviewStore
import app.parchment.stores.library.RouteBuilderState
import app.parchment.types.Coordinates
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import app.parchment.lib.library.routeArrowPieces
import app.parchment.lib.library.segmentGeometry
import kotlin.math.roundToInt

// The route builder on the map (`route-builder-layer.ts`): the line as style layers, straight legs dashed; the
// handles as views over the map so a drag never round-trips through the style. Taps on the map add points (the
// builder claims `onToolTap`); a handle's tap opens its menu, its drag moves it; a leg's midpoint handle pulls out a
// via-point, where the web drags the line itself.

private const val SOURCE = "route-builder-edit-line"
private const val CASE_LAYER = "route-builder-edit-line-case"
private const val LINE_LAYER = "route-builder-edit-line-main"
private const val STRAIGHT_LAYER = "route-builder-edit-line-straight"
private const val ARROWS = "route-builder-edit"
private val HIT = 44.dp



/** One piece per leg when the path's legs match the points, so straight legs can be drawn apart. */
private fun legs(state: RouteBuilderState): List<Pair<List<List<Double>>, Boolean>> {
    val waypoints = state.waypoints
    if (waypoints.size < 2) return emptyList()
    val segments = state.path?.segments.orEmpty()
    val straight = waypoints.drop(1).map { it.pathMode == STRAIGHT }
    if (segments.size == waypoints.size - 1) {
        return segments.mapIndexed { i, segment -> segmentGeometry(segment) to straight[i] }
    }
    if (state.path == null) return waypoints.zipWithNext { a, b -> listOf(listOf(a.lng, a.lat), listOf(b.lng, b.lat)) }.zip(straight)
    return listOf(state.geometry to false)
}

/** Draws the builder's line after every style load and change, and removes it when the builder closes. */
@Composable
internal fun RouteBuilderLineEffect(state: MapCanvasState) {
    val builder by LocalAppContainer.current.routeBuilderStore.state.collectAsStateWithLifecycle()
    val drawn = if (builder.active) legs(builder) else emptyList()
    val arrows = if (builder.active) routeArrowPieces(builder.path?.segments.orEmpty().map(::segmentGeometry), builder.waypoints, builder.geometry) else emptyList()
    LaunchedEffect(state.loadedStyle, drawn, arrows, builder.mode) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.clearRouteArrows(ARROWS)
        listOf(STRAIGHT_LAYER, LINE_LAYER, CASE_LAYER).forEach(style::removeLayer)
        if (drawn.isEmpty()) return@LaunchedEffect run {
            style.removeSource(SOURCE)
            state.routeLinesDrawn++
        }
        val features = FeatureCollection.fromFeatures(drawn.filter { it.first.size >= 2 }.map { (leg, straight) ->
            Feature.fromGeometry(LineString.fromLngLats(leg.map { Point.fromLngLat(it[0], it[1]) })).apply { addBooleanProperty("straight", straight) }
        })
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(features) ?: style.addSource(GeoJsonSource(SOURCE, features))
        val color = getTravelModeColor(builder.mode)
        style.ensureLayer(line(CASE_LAYER, getTravelModeCaseColor(builder.mode), 8f))
        style.ensureLayer(line(LINE_LAYER, color, 5f).withFilter(Expression.neq(Expression.get("straight"), Expression.literal(true))))
        style.ensureLayer(line(STRAIGHT_LAYER, color, 5f).withFilter(Expression.eq(Expression.get("straight"), Expression.literal(true)))
            .withProperties(PropertyFactory.lineDasharray(arrayOf(1.2f, 0.8f)), PropertyFactory.lineCap(Property.LINE_CAP_BUTT)))
        style.drawRouteArrows(ARROWS, arrows, ROUTE_ARROWS_BELOW)
        state.routeLinesDrawn++
    }
}

private fun line(id: String, color: String, width: Float) = LineLayer(id, SOURCE).withProperties(
    PropertyFactory.lineColor(color),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
)

/** The layer editor's draft under the preview ids; a draft the engine rejects says why and leaves the last good one. */
@Composable
internal fun LayerPreviewEffect(state: MapCanvasState) {
    val store = LocalAppContainer.current.layerPreviewStore
    val preview by store.preview.collectAsStateWithLifecycle()
    var drawn by remember { mutableStateOf<app.parchment.stores.library.LayerPreview?>(null) }
    LaunchedEffect(store) { store.fits.collect { state.fitBounds(it, maxZoom = 22.0) } }
    LaunchedEffect(state.loadedStyle, preview) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        fun clear() {
            style.removeLayer(LayerPreviewStore.LAYER_ID)
            style.removeSource(LayerPreviewStore.SOURCE_ID)
        }
        fun add(next: app.parchment.stores.library.LayerPreview): String? {
            style.addSourceFromJson(LayerPreviewStore.SOURCE_ID, next.source.toString()).error?.let { return it }
            return style.addLayerFromJson(next.layer.toString(), style.slotAnchors()["route"]?.takeIf { style.getLayer(it) != null }).error
        }
        clear()
        val next = preview ?: return@LaunchedEffect run { drawn = null }
        val error = add(next)
        if (error == null) {
            drawn = next
            store.error.value = null
            return@LaunchedEffect
        }
        Log.w("LayerPreview", error)
        clear()
        store.error.value = error
        drawn?.let { if (add(it) != null) clear() }
    }
}

/** The builder's handles: start, numbered points, finish, turnarounds, and each leg's midpoint. */
@Composable
fun RouteBuilderOverlay(canvas: MapCanvasState) {
    val store = LocalAppContainer.current.routeBuilderStore
    val state by store.state.collectAsStateWithLifecycle()
    NeedsMapLibre(canvas, state.active)
    if (!state.active) return
    val waypoints = state.waypoints
    val legs = remember(state.geometry, waypoints) { splitLegs(state.geometry, waypoints) }
    legs.forEachIndexed { leg, line ->
        if (line.size < 2) return@forEachIndexed
        val mid = line[line.size / 2].takeIf { line.size > 2 } ?: listOf((line[0][0] + line[1][0]) / 2, (line[0][1] + line[1][1]) / 2)
        Handle(canvas, Coordinates(mid[1], mid[0]), HandleKind.Midpoint, t("library.routeBuilder.point.numbered", mapOf("n" to leg + 2)), emptyList(),
            onDrop = { at -> store.insert(at, leg + 1) })
    }
    val turns = state.turnarounds.toSet()
    waypoints.forEachIndexed { index, w ->
        if (state.closedLoop && index == waypoints.lastIndex) return@forEachIndexed
        val kind = when {
            index == 0 -> HandleKind.Start
            index == waypoints.lastIndex -> HandleKind.Finish
            index in turns -> HandleKind.Turnaround
            else -> HandleKind.Numbered(index + 1)
        }
        val label = w.name?.takeIf { it.isNotEmpty() } ?: when (kind) {
            HandleKind.Start -> t("library.routeBuilder.point.start")
            HandleKind.Finish -> t("library.routeBuilder.point.finish")
            else -> t("library.routeBuilder.point.numbered", mapOf("n" to index + 1))
        }
        val actions = buildList {
            if (state.closedLoop && index > 0 && index < waypoints.lastIndex) add(t("library.routeBuilder.point.startHere") to { store.startLoop(index) })
            if (index > 0) {
                val straight = w.pathMode == STRAIGHT
                add(t(if (straight) "library.routeBuilder.point.roadsToHere" else "library.routeBuilder.point.straightToHere") to { store.setLegStraight(index, !straight) })
            }
            add(t("library.routeBuilder.point.remove") to { store.remove(index) })
        }
        Handle(canvas, Coordinates(w.lat, w.lng), kind, label, actions, onDrop = { at -> store.move(index, at) })
    }
}

private sealed interface HandleKind {
    data object Start : HandleKind
    data object Finish : HandleKind
    data object Turnaround : HandleKind
    data object Midpoint : HandleKind
    data class Numbered(val n: Int) : HandleKind
}

/** A 44 dp touch area around the handle; a tap opens its menu, a drag moves it and drops on release. */
@Composable
private fun Handle(canvas: MapCanvasState, point: Coordinates, kind: HandleKind, label: String, actions: List<Pair<String, () -> Unit>>,
                   onDrop: (Coordinates) -> Unit) {
    val half = with(LocalDensity.current) { HIT.toPx() / 2 }
    val haptics = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var dragAt by remember { mutableStateOf<Coordinates?>(null) }
    val currentPoint by rememberUpdatedState(point)
    val currentDrop by rememberUpdatedState(onDrop)
    val shown = dragAt ?: point
    val removeLabel = actions.lastOrNull()
    Box(
        Modifier
            .offset {
                canvas.cameraMoves
                val (x, y) = canvas.screenLocation(shown) ?: (-1000f to -1000f)
                IntOffset((x - half).roundToInt(), (y - half).roundToInt())
            }
            .size(HIT)
            .semantics {
                contentDescription = label
                customActions = actions.map { (name, run) -> CustomAccessibilityAction(name) { run(); true } }
            }
            .pointerInput(kind) { if (kind != HandleKind.Midpoint) detectTapGestures { menu = true } }
            .pointerInput(Unit) {
                var position = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        val (x, y) = canvas.screenLocation(currentPoint) ?: return@detectDragGestures
                        position = Offset(x, y) + (start - Offset(half, half))
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        position += amount
                        canvas.coordinatesAt(position.x, position.y)?.let { dragAt = it }
                    },
                    onDragEnd = {
                        dragAt?.let(currentDrop)
                        dragAt = null
                    },
                    onDragCancel = { dragAt = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        HandleDot(kind, held = dragAt != null)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            actions.forEach { (name, run) ->
                val destructive = name == removeLabel?.first
                DropdownMenuItem(
                    text = { Text(name, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified) },
                    onClick = {
                        menu = false
                        run()
                    },
                )
            }
        }
    }
}

@Composable
private fun HandleDot(kind: HandleKind, held: Boolean) {
    val accent = Color(PaletteHue.Cobalt.shade(500))
    val scale = Modifier.scale(if (held) 1.25f else 1f)
    when (kind) {
        HandleKind.Start -> Disc(20.dp, accent, Color.White, 2.dp, scale) { Box(Modifier.size(6.dp).background(Color.White, CircleShape)) }
        HandleKind.Finish -> Disc(20.dp, Color.White, accent, 3.dp, scale) { Box(Modifier.size(6.dp).background(accent, CircleShape)) }
        HandleKind.Turnaround -> Disc(24.dp, Color.White, accent, 2.dp, scale) { LucideIcon("CornerUpLeft", 13.dp, tint = accent) }
        HandleKind.Midpoint -> Disc(12.dp, Color.White.copy(alpha = 0.95f), accent, 1.5.dp, scale) {}
        is HandleKind.Numbered -> Disc(18.dp, accent, Color.White, 2.dp, scale) {
            Text("${kind.n}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Disc(size: Dp, fill: Color, ring: Color, ringWidth: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.size(size).shadow(2.dp, CircleShape).background(fill, CircleShape).border(ringWidth, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) { content() }
}
