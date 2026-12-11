package app.parchment.views.library.canvas

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import app.parchment.components.library.canvas.editor.CanvasPlacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.canvas.CanvasDialog
import app.parchment.components.library.canvas.editor.CanvasDrawOverlay
import app.parchment.components.library.canvas.editor.CanvasEngines
import app.parchment.components.library.canvas.editor.CanvasMarkPage
import app.parchment.components.library.canvas.editor.DestinationChoice
import app.parchment.components.library.canvas.editor.EditorPage
import app.parchment.components.library.canvas.editor.MarkMenuActions
import app.parchment.components.library.canvas.editor.MarkPageActions
import app.parchment.components.ui.PanelSwitch
import app.parchment.components.library.canvas.editor.AddLayerButton
import app.parchment.components.library.canvas.editor.AddLayerMenu
import app.parchment.components.library.canvas.editor.CanvasAttributeTablePage
import app.parchment.components.library.canvas.editor.CanvasLayerSettingsPage
import app.parchment.components.library.canvas.editor.CanvasPickerPage
import app.parchment.components.library.canvas.editor.CanvasSourcesPage
import app.parchment.components.library.canvas.editor.PickerItem
import app.parchment.components.library.canvas.editor.SourcesActions
import app.parchment.lib.canvas.addImport
import app.parchment.lib.canvas.addLayer
import app.parchment.lib.canvas.borrowedLayer
import app.parchment.lib.canvas.peopleLayer
import app.parchment.lib.canvas.boundsOf
import app.parchment.lib.canvas.featureAnchor
import app.parchment.lib.canvas.geometryPositions
import app.parchment.lib.canvas.librarySourceLayer
import app.parchment.lib.geofile.GeoImportError
import app.parchment.lib.geofile.GeoImportResult
import app.parchment.lib.geofile.baseName
import kotlinx.serialization.json.JsonArray
import app.parchment.lib.canvas.groupOptions
import app.parchment.lib.canvas.TOOL_STYLE_OPTIONS
import app.parchment.lib.isochrone.contourDurations
import app.parchment.views.map.LocalSheetLower
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.parchment.components.library.canvas.editor.CanvasEditorHeader
import app.parchment.components.library.canvas.editor.CanvasToolbar
import app.parchment.components.library.canvas.editor.CanvasTools
import app.parchment.lib.canvas.adoptStyle
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import app.parchment.components.library.canvas.editor.CanvasEditorModel
import app.parchment.components.library.canvas.editor.CanvasLegendCard
import app.parchment.components.library.canvas.editor.EditorMenuActions
import app.parchment.components.library.canvas.editor.FeatureCallout
import app.parchment.components.library.canvas.editor.StackActions
import app.parchment.components.library.canvas.editor.StackDrag
import app.parchment.components.library.canvas.editor.stackItems
import app.parchment.components.library.collections.Loading
import app.parchment.components.map.CanvasRenderKey
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.themeColorHex
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.shareFile
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CANVAS_MAP_SETTING_KEYS
import app.parchment.lib.canvas.CanvasAnnotation
import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.CanvasBounds
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.INSPECTABLE_KINDS
import app.parchment.lib.canvas.InspectedFeature
import app.parchment.lib.canvas.MetricKind
import app.parchment.lib.canvas.StackGroup
import app.parchment.lib.canvas.ancestorGroups
import app.parchment.lib.canvas.annotationBounds
import app.parchment.lib.canvas.annotationMeasurement
import app.parchment.lib.canvas.canvasCollection
import app.parchment.lib.canvas.canvasContentBounds
import app.parchment.lib.canvas.canvasLayerForMapLayer
import app.parchment.lib.canvas.canvasStack
import app.parchment.lib.canvas.datastyle.dataLegend
import app.parchment.lib.canvas.datastyle.needsLegend
import app.parchment.lib.canvas.datastyle.visibleDataLayers
import app.parchment.lib.canvas.dissolveGroup
import app.parchment.lib.canvas.inspectFeature
import app.parchment.lib.canvas.moveInStack
import app.parchment.lib.canvas.openCanvasBody
import app.parchment.lib.canvas.parentGroupId
import app.parchment.lib.canvas.patchAnnotation
import app.parchment.lib.canvas.patchGroup
import app.parchment.lib.canvas.patchLayer
import app.parchment.lib.canvas.removeAnnotation
import app.parchment.lib.canvas.removeLayer
import app.parchment.lib.canvas.render.RenderableCanvas
import app.parchment.lib.canvas.render.scopedId
import app.parchment.lib.canvas.savedCamera
import app.parchment.lib.canvas.setCamera
import app.parchment.lib.canvas.setMapSettings
import app.parchment.lib.canvas.stackRows
import app.parchment.lib.canvas.addGroup
import app.parchment.lib.canvas.newGroup
import app.parchment.lib.geofile.GeoFormat
import app.parchment.lib.geofile.geoFilename
import app.parchment.lib.geofile.writeGeoFile
import app.parchment.lib.library.routeBody
import app.parchment.lib.map.MapCamera
import app.parchment.lib.measure.MeasureSystem
import app.parchment.lib.measure.formatMeasureArea
import app.parchment.lib.measure.formatMeasureDistance
import app.parchment.router.LibraryKind
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val POINT_ZOOM = 15.0
private const val LEGEND_FOLDED = "parchment-canvas-legend-collapsed"

