package app.parchment.views.library.canvas

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.library.canvas.editor.CanvasLegendCard
import app.parchment.components.library.canvas.editor.FeatureCallout
import app.parchment.components.library.canvas.editor.LAYER_GLYPHS
import app.parchment.components.library.canvas.editor.TOOL_GLYPHS
import app.parchment.components.library.collections.Loading
import app.parchment.components.map.CanvasRenderKey
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.DEFAULT_ANNOTATION_COLOR
import app.parchment.lib.canvas.DEFAULT_NOTE_COLOR
import app.parchment.lib.canvas.INSPECTABLE_KINDS
import app.parchment.lib.canvas.InspectedFeature
import app.parchment.lib.canvas.annotationBounds
import app.parchment.lib.canvas.canvasLayerForMapLayer
import app.parchment.lib.canvas.canvasStack
import app.parchment.lib.canvas.datastyle.dataLegend
import app.parchment.lib.canvas.datastyle.visibleDataLayers
import app.parchment.lib.canvas.inspectFeature
import app.parchment.lib.canvas.isTextTool
import app.parchment.lib.canvas.openCanvasBody
import app.parchment.lib.canvas.render.RenderableCanvas
import app.parchment.lib.canvas.render.scopedId
import app.parchment.lib.canvas.StackAnnotation
import app.parchment.lib.canvas.StackLayer
import app.parchment.lib.canvas.stackDrawOrder
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.types.SavedCanvas
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private const val LEGEND_FOLDED = "parchment-canvas-legend-collapsed"

private data class Callout(val at: Coordinates, val feature: InspectedFeature, val title: String)

/** `PublicCanvas.vue`: a shareable canvas opened from its `/c/` link, signed in or out, drawn but not edited. */
@Composable
fun PublicCanvas(route: Route.CanvasPublic) {
    val container = LocalAppContainer.current
    var loading by remember(route.token) { mutableStateOf(true) }
    var canvas by remember(route.token) { mutableStateOf<SavedCanvas?>(null) }
    LaunchedEffect(route.token) {
        val server = container.publicLinkServer ?: container.serverStore.selected.value
        canvas = runCatching { container.publicLinksService.canvas(server, route.token) }.onFailure { Log.w("PublicCanvas", "Couldn't open the link", it) }.getOrNull()?.canvas
        loading = false
    }
    val shown = canvas
    when {
        loading -> Loading()
        shown?.body == null -> EmptyState(t("canvases.public.gone.title"), t("canvases.public.gone.description")) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null)
        }
        else -> Viewer(shown, remember(shown.id) { openCanvasBody(shown.body) })
    }
}

