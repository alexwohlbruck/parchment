package app.parchment.components.map.tools

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.parchment.components.ui.predictiveBackSheet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.sheet.BottomSheet
import app.parchment.lib.measure.MeasureSystem
import app.parchment.lib.measure.MeasureUnits
import app.parchment.lib.measure.circleAreaSquareMeters
import app.parchment.lib.measure.circleCircumferenceMeters
import app.parchment.lib.measure.isClosedPath
import app.parchment.lib.measure.pathLengthMeters
import app.parchment.types.Coordinates
import app.parchment.lib.measure.polygonAreaSquareMeters
import app.parchment.stores.UnitSystem
import app.parchment.stores.map.IsochroneState
import app.parchment.stores.map.MapTool
import app.parchment.stores.map.MapToolsState
import java.util.Locale

private const val MAX_HEIGHT_RATIO = 0.7f
private const val PLACEHOLDER = "—"

/**
 * The open tool's panel (`MeasureToolPanel.vue`) as a second, non-modal sheet over the content sheet, sized to its
 * content: the title and its controls, then the tool's readouts or travel time's controls and result.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapToolSheet(ui: MapToolsUi, state: MapToolsState, iso: IsochroneState, canvas: MapCanvasState, containerHeight: Float) {
    val container = LocalAppContainer.current
    val appUnits by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val active = state.active != MapTool.None
    val back = ToolSheetDismissal(ui, active)
    val last = remember { object { var tool = MapTool.None } }
    if (active) last.tool = state.active
    val tool = last.tool
    if (tool == MapTool.None) return
    val start = if (appUnits == UnitSystem.Imperial) MeasureSystem.Imperial else MeasureSystem.Metric
    var units by remember(state.active, start) { mutableStateOf(MeasureUnits(start)) }
    val density = LocalDensity.current
    var peek by remember { mutableStateOf(200.dp) }
    val locale = LocalConfiguration.current.locales[0]

    BottomSheet(
        state = ui.sheet,
        peekHeight = peek,
        halfRatio = null,
        fullRatio = MAX_HEIGHT_RATIO,
        hideable = true,
        protectNavigationBar = true,
        modifier = Modifier.fillMaxSize().predictiveBackSheet(back),
    ) {
        Column(Modifier.onSizeChanged { peek = with(density) { it.height.toDp() } }) {
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally).clearAndSetSemantics {})
            Header(
                title = stringResource(
                    when (tool) {
                        MapTool.Measure -> R.string.measure__title
                        MapTool.Radius -> R.string.measure__circle
                        else -> R.string.isochrone__title
                    },
                ),
                loading = tool == MapTool.Isochrone && iso.status == app.parchment.stores.map.IsochroneStatus.Loading,
                units = units,
                onUnits = { units = units.withSystem(it) },
                undo = if (tool == MapTool.Measure) ({ container.mapToolsStore.measureUndo() } to state.canUndo) else null,
                closeLabel = stringResource(
                    when (tool) {
                        MapTool.Measure -> R.string.measure__close
                        MapTool.Radius -> R.string.radius__close
                        else -> R.string.isochrone__close
                    },
                ),
                onClose = ui.controller::close,
            )
            when (tool) {
                MapTool.Measure -> MeasurePanel(ui.livePoints(state), units, locale) { units = it }
                MapTool.Radius -> RadiusPanel(state, ui.liveRadius(state) ?: rememberRadiusPreview(ui, canvas, state), units, locale) { units = it }
                MapTool.Isochrone -> IsochronePanel(iso, container.isochroneStore, units, locale)
                MapTool.None -> Unit
            }
            ToolResultActions(tool, state, iso, ui)
            Spacer(Modifier.padding(bottom = 16.dp))
        }
    }
}

@Composable
private fun Header(
    title: String,
    loading: Boolean,
    units: MeasureUnits,
    onUnits: (MeasureSystem) -> Unit,
    undo: Pair<() -> Unit, Boolean>?,
    closeLabel: String,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (loading) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        Spacer(Modifier.weight(1f))
        UnitSwitch(units.system, onUnits)
        undo?.let { (run, enabled) ->
            IconButton(onClick = run, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_undo), contentDescription = stringResource(R.string.general__undo))
            }
        }
        IconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = closeLabel)
        }
    }
}

@Composable
private fun UnitSwitch(system: MeasureSystem, onChange: (MeasureSystem) -> Unit) {
    val group = stringResource(R.string.measure__units)
    SingleChoiceSegmentedButtonRow(Modifier.semantics { contentDescription = group }) {
        listOf(
            MeasureSystem.Metric to (R.string.measure__unitsMetricShort to R.string.measure__unitsMetric),
            MeasureSystem.Imperial to (R.string.measure__unitsImperialShort to R.string.measure__unitsImperial),
        ).forEachIndexed { index, (value, labels) ->
            val name = stringResource(labels.second)
            SegmentedButton(
                selected = system == value,
                onClick = { onChange(value) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
                icon = {},
                modifier = Modifier.heightIn(max = 36.dp).semantics { contentDescription = name },
                label = { Text(stringResource(labels.first), style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

/** The big value, Google Maps' total: its label above, tap to change its unit. */
@Composable
internal fun ProminentReadout(label: String, value: String?, onCycle: () -> Unit) {
    val hint = stringResource(R.string.measure__cycleUnit)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = value != null, onClick = onCycle)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .readoutSemantics(label, value, hint, onCycle),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: PLACEHOLDER, style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"))
    }
}