/** A data feature's callout, at the point that was tapped. */
private data class Inspection(val at: Coordinates, val feature: InspectedFeature, val title: String)

/** `CanvasEditor.vue`: the stack in the sheet, the working copy on the map, saving itself as it goes. */
@Composable
fun CanvasEditor(route: Route.CanvasEditor) {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val canvases by store.canvases.collectAsStateWithLifecycle()
    var loading by remember(route.id) { mutableStateOf(true) }
    LaunchedEffect(route.id) {
        container.accountScope.current.first { it != null }
        launch { container.collectionsStore.refresh() }
        launch { container.routesStore.refresh() }
        store.fetch(route.id)
        loading = false
    }
    val canvas = canvases.firstOrNull { it.id == route.id }
    when {
        !loading && canvas?.body != null && !canvas.undecryptable -> Editor(route.id)
        loading -> Loading()
        else -> EmptyState(t(if (canvas == null) "canvases.notFound" else "canvases.loadFailed"), null) {
            LucideIcon("Layers", 32.dp, tint = LocalContentColor.current)
        }
    }
}

@Composable
private fun Editor(id: String) {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = container.strings
    val lowerSheet = LocalSheetLower.current
    val canvases by store.canvases.collectAsStateWithLifecycle()
    val canvas = canvases.first { it.id == id }
    val model = remember(id) {
        CanvasEditorModel(id, openCanvasBody(canvas.body), store, scope) { container.historyStore.error(strings.t("canvases.saveFailed")) }
    }
    val body = model.body
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val routes by container.routesStore.routes.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val engines by container.routingEnginesStore.engines.collectAsStateWithLifecycle()
    var inspection by remember { mutableStateOf<Inspection?>(null) }
    var details by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var page by remember(id) { mutableStateOf<EditorPage>(EditorPage.Stack) }
    var reading by remember { mutableStateOf<String?>(null) }
    val prefs = remember { context.getSharedPreferences("canvas", Context.MODE_PRIVATE) }
    val view = androidx.compose.ui.platform.LocalView.current
    val tools = remember(id) {
        CanvasTools(model, map, scope, CanvasEngines(
            snap = { waypoints, mode -> container.routeSnapping.snap(waypoints, mode) },
            reach = { origin, mode, minutes -> container.isochroneService.bands(Coordinates(origin[1], origin[0]), mode, contourDurations(minutes, 1), false).bands },
            error = { container.historyStore.error(strings.t(it)) },
        )) { view }
    }
    var legendFolded by remember { mutableStateOf(prefs.getBoolean(LEGEND_FOLDED, true)) }
    LaunchedEffect(Unit) { runCatching { container.routingEnginesStore.refresh() } }
    tools.canRoute = engines.isNotEmpty()

    DisposableEffect(id) {
        store.setEditing(id)
        onDispose {
            model.flush(container.appScope)
            map.setGestures(scroll = true, doubleTap = true)
            map.touchObserver = null
            map.onCanvasLongPress = null
            map.controlsLift = 0.dp
            store.setEditing(null)
            map.drawCanvases(CanvasRenderKey.EDITOR, emptyList())
        }
    }
    LaunchedEffect(body, model.selectedId, tools.suppressed) {
        map.drawCanvases(CanvasRenderKey.EDITOR, listOf(RenderableCanvas(id, body, model.selectedId, tools.suppressed)))
    }

    val mapSettings = body.mapSettings
    LaunchedEffect(mapSettings) { container.mapStore.applyCanvasSettings(mapSettings, CANVAS_MAP_SETTING_KEYS) }
    DisposableEffect(Unit) { onDispose { container.mapStore.applyCanvasSettings(null, CANVAS_MAP_SETTING_KEYS) } }

    LaunchedEffect(id) {
        androidx.compose.runtime.snapshotFlow { map.isStyleLoaded && !map.isMoving }.first { it }
        frameBody(map, body)
    }

    fun frame(bounds: CanvasBounds) = frameBounds(map, bounds)
    fun openFolded(entryId: String) {
        val folded = ancestorGroups(model.body, entryId).filter { g -> model.body.groups.any { it.id == g && it.collapsed } }
        if (folded.isNotEmpty()) model.edit(folded.fold(model.body) { b, g -> patchGroup(b, g, mapOf("collapsed" to JsonPrimitive(false))) })
    }
    fun openMark(markId: String, fromMap: Boolean, focusName: Boolean = false) {
        inspection = null
        model.selectedId = markId
        openFolded(markId)
        model.body.annotations.firstOrNull { it.id == markId }?.let { model.styles = adoptStyle(model.styles, it) }
        if (model.drawing.tool == null) {
            page = EditorPage.Mark(markId, focusName)
            if (fromMap) lowerSheet()
        }
    }
    fun select(entryId: String) {
        if (model.body.annotations.any { it.id == entryId }) return openMark(entryId, fromMap = false)
        model.selectedId = if (model.selectedId == entryId) null else entryId
        model.selectedId?.let(::openFolded)
    }
    fun zoomTo(markId: String) = model.body.annotations.firstOrNull { it.id == markId }?.let { annotationBounds(it)?.let(::frame) }
    fun importError(e: Throwable) {
        val key = (e as? GeoImportError)?.key ?: "failed"
        container.historyStore.error(strings.t("canvases.import.errors.$key"))
    }
    fun addImported(result: GeoImportResult) {
        val (next, _) = addImport(model.body, baseName(result.filename), result.collection, result.format.id, tools.destination)
        model.edit(next)
        page = EditorPage.Stack
        boundsOf(geometryPositions(JsonObject(mapOf("type" to JsonPrimitive("GeometryCollection"), "geometries" to JsonArray((result.collection["features"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { it["geometry"] as? JsonObject })))))?.let(::frame)
    }
    fun addLayerJson(layer: JsonObject) {
        model.edit(addLayer(model.body, layer, tools.destination))
        page = EditorPage.Stack
    }
    fun closeMark() {
        model.selectedId = null
        page = EditorPage.Stack
    }
    tools.menuActions = MarkMenuActions(
        select = { openMark(it, fromMap = true) },
        rename = { openMark(it, fromMap = true, focusName = true) },
        zoomTo = ::zoomTo,
    )

    /** Esc and back work through what's open: the menus, the tool, the callout, a page, the selection, then the editor. */
    fun back(): Boolean {
        when {
            tools.markMenu != null -> tools.markMenu = null
            tools.deletePoint != null -> tools.deletePoint = null
            model.drawing.tool != null -> tools.disarm()
            inspection != null -> inspection = null
            page is EditorPage.Mark -> closeMark()
            page != EditorPage.Stack -> page = EditorPage.Stack
            model.selectedId != null -> model.selectedId = null
            else -> return false
        }
        return true
    }
    DisposableEffect(id) {
        val unregister = container.keyShortcuts.register { event -> tools.key(event) { back() || run { navigator.back(); true } } }
        onDispose { unregister() }
    }

    val shownMark = (page as? EditorPage.Mark)?.let { p -> body.annotations.firstOrNull { it.id == p.id } }
    LaunchedEffect(shownMark == null, page) { if (page is EditorPage.Mark && shownMark == null) page = EditorPage.Stack }
    LaunchedEffect(model.selectedId) {
        val current = page
        if (current is EditorPage.Mark && model.selectedId != current.id) {
            page = model.selectedId?.takeIf { sel -> model.drawing.tool == null && model.body.annotations.any { it.id == sel } }?.let { EditorPage.Mark(it) } ?: EditorPage.Stack
        }
    }

    val tapState by rememberUpdatedState(body)
    DisposableEffect(id) {
        map.touchObserver = tools::touch
        map.onCanvasLongPress = tools::longPress
        map.onCanvasTap = tap@{ at, screen ->
            if (tools.tap(at, screen)) return@tap true
            val current = tapState
            val marks = map.featuresAt(screen, scopedId(CanvasRenderKey.EDITOR, id, "annotations:"))
            val markId = marks.firstNotNullOfOrNull { f -> f.takeIf { it.hasProperty("id") }?.getStringProperty("id") }
            if (markId != null) {
                val mark = current.annotations.firstOrNull { it.id == markId }
                if (markId == model.selectedId && mark != null && (mark.tool == "text" || mark.tool == "note")) tools.typing = markId
                else openMark(markId, fromMap = true)
                return@tap true
            }
            val prefix = scopedId(CanvasRenderKey.EDITOR, id, "")
            val layers = current.layers.filter { it.kind in INSPECTABLE_KINDS }
            val hit = map.layeredFeaturesAt(screen, prefix).firstNotNullOfOrNull { (layerId, feature) ->
                canvasLayerForMapLayer(layerId, prefix, layers)?.let { it to feature }
            }
            if (hit != null) {
                val (layer, feature) = hit
                val properties = feature.properties()?.let { Json.parseToJsonElement(it.toString()) as? JsonObject }
                val point = map.coordinatesAt(screen.x, screen.y) ?: return@tap true
                val inspected = inspectFeature(properties, Locale.getDefault(), strings.t("canvases.inspect.yes"), strings.t("canvases.inspect.no"))
                val title = if (layer.kind == "collection") strings.t("canvases.inspect.place") else layer.name ?: ""
                inspection = Inspection(point, inspected, title)
                return@tap true
            }
            inspection = null
            if (page is EditorPage.Mark) closeMark() else model.selectedId = null
            true
        }
        onDispose {
            map.onCanvasTap = null
        }
    }

    val legends = visibleDataLayers(body).filter(::needsLegend).map { (it.name ?: "") to dataLegend(it, "#2563eb", ::themeColorHex) }
    DisposableEffect(id) {
        onDispose { map.mapOverlay = null }
    }
    val destination = model.selectedId?.let { sel -> if (body.groups.any { it.id == sel }) sel else parentGroupId(body, sel) }
    tools.destination = destination
    val entries = canvasStack(body)
    val destinationChoice = DestinationChoice(groupOptions(entries), destination) { group ->
        model.selectedId = group
        group?.let(::openFolded)
    }
    var toolbarHeight by remember { mutableFloatStateOf(0f) }
    val toolbarGap = with(LocalDensity.current) { 12.dp.toPx() }
    map.mapOverlay = { sheetTop ->
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            CanvasDrawOverlay(tools, model, map)
            val height = constraints.maxHeight.toFloat()
            val shown = sheetTop() > height * 0.35f
            val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
            CanvasPlacement(tools, model, map, { statusTop }, { sheetTop() - if (shown) toolbarHeight else 0f }, height)
            val withOptions = model.drawing.tool?.let { TOOL_STYLE_OPTIONS[it].orEmpty().isNotEmpty() } == true
            androidx.compose.runtime.SideEffect { map.controlsLift = if (!shown) 0.dp else if (withOptions) 140.dp else 76.dp }
            androidx.compose.animation.AnimatedVisibility(
                visible = shown,
                enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).offset { androidx.compose.ui.unit.IntOffset(0, (sheetTop() - height).roundToInt() - 12.dp.roundToPx()) }
                    .onSizeChanged { toolbarHeight = it.height + toolbarGap },
            ) {
                CanvasToolbar(tools, model, destinationChoice)
            }
            if (legends.isNotEmpty()) CanvasLegendCard(legends, legendFolded, { legendFolded = it; prefs.edit().putBoolean(LEGEND_FOLDED, it).apply() }, Modifier.align(Alignment.TopStart))
            inspection?.let { FeatureCallout(map, it.at, it.feature, it.title) { inspection = null } }
        }
    }

    val metric = unitSystem != UnitSystem.Imperial
    val system = if (metric) MeasureSystem.Metric else MeasureSystem.Imperial
    fun layerName(layer: CanvasLayer): String = layer.name ?: when (layer.kind) {
        "library" -> library.layer(layer.layerId.orEmpty())?.name
        "collection" -> collections.firstOrNull { it.id == layer.collectionId }?.let(container.collectionsStore::displayName)
        "route" -> routes.firstOrNull { it.id == layer.routeId }?.let(container.routesStore::displayName)
        else -> null
    } ?: strings.t("canvases.layers.missing")
    fun markDetail(mark: CanvasAnnotation): String? {
        val measurement = annotationMeasurement(mark)?.let {
            if (it.kind == MetricKind.Area) formatMeasureArea(it.value, system, Locale.getDefault()) else formatMeasureDistance(it.value, system, Locale.getDefault())
        }
        val mode = (mark.routed?.get("mode") as? JsonPrimitive)?.content?.let { strings.t("directions.modes.$it") }
        return listOfNotNull(mode, measurement).joinToString(" · ").ifEmpty { null }
    }
    val actions = StackActions(
        layerName = ::layerName,
        layerDetail = { layer ->
            if (layer.kind == "data") listOf(strings.t("canvases.layers.renders.${layer.render}"), strings.t("canvases.layers.featureCount", count = layer.features.size)).joinToString(" · ")
            else strings.t("canvases.layers.kinds.${layer.kind}")
        },
        markDetail = ::markDetail,
        select = ::select,
        toggleVisible = { entry ->
            body.layers.firstOrNull { it.id == entry }?.let { model.edit(patchLayer(body, entry, mapOf("visible" to JsonPrimitive(!it.visible)))) }
            body.groups.firstOrNull { it.id == entry }?.let { model.edit(patchGroup(body, entry, mapOf("visible" to JsonPrimitive(!it.visible)))) }
        },
        toggleFolded = { group -> body.groups.firstOrNull { it.id == group }?.let { model.edit(patchGroup(body, group, mapOf("collapsed" to JsonPrimitive(!it.collapsed)))) } },
        rename = { entry, name ->
            val value = mapOf<String, kotlinx.serialization.json.JsonElement>(
                (if (body.annotations.any { it.id == entry }) "label" else "name") to JsonPrimitive(name),
            )
            model.edit(
                when {
                    body.layers.any { it.id == entry } -> patchLayer(body, entry, value)
                    body.groups.any { it.id == entry } -> patchGroup(body, entry, value)
                    else -> patchAnnotation(body, entry, value)
                },
            )
        },
        removeLayer = { model.edit(removeLayer(body, it)) },
        ungroup = { model.edit(dissolveGroup(body, it)) },
        removeMark = {
            if (model.selectedId == it) model.selectedId = null
            model.edit(removeAnnotation(body, it))
        },
        zoomTo = { zoomTo(it) },
        move = { entry, group, index -> model.edit(moveInStack(body, entry, group, index)) },
        editLayer = { layer ->
            if (layer.kind == "style") navigator.navigate(Route.LayerEditor(layer.id, id)) else page = EditorPage.LayerSettings(layer.id)
        },
        showTable = { page = EditorPage.Table(it.id) },
    )
    fun choose(kind: String) {
        if (kind == "people") {
            addLayerJson(peopleLayer())
            val positions = container.friendLocationsStore.mapPositions.value.values.map { listOf(it.location.lng, it.location.lat) }
            boundsOf(positions)?.let(::frame)
            return
        }
        if (kind == "style") return navigator.navigate(Route.LayerEditorNew(id))
        page = if (kind == "sources") EditorPage.Sources else EditorPage.Picker(kind)
    }

    val openFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        reading = "file"
        scope.launch {
            runCatching {
                app.parchment.services.library.readGeoFile(context, uri)
            }.onSuccess(::addImported).onFailure(::importError)
            reading = null
        }
    }
    androidx.activity.compose.BackHandler(enabled = page == EditorPage.Stack && model.selectedId != null) { model.selectedId = null }
    PanelSwitch(page, EditorPage::depth, onBack = { back(); Unit }.takeIf { page != EditorPage.Stack }) { shown ->
        when {
            shown is EditorPage.Mark -> body.annotations.firstOrNull { it.id == shown.id }?.let { mark ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    CanvasMarkPage(mark, system, shown.focusName, MarkPageActions(
                        back = ::closeMark,
                        update = { patch -> model.edit(patchAnnotation(model.body, mark.id, patch)) },
                        remove = {
                            closeMark()
                            model.edit(removeAnnotation(model.body, mark.id))
                        },
                        zoomTo = { zoomTo(mark.id) },
                    ))
                }
            }
            shown is EditorPage.LayerSettings -> body.layers.firstOrNull { it.id == shown.id }?.let { layer ->
                var remote by remember(layer.url) { mutableStateOf<List<JsonObject>?>(null) }
                LaunchedEffect(layer.url) { layer.url?.let { remote = container.geoUrlImport.features(it) } }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    CanvasLayerSettingsPage(layer, if (layer.url != null) remote.orEmpty() else layer.features, layer.url != null && remote == null, back = { page = EditorPage.Stack }) { patch ->
                        model.edit(patchLayer(model.body, layer.id, patch))
                    }
                }
            }
            shown is EditorPage.Table -> body.layers.firstOrNull { it.id == shown.id }?.let { layer ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    CanvasAttributeTablePage(layerName(layer), layer.features, back = { page = EditorPage.Stack }) { index ->
                        val feature = layer.features.getOrNull(index) ?: return@CanvasAttributeTablePage
                        val anchor = featureAnchor(feature) ?: return@CanvasAttributeTablePage
                        frame(anchor.bounds)
                        val properties = feature["properties"] as? JsonObject
                        inspection = Inspection(Coordinates(anchor.center[1], anchor.center[0]), inspectFeature(properties, Locale.getDefault(), strings.t("canvases.inspect.yes"), strings.t("canvases.inspect.no")), layer.name ?: "")
                        lowerSheet()
                    }
                }
            }
            shown is EditorPage.Picker -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                val items = when (shown.kind) {
                    "collection" -> collections.filter { it.archivedAt == null }.map { PickerItem(it.id, container.collectionsStore.displayName(it), it.icon ?: "Bookmark", it.iconPack, it.iconColor) }
                    "route" -> routes.filter { it.archivedAt == null }.map { PickerItem(it.id, container.routesStore.displayName(it), "Route", "lucide", null) }
                    else -> library.layers.filter { it.archivedAt == null && !it.isSubLayer }.map { PickerItem(it.id, it.name, it.icon ?: "Layers", "lucide", null) }
                }
                CanvasPickerPage(shown.kind, items, back = { page = EditorPage.Stack }) { item -> addLayerJson(borrowedLayer(shown.kind, item.id)) }
            }
            shown == EditorPage.Sources -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                CanvasSourcesPage(reading, back = { page = EditorPage.Stack }, SourcesActions(
                    addSource = { source -> addLayerJson(librarySourceLayer(source, strings.t(source.nameKey))) },
                    openFile = { openFile.launch(arrayOf("application/geo+json", "application/vnd.google-earth.kml+xml", "application/vnd.google-earth.kmz", "application/gpx+xml", "text/csv", "text/comma-separated-values", "application/json", "application/octet-stream", "text/plain", "text/xml", "application/xml")) },
                    importUrl = { url ->
                        reading = "url"
                        scope.launch {
                            runCatching { container.geoUrlImport.import(url) }.onSuccess(::addImported).onFailure(::importError)
                            reading = null
                        }
                    },
                    connector = { container.historyStore.show(strings.t("canvases.sources.connectorSoon")) },
                ))
            }
            else -> StackPage(canvas, store.displayName(canvas), model, entries, destination, actions, ::choose, EditorMenuActions(
                mapSettings = mapSettings,
                currentSettings = { container.mapStore.canvasSettings(CANVAS_MAP_SETTING_KEYS) },
                setMapSettings = { model.edit(setMapSettings(model.body, it)) },
                hasView = body.camera != null,
                setView = {
                    map.currentCamera()?.let { c -> model.edit(setCamera(model.body, savedCamera(c.lng, c.lat, c.zoom, c.bearing, c.pitch))) }
                    container.historyStore.show(strings.t("canvases.view.saved"))
                },
                clearView = {
                    model.edit(setCamera(model.body, null))
                    container.historyStore.show(strings.t("canvases.view.cleared"))
                },
                details = { details = true },
                export = { format ->
                    val name = store.displayName(canvas)
                    scope.launch {
                        val text = withContext(Dispatchers.Default) { writeGeoFile(canvasCollection(model.body, ::themeColorHex), format, name) }
                        shareFile(context, geoFilename(name, format.extension), format.mime, text)
                    }
                },
                archived = canvas.archivedAt != null,
                archive = { scope.launch { store.setArchived(id, canvas.archivedAt == null) } },
                delete = { deleting = true },
            ))
        }
    }
    androidx.activity.compose.BackHandler(enabled = tools.markMenu != null || tools.deletePoint != null || model.drawing.tool != null || inspection != null) { back() }

    if (details) CanvasDialog(canvas, onDismiss = { details = false })
    if (deleting) {
        val name = store.displayName(canvas)
        ConfirmDialog(
            title = t("canvases.delete.title"),
            text = t("canvases.delete.description", mapOf("name" to name)),
            confirmLabel = t("general.delete"),
            onConfirm = {
                scope.launch {
                    if (store.delete(id)) navigator.replace(Route.Library(LibraryKind.Canvases))
                }
            },
            onDismiss = { deleting = false },
            destructive = true,
        )
    }
}