@Composable
private fun Viewer(canvas: SavedCanvas, body: CanvasBody) {
    val container = LocalAppContainer.current
    val strings = container.strings
    val map = LocalMapCanvasState.current
    val prefs = LocalContext.current.getSharedPreferences("canvas", android.content.Context.MODE_PRIVATE)
    var callout by remember { mutableStateOf<Callout?>(null) }
    val compact = !LocalLayoutMode.current.wide
    var legendFolded by remember { mutableStateOf(prefs.getBoolean(LEGEND_FOLDED, compact)) }

    DisposableEffect(canvas.id) {
        map.drawCanvases(CanvasRenderKey.PUBLIC, listOf(RenderableCanvas(canvas.id, body)))
        onDispose {
            map.drawCanvases(CanvasRenderKey.PUBLIC, emptyList())
            map.mapOverlay = null
        }
    }
    LaunchedEffect(canvas.id) {
        snapshotFlow { map.isStyleLoaded && !map.isMoving }.first { it }
        frameBody(map, body)
    }
    fun openMark(mark: CanvasAnnotation) {
        annotationBounds(mark)?.let { frameBounds(map, it) }
        val label = mark.label?.takeIf { it.isNotEmpty() }
        val at = mark.positions.firstOrNull()
        callout = if (label == null || isTextTool(mark.tool) || at == null) null
        else Callout(Coordinates(at[1], at[0]), InspectedFeature(strings.t("canvases.toolbar.tools.${mark.tool}"), emptyList()), label)
    }
    DisposableEffect(canvas.id) {
        map.onCanvasTap = tap@{ _, screen ->
            val prefix = scopedId(CanvasRenderKey.PUBLIC, canvas.id, "")
            val markId = map.featuresAt(screen, "${prefix}annotations:").firstNotNullOfOrNull { f -> f.takeIf { it.hasProperty("id") }?.getStringProperty("id") }
            body.annotations.firstOrNull { it.id == markId }?.let {
                openMark(it)
                return@tap true
            }
            val layers = body.layers.filter { it.kind in INSPECTABLE_KINDS }
            val hit = map.layeredFeaturesAt(screen, prefix).firstNotNullOfOrNull { (layerId, feature) -> canvasLayerForMapLayer(layerId, prefix, layers)?.let { it to feature } }
            val point = map.coordinatesAt(screen.x, screen.y)
            if (hit == null || point == null) {
                callout = null
                return@tap false
            }
            val properties = hit.second.properties()?.let { Json.parseToJsonElement(it.toString()) as? JsonObject }
            callout = Callout(point, inspectFeature(properties, Locale.getDefault(), strings.t("canvases.inspect.yes"), strings.t("canvases.inspect.no")), hit.first.name ?: "")
            true
        }
        onDispose { map.onCanvasTap = null }
    }
    val legends = visibleDataLayers(body).map { (it.name ?: "") to dataLegend(it, "#2563eb", ::themeColorHex) }
    map.mapOverlay = {
        Box(Modifier.fillMaxSize()) {
            if (legends.isNotEmpty()) CanvasLegendCard(legends, legendFolded, { legendFolded = it; prefs.edit().putBoolean(LEGEND_FOLDED, it).apply() }, Modifier.align(Alignment.TopStart))
            callout?.let { FeatureCallout(map, it.at, it.feature, it.title) { callout = null } }
        }
    }

    val order = stackDrawOrder(canvasStack(body)).filter { it.visible }.map { it.item }
    val marks = order.filterIsInstance<StackAnnotation>().map { it.annotation }.filter { it.visible && !it.label.isNullOrEmpty() }
    val layers = order.filterIsInstance<StackLayer>().map { it.layer }
    LazyColumn(Modifier.fillMaxWidth()) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 104.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                DataItemIcon(canvas.icon ?: "Map", "lucide", canvas.iconColor ?: "iris", size = ItemIconSize.Sm)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(canvas.name?.takeIf { it.isNotEmpty() } ?: t("canvases.untitled"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(canvas.description?.takeIf { it.isNotEmpty() } ?: t("canvases.public.subtitle"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val recenter = t("canvases.public.recenter")
                IconButton(onClick = { frameBody(map, body) }, modifier = Modifier.semantics { contentDescription = recenter }) {
                    LucideIcon("Scan", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (marks.isNotEmpty()) {
            item(key = "marks") { Section(t("canvases.public.marks")) }
            items(marks, key = { it.id }) { mark ->
                val color = cssColor(themeColorHex(mark.color ?: if (mark.tool == "note") DEFAULT_NOTE_COLOR else DEFAULT_ANNOTATION_COLOR))
                CompactListRow(
                    headline = { Text(mark.label.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = { Text(t("canvases.toolbar.tools.${mark.tool}")) },
                    onClick = { openMark(mark) },
                    leading = {
                        Box(Modifier.size(16.dp).background(color, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                            LucideIcon(TOOL_GLYPHS[mark.tool] ?: "MapPin", 11.dp, tint = Color.White)
                        }
                    },
                )
            }
        }
        if (layers.isNotEmpty()) {
            item(key = "layers") { Section(t("canvases.public.layers")) }
            items(layers, key = { it.id }) { layer ->
                CompactListRow(
                    headline = { Text(layer.name ?: t("canvases.layers.kinds.${layer.kind}"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = { Text(t("canvases.layers.kinds.${layer.kind}")) },
                    leading = { DataItemIcon(LAYER_GLYPHS[layer.kind] ?: "Layers", "lucide", layer.iconColor ?: "parchment", size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost) },
                )
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
}
