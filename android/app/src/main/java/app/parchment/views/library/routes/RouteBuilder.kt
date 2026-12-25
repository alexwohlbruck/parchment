package app.parchment.views.library.routes

import app.parchment.components.ui.groupedContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.lib.map.interaction.placementModeFor
import app.parchment.components.library.routes.RouteClimbList
import app.parchment.components.library.routes.RouteInsights
import app.parchment.components.library.routes.RouteTurnList
import kotlinx.serialization.json.JsonObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.layout.FlowRow
import app.parchment.components.sheet.SheetHeader
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.longDuration
import app.parchment.components.library.routes.RouteSaveDialog
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.DirectionsUrlState
import app.parchment.lib.directions.DirectionsUrlWaypoint
import app.parchment.lib.directions.serializeDirectionsQuery
import app.parchment.lib.geofile.geoFilename
import app.parchment.lib.library.GPX_MIME
import app.parchment.lib.library.routeDirectionsMode
import app.parchment.lib.library.routeGpx
import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.HistoryScope
import app.parchment.stores.UnitSystem
import app.parchment.types.GeometryBounds
import app.parchment.types.RouteBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private val MODES = listOf("walking" to "Footprints", "cycling" to "Bike", "driving" to "CarFront")
private val BIKES = listOf(null to "library.routeBuilder.bikes.hybrid", "Road" to "library.routeBuilder.bikes.road", "Mountain" to "library.routeBuilder.bikes.gravel")

/** `RouteBuilder.vue`: the route being drawn, in the sheet while the map takes the taps. */
@Composable
fun RouteBuilder(route: Route) {
    val container = LocalAppContainer.current
    val store = container.routeBuilderStore
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val state by store.state.collectAsStateWithLifecycle()
    val session = route.toString()
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(session) {
        if (store.state.value.active && store.state.value.session == session) return@LaunchedEffect
        when (route) {
            is Route.RouteBuilderEdit -> {
                store.start(session)
                container.accountScope.current.first { it != null }
                val saved = container.routesStore.fetch(route.id) ?: return@LaunchedEffect
                val body = saved.body ?: return@LaunchedEffect
                store.startEditing(session, saved.id, saved.mode, saved.scheme, body, saved.name.orEmpty())
            }
            else -> {
                val imported = store.pendingImport
                if (imported != null) {
                    store.pendingImport = null
                    val waypoints = kotlinx.serialization.json.JsonArray(imported.second.map { Json.encodeToJsonElement(app.parchment.types.RouteWaypoint.serializer(), it) })
                    store.startEditing(session, null, "walking", "server-key", kotlinx.serialization.json.JsonObject(mapOf("waypoints" to waypoints)), imported.first)
                } else {
                    store.start(session)
                }
            }
        }
        val geometry = store.state.value.geometry
        if (geometry.size > 1) map.fitBounds(GeometryBounds(geometry.minOf { it[1] }, geometry.minOf { it[0] }, geometry.maxOf { it[1] }, geometry.maxOf { it[0] }), FIT_MAX_ZOOM)
    }
    DisposableEffect(Unit) {
        map.onToolTap = { at, _ -> store.add(at) }
        map.onGestureStart = { byMouse -> store.setPlacement(placementModeFor(byMouse)) }
        val release = container.historyStore.claim(HistoryScope(undo = store::undo, redo = store::redo))
        onDispose {
            map.onToolTap = null
            map.onGestureStart = null
            release()
            if (route !in navigator.backStack) store.reset()
        }
    }

    Column(Modifier.fillMaxWidth()) {
    SheetHeader(t(if (state.editingRouteId != null) "library.routeBuilder.title.edit" else "library.routeBuilder.title.create"))
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            MODES.forEachIndexed { i, (mode, icon) ->
                SegmentedButton(
                    selected = state.mode == mode,
                    onClick = { store.setMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, MODES.size),
                    colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                    icon = {},
                    label = { Glyph(icon, t("directions.modes.$mode")) },
                )
            }
        }
        Action("general.undo", "Undo2", state.canUndo, store::undo)
        Action("general.redo", "Redo2", state.canRedo, store::redo)
        }
        Options(state.mode, state.followRoads, state.intent.preferences)
        Shaping()
        Stats()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    val query = serializeDirectionsQuery(DirectionsUrlState(state.waypoints.map { DirectionsUrlWaypoint(it.lat, it.lng, it.name) }, mode = routeDirectionsMode(state.mode)))
                    navigator.navigate(Route.Directions(query))
                },
                enabled = state.canRoute,
                modifier = Modifier.weight(1f),
            ) { Text(t("directions.title")) }
            Button(onClick = { saving = true }, enabled = state.canRoute, modifier = Modifier.weight(1f)) {
                Text(t(if (state.editingRouteId != null) "library.routeBuilder.save.changes" else "library.routeBuilder.save.route"))
            }
        }
        state.path?.takeIf { it.geometry.size > 1 }?.let { path ->
            RouteClimbList(path.geometry, path.elevation)
            RouteTurnList(path.geometry, path.segments.mapNotNull { it as? JsonObject })
        }
    }
    }
    if (saving) RouteSaveDialog(onDismiss = { saving = false }) { saved ->
        saving = false
        if (state.editingRouteId != null) navigator.back() else navigator.replace(Route.RouteDetail(saved.id))
    }
}