/** The stack page: the header with its menu, then the layers, groups and marks in draw order. */
@Composable
private fun StackPage(
    canvas: app.parchment.types.SavedCanvas,
    name: String,
    model: CanvasEditorModel,
    entries: List<app.parchment.lib.canvas.StackEntry>,
    destination: String?,
    actions: StackActions,
    choose: (String) -> Unit,
    menu: EditorMenuActions,
) {
    val strings = LocalAppContainer.current.strings
    val listState = rememberLazyListState()
    val drag = remember { StackDrag(listState) }
    val rows = drag.rows ?: stackRows(entries)
    LazyColumn(Modifier.fillMaxWidth(), state = listState) {
        item(key = "header") { CanvasEditorHeader(canvas, name, model.status, menu) }
        item(key = "stack-title") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("canvases.stack.title"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { model.edit(addGroup(model.body, newGroup(strings.t("canvases.groups.untitled")), destination)) }) {
                    LucideIcon("FolderPlus", 20.dp, Modifier.semantics { contentDescription = strings.t("canvases.groups.add") }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AddLayerButton(choose)
            }
        }
        if (rows.isEmpty()) item(key = "empty") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("canvases.stack.empty"), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Text(t("canvases.stack.emptyHint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                var adding by remember { mutableStateOf(false) }
                Box(Modifier.padding(top = 12.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = { adding = true }) {
                        LucideIcon("Plus", 18.dp, tint = LocalContentColor.current)
                        Text(t("canvases.add.trigger"), modifier = Modifier.padding(start = 8.dp))
                    }
                    AddLayerMenu(adding, { adding = false }, choose)
                }
            }
        }
        stackItems(rows, drag, entries, model.selectedId, destination, model.freshId, actions)
    }
}

/** `useCanvasCamera.frame`: the saved view, or a fit around the marks and inline data. */
internal fun frameBody(map: MapCanvasState, body: CanvasBody) {
    body.camera?.let { c ->
        map.flyTo(MapCamera(c.lat, c.lng, c.zoom, c.bearing, c.pitch))
        return
    }
    canvasContentBounds(body)?.let { frameBounds(map, it) }
}

internal fun frameBounds(map: MapCanvasState, bounds: CanvasBounds) {
    if (bounds.isPoint) {
        map.flyTo(Coordinates(bounds.minLat, bounds.minLng), maxOf(POINT_ZOOM, map.zoom ?: 0.0))
        return
    }
    map.fitBounds(GeometryBounds(bounds.minLat, bounds.minLng, bounds.maxLat, bounds.maxLng), 18.0)
}