/** A 48 dp row: the label, then the value, which changes unit on a tap. */
@Composable
internal fun ReadoutRow(label: String, value: String?, onCycle: () -> Unit) {
    val hint = stringResource(R.string.measure__cycleUnit)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = value != null, onClick = onCycle)
            .padding(horizontal = 16.dp)
            .readoutSemantics(label, value, hint, onCycle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: PLACEHOLDER, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    }
}

private fun Modifier.readoutSemantics(label: String, value: String?, hint: String, onCycle: () -> Unit) = semantics(mergeDescendants = true) {
    contentDescription = "$label, ${value ?: PLACEHOLDER}"
    liveRegion = LiveRegionMode.Polite
    onClick(hint) { onCycle(); true }
    customActions = listOf(CustomAccessibilityAction(hint) { onCycle(); true })
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun ColumnScope.MeasurePanel(points: List<Coordinates>, units: MeasureUnits, locale: Locale, onUnits: (MeasureUnits) -> Unit) {
    if (points.size < 2) return Hint(stringResource(R.string.measure__empty))
    val length = pathLengthMeters(points)
    if (isClosedPath(points)) {
        val area = polygonAreaSquareMeters(points)
        ProminentReadout(stringResource(R.string.measure__area), units.formatArea(area, locale)) { onUnits(units.cycleArea(area)) }
        ReadoutRow(stringResource(R.string.measure__perimeter), units.formatDistance(length, locale)) { onUnits(units.cycleDistance(length)) }
    } else {
        ProminentReadout(stringResource(R.string.measure__distance), units.formatDistance(length, locale)) { onUnits(units.cycleDistance(length)) }
    }
}

@Composable
private fun ColumnScope.RadiusPanel(state: MapToolsState, preview: Double?, units: MeasureUnits, locale: Locale, onUnits: (MeasureUnits) -> Unit) {
    val radius = state.radius
    val meters = preview ?: radius.meters
    when {
        radius.center == null -> Hint(stringResource(R.string.radius__empty))
        meters <= 0 -> Hint(stringResource(R.string.radius__clickToConfirm))
        else -> {
            val circumference = circleCircumferenceMeters(meters)
            val area = circleAreaSquareMeters(meters)
            ProminentReadout(stringResource(R.string.radius__radius), units.formatDistance(meters, locale)) { onUnits(units.cycleDistance(meters)) }
            ReadoutRow(stringResource(R.string.radius__circumference), units.formatDistance(circumference, locale)) { onUnits(units.cycleDistance(circumference)) }
            ReadoutRow(stringResource(R.string.measure__area), units.formatArea(area, locale)) { onUnits(units.cycleArea(area)) }
        }
    }
}

/** Save to canvas and Export, once there's a result: the tool's marks as a new canvas, or as a file to share. */
@Composable
private fun ToolResultActions(tool: MapTool, state: MapToolsState, iso: IsochroneState, ui: MapToolsUi) {
    val container = LocalAppContainer.current
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val navigator = app.parchment.router.LocalAppNavigator.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val strings = container.strings
    val name = stringResource(
        when (tool) {
            MapTool.Measure -> R.string.measure__title
            MapTool.Radius -> R.string.measure__circle
            else -> R.string.isochrone__title
        },
    )
    val marks = when (tool) {
        MapTool.Measure -> listOfNotNull(app.parchment.lib.canvas.measureAnnotation(state.measurePoints, state.measureClosed))
        MapTool.Radius -> listOfNotNull(app.parchment.lib.canvas.radiusAnnotation(state.radius.center.takeIf { state.radius.confirmed }, state.radius.meters))
        MapTool.Isochrone -> app.parchment.lib.canvas.isochroneAnnotations(iso.origin, iso.bands, iso.mode.id) { strings.t("isochrone.minutes", count = it) }
        MapTool.None -> emptyList()
    }
    if (marks.isEmpty()) return
    var saving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (signedIn) androidx.compose.material3.Button(
            onClick = {
                if (saving) return@Button
                saving = true
                scope.launch {
                    val created = container.canvasesStore.createWith(app.parchment.services.library.CanvasDraft(name), app.parchment.lib.canvas.bodyWithMarks(marks))
                    saving = false
                    if (created != null) {
                        ui.controller.close()
                        navigator.navigate(app.parchment.router.Route.CanvasEditor(created.id))
                    }
                }
            },
            enabled = !saving,
        ) {
            if (saving) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else app.parchment.components.ui.LucideIcon("Layers", 18.dp, tint = androidx.compose.material3.LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.measure__saveToCanvas))
        }
        androidx.compose.foundation.layout.Box {
            androidx.compose.material3.FilledTonalButton(onClick = { exporting = true }) {
                app.parchment.components.ui.LucideIcon("Download", 18.dp, tint = androidx.compose.material3.LocalContentColor.current)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.geoFile__export))
            }
            androidx.compose.material3.DropdownMenu(expanded = exporting, onDismissRequest = { exporting = false }) {
                app.parchment.lib.geofile.GeoFormat.entries.forEach { format ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(strings.t("geoFile.formats.${format.id}")) },
                        onClick = {
                            exporting = false
                            scope.launch {
                                val body = app.parchment.lib.canvas.CanvasBody(app.parchment.lib.canvas.bodyWithMarks(marks))
                                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    app.parchment.lib.geofile.writeGeoFile(app.parchment.lib.canvas.canvasCollection(body) { app.parchment.components.map.themeColorHex(it) }, format, name)
                                }
                                app.parchment.components.ui.shareFile(context, app.parchment.lib.geofile.geoFilename(name, format.extension), format.mime, text)
                            }
                        },
                    )
                }
            }
        }
    }
}