/** Follow roads, Avoid hills, and for cycling Paved only and the bike, as filter chips. */
@Composable
private fun Options(mode: String, followRoads: Boolean, preferences: app.parchment.lib.library.RoutePreferences) {
    val store = LocalAppContainer.current.routeBuilderStore
    var bikeMenu by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("library.routeBuilder.followRoads", "Route", followRoads) { store.setFollowRoads(!followRoads) }
        if (mode != "driving") Chip("library.routeBuilder.avoidHills", "Mountain", preferences.avoidHills) { store.setPreferences { it.copy(avoidHills = !it.avoidHills) } }
        if (mode == "cycling") {
            Chip("library.routeBuilder.pavedOnly", "BrickWall", preferences.preferPaved) { store.setPreferences { it.copy(preferPaved = !it.preferPaved) } }
            Box {
                FilterChip(
                    selected = preferences.bicycleType != null,
                    onClick = { bikeMenu = true },
                    label = { Text(t(BIKES.first { it.first == preferences.bicycleType }.second.takeIf { preferences.bicycleType != null } ?: "library.routeBuilder.bike")) },
                    leadingIcon = { LucideIcon("Bike", 18.dp, tint = LocalContentColor.current) },
                    trailingIcon = { LucideIcon("ChevronDown", 16.dp, tint = LocalContentColor.current) },
                )
                DropdownMenu(expanded = bikeMenu, onDismissRequest = { bikeMenu = false }) {
                    BIKES.forEach { (type, key) ->
                        DropdownMenuItem(
                            text = { Text(t(key)) },
                            trailingIcon = { if (preferences.bicycleType == type) LucideIcon("Check", 18.dp, tint = LocalContentColor.current) },
                            onClick = {
                                bikeMenu = false
                                store.setPreferences { it.copy(bicycleType = type) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(key: String, icon: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(t(key)) }, leadingIcon = { LucideIcon(icon, 18.dp, tint = LocalContentColor.current) })
}

/** Reverse, Out & back and Close loop as labelled assist chips, and More: Export GPX, Remove last point, Clear all. */
@Composable
private fun Shaping() {
    val store = LocalAppContainer.current.routeBuilderStore
    val state by store.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var more by remember { mutableStateOf(false) }
    val name = store.suggestedName().ifEmpty { t("library.routeBuilder.defaultName") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(GPX_MIME)) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val body = Json { ignoreUnknownKeys = true }.decodeFromJsonElement(RouteBody.serializer(), store.body())
        val gpx = routeGpx(name, null, state.mode, body)
        scope.launch { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(gpx.encodeToByteArray()) } } }
    }
    val loopKey = "library.routeBuilder.alreadyLoop"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShapeChip("library.routeBuilder.reverse", "ArrowLeftRight", state.canRoute, onClick = store::reverse)
            ShapeChip("library.routeBuilder.outAndBack", "Repeat", state.canRoute && !state.closedLoop, if (state.closedLoop) loopKey else null, store::outAndBack)
            ShapeChip("library.routeBuilder.closeLoop", "IterationCcw", state.canRoute && !state.closedLoop, if (state.closedLoop) loopKey else null, store::closeLoop)
        }
        Box {
            IconButton(onClick = { more = true }) { Glyph("Ellipsis", t("general.more")) }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(text = { Text(t("library.routeBuilder.exportGpx")) }, leadingIcon = { LucideIcon("Download", 20.dp, tint = LocalContentColor.current) },
                    enabled = state.canRoute, onClick = { more = false; export.launch(geoFilename(name, "gpx")) })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(t("library.routeBuilder.removeLastPoint")) }, leadingIcon = { LucideIcon("CornerUpLeft", 20.dp, tint = LocalContentColor.current) },
                    enabled = state.waypoints.isNotEmpty(), onClick = { more = false; store.removeLast() })
                DropdownMenuItem(text = { Text(t("library.routeBuilder.clearAll"), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { LucideIcon("Trash2", 20.dp, tint = MaterialTheme.colorScheme.error) },
                    enabled = state.waypoints.isNotEmpty(), onClick = { more = false; store.clear() })
            }
        }
    }
}

@Composable
private fun ShapeChip(key: String, icon: String, enabled: Boolean, hint: String? = null, onClick: () -> Unit) {
    val label = t(hint ?: key)
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(t(key)) },
        leadingIcon = { LucideIcon(icon, 18.dp, tint = LocalContentColor.current) },
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
private fun Action(key: String, icon: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Glyph(icon, t(key)) }
}

/** Under 2 points, the hint; then the distance large, time, climb and descent, a spinner while routing, and the error. */
@Composable
private fun Stats() {
    val container = LocalAppContainer.current
    val state by container.routeBuilderStore.state.collectAsStateWithLifecycle()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        if (!state.canRoute) {
            Text(t("library.routeBuilder.hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
            return@Card
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.path?.stats?.let { formatDistance(it.distance, metric) } ?: "—", style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (state.routing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            state.path?.stats?.let { stats ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Stat("Clock", longDuration(stats.duration))
                    stats.elevationGain?.let { Stat("ArrowUpRight", formatElevation(it, metric)) }
                    stats.elevationLoss?.let { Stat("ArrowDownRight", formatElevation(it, metric)) }
                }
            }
            state.path?.takeIf { it.geometry.size > 1 }?.let { path ->
                RouteInsights(path.geometry, path.elevation, path.segments.mapNotNull { it as? JsonObject }, state.mode, Modifier.padding(top = 4.dp))
            }
            state.error?.let { Text(t("library.routeBuilder.errors.$it"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Stat(icon: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LucideIcon(icon, 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    }
}

/** An icon that names itself to TalkBack, for icon-only buttons and segments. */
@Composable
private fun Glyph(name: String, label: String) {
    LucideIcon(name, 20.dp, Modifier.semantics { contentDescription = label })
}
