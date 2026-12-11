package app.parchment.views.offline

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.offline.KeepUntilDatePicker
import app.parchment.components.offline.KeepUntilLabel
import app.parchment.components.offline.KeepUntilMenuItems
import app.parchment.components.offline.RegionFrame
import app.parchment.components.offline.StoragePart
import app.parchment.components.offline.StorageMeter
import app.parchment.components.offline.regionFrameSquare
import app.parchment.components.sheet.LocalSheetHiddenBottom
import app.parchment.components.sheet.LocalTopBarInset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.t
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.offline.OfflinePackages
import app.parchment.lib.offline.RegionPlan
import app.parchment.lib.offline.TileMath
import app.parchment.lib.offline.formatBytes
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.services.connectivity.ConnectivityStatus
import app.parchment.stores.offline.OfflineAreaInput
import app.parchment.stores.offline.OfflineStore
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineLayerOption
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val NAME_TIMEOUT_MS = 3_000L
private const val SAMPLE_DEBOUNCE_MS = 500L
private const val REFRAME_SETTLE_MS = 150L
private const val FIT_MAX_ZOOM = 22.0
private val MORE_LAYER_COLORS = listOf(ThemeColor.Violet, ThemeColor.Amber, ThemeColor.Sky, ThemeColor.Magenta, ThemeColor.Olive, ThemeColor.Periwinkle)

/** Where the frame sits: below the status bar, above whatever covers the map's bottom. */
private class FrameEdges {
    var top = 0f
    var bottom: () -> Float = { 0f }
    var framedSide = 0f

    fun square(map: MapCanvasState) = map.size?.let { (width, _) -> regionFrameSquare(width.toFloat(), top, bottom()) }
}

/** `NewOfflineMap.vue`: Save an area, or Edit one. The map moves under a fixed square; the sheet picks what to include and shows what it takes. */
@Composable
fun NewOfflineMap(route: Route) {
    val container = LocalAppContainer.current
    val store = container.offlineStore
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val editingId = (route as? Route.OfflineMapsEdit)?.id
    val areas by store.areas.collectAsStateWithLifecycle()
    val editing = editingId?.let { id -> areas.firstOrNull { it.id == id } }
    val connectivity by container.connectivityStore.status.collectAsStateWithLifecycle()
    val offline = connectivity != ConnectivityStatus.Online
    val freeBytes by store.freeBytes.collectAsStateWithLifecycle()

    var options by remember { mutableStateOf<List<OfflineLayerOption>>(emptyList()) }
    var glyphs by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var features by remember { mutableStateOf(OfflinePackages.Feature.entries.toSet()) }
    var keepUntil by remember { mutableStateOf<String?>(null) }
    var bounds by remember { mutableStateOf<OfflineBounds?>(null) }
    var tileBytes by remember { mutableStateOf(emptyMap<String, Double>()) }
    var saving by remember { mutableStateOf(false) }
    var keepMenu by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val edges = remember { FrameEdges() }
    edges.top = WindowInsets.statusBars.getTop(density) + with(density) { LocalTopBarInset.current.toPx() }

    val chosen = options.filter { it.required || it.id in selected }
    val packages = OfflinePackages.kinds(features)
    val plan = bounds?.let { b -> RegionPlan.plan(b, chosen) { tileBytes[it.tiles[0]] } }
    val labels = meterParts(plan, bounds, chosen, features).map { part -> part.copy(label = partLabel(part.id, options)) }
    val estimate = labels.sumOf { it.bytes }
    val tooLarge = plan != null && (plan.isTooLarge || (freeBytes > 0 && estimate > freeBytes))

    fun measure() {
        val square = edges.square(map) ?: return
        if (square.width <= 0f) return
        val corners = listOf(square.topLeft, square.topRight, square.bottomLeft, square.bottomRight).mapNotNull { map.coordinatesAt(it.x, it.y) }
        if (corners.size != 4) return
        OfflineBounds.around(corners)?.takeIf { it != bounds }?.let { bounds = it }
    }

    fun fit(target: OfflineBounds, durationMs: Int) {
        val square = edges.square(map) ?: return
        val (width, height) = map.size ?: return
        edges.framedSide = square.width
        map.fitBounds(
            target.toGeometryBounds(),
            Padding(square.top.toDouble(), width - square.right, height - square.bottom, square.left.toDouble()),
            FIT_MAX_ZOOM,
            durationMs,
        )
    }

    LaunchedEffect(editingId) {
        store.awaitReady()
        if (editingId != null && store.region(editingId) == null) return@LaunchedEffect navigator.replace(Route.OfflineMaps)
        val loaded = container.offlineMapSources.load(
            container.serverStore.selected.value,
            container.mapStore.settings.value.variant(dark = false),
            container.layersStore.library.value,
        )
        val area = editingId?.let(store::region)
        if (area != null) {
            selected = area.layers.map { it.id }.toSet()
            features = OfflinePackages.Feature.entries.filter { feature -> feature.packages.any { it in area.packageKinds } }.toSet()
            keepUntil = area.keepUntil
        } else {
            val library = container.layersStore.library.value
            val visible = library.groups.filter { it.visible }.map { it.id } + library.layers.filter { it.visible }.map { it.id }
            val terrain = LayerOptions.TERRAIN_ID.takeIf { container.mapStore.settings.value.terrain3d }
            selected = loaded.options.map { it.id }.filter { it in visible || it == terrain }.toSet()
        }
        options = loaded.options
        glyphs = loaded.glyphs
        store.refreshFreeSpace()
        snapshotFlow { map.size != null && map.isStyleLoaded }.filter { it }.distinctUntilChanged().collect {
            area?.let { fit(it.bounds, 0) }
            delay(50)
            edges.framedSide = edges.square(map)?.width ?: 0f
            measure()
        }
    }

    DisposableEffect(map) {
        map.mapOverlay = { sheetTop ->
            edges.bottom = sheetTop
            RegionFrame(store.frame.collectAsStateWithLifecycle().value?.tooLarge == true, top = { edges.top }, bottom = sheetTop)
        }
        map.onMapTap = { _, _ -> }
        store.frame.value = OfflineStore.Frame()
        onDispose {
            map.mapOverlay = null
            map.onMapTap = null
            store.frame.value = null
        }
    }
    LaunchedEffect(tooLarge) { if (store.frame.value != null) store.frame.value = OfflineStore.Frame(tooLarge) }
    LaunchedEffect(map) { snapshotFlow { map.cameraIdles }.drop(1).collect { measure() } }
    LaunchedEffect(map) {
        snapshotFlow { map.contentSheetAtRest to map.bottomPadding }.filter { it.first }.distinctUntilChanged().collect {
            delay(REFRAME_SETTLE_MS)
            val side = edges.square(map)?.width ?: return@collect
            val current = bounds
            if (current != null && edges.framedSide > 0f && abs(side - edges.framedSide) > 1f) fit(current, 0)
            edges.framedSide = side
            measure()
        }
    }
    LaunchedEffect(bounds, chosen.map { it.id }) {
        delay(SAMPLE_DEBOUNCE_MS)
        val area = bounds ?: return@LaunchedEffect
        val current = plan ?: return@LaunchedEffect
        if (current.isTooLarge) return@LaunchedEffect
        for (source in current.sources) {
            if (source.tiles[0] in tileBytes) continue
            val measured = container.tileSampleService.bytes(RegionPlan.sampleUrl(source, area)) ?: continue
            tileBytes = tileBytes + (source.tiles[0] to measured)
        }
    }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun save() {
        val area = bounds ?: return
        if (saving) return
        saving = true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val input = OfflineAreaInput(area, chosen, packages, keepUntil, estimate, glyphs)
        container.appScope.launch {
            if (editing != null) {
                store.edit(editing.id, input)
            } else {
                val place = withTimeoutOrNull(NAME_TIMEOUT_MS) { runCatching { container.placeService.reverseGeocode(area.center) }.getOrNull() }
                val address = place?.address?.value
                val name = listOf(address?.locality, address?.neighborhood, address?.region).firstOrNull { !it.isNullOrBlank() }
                    ?: container.strings.t("offlineMaps.new.defaultName")
                store.create(input, name)
            }
            if (navigator.contentStack.dropLast(1).lastOrNull() == Route.OfflineMaps) navigator.back() else navigator.replace(Route.OfflineMaps)
        }
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(editing?.name ?: t("offlineMaps.new.title"))
        LazyColumn(Modifier.weight(1f)) {
            item(key = "hint") {
                Text(
                    t("offlineMaps.new.hint"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
            }
            item(key = "layers-title") { SectionTitle(t("offlineMaps.new.layers")) }
            items(options, key = { "layer-${it.id}" }) { option ->
                val on = option.required || option.id in selected
                SwitchRow(
                    label = optionLabel(option),
                    checked = on,
                    enabled = !option.required,
                    icon = { ItemIcon(option.icon ?: "Map", color = ThemeColor.Cobalt, size = ItemIconSize.Sm) },
                ) { checked -> selected = if (checked) selected + option.id else selected - option.id }
            }
            item(key = "features-title") { SectionTitle(t("offlineMaps.new.features"), top = 12.dp) }
            items(OfflinePackages.Feature.entries, key = { "feature-${it.name}" }) { feature ->
                SwitchRow(
                    label = t(feature.key),
                    checked = feature in features,
                    icon = { ItemIcon(if (feature == OfflinePackages.Feature.Search) "Search" else "Route", color = feature.color, size = ItemIconSize.Sm) },
                ) { checked -> features = if (checked) features + feature else features - feature }
            }
            item(key = "keep") {
                Box(Modifier.padding(top = 12.dp)) {
                    CompactListRow(
                        onClick = { keepMenu = true },
                        leading = { ItemIcon("CalendarClock", color = ThemeColor.Amber, size = ItemIconSize.Sm) },
                        headline = { Text(t("offlineMaps.keep.title")) },
                        trailing = { Text(KeepUntilLabel.value(keepUntil), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 12.dp)) },
                    )
                    DropdownMenu(expanded = keepMenu, onDismissRequest = { keepMenu = false }, modifier = Modifier.align(Alignment.TopEnd)) {
                        KeepUntilMenuItems(
                            selection = keepUntil,
                            choose = {
                                keepUntil = it
                                keepMenu = false
                            },
                            pickDate = {
                                keepMenu = false
                                pickingDate = true
                            },
                        )
                    }
                }
            }
        }
        Footer(
            offline = offline,
            tooLarge = tooLarge,
            summary = t("offlineMaps.new.summary", mapOf("size" to formatBytes(estimate), "width" to (bounds?.let(TileMath::boundsWidthKm) ?: 0.0).roundToInt())),
            free = if (freeBytes > 0) t("offlineMaps.new.free", mapOf("size" to formatBytes(freeBytes.toDouble()))) else null,
            parts = labels,
            label = if (editing == null) t("offlineMaps.new.download") else t("offlineMaps.new.saveChanges"),
            enabled = bounds != null && !tooLarge && !offline && !saving,
            onSave = ::save,
        )
    }
    if (pickingDate) KeepUntilDatePicker(keepUntil, choose = { keepUntil = it }, dismiss = { pickingDate = false })
}

@Composable
private fun optionLabel(option: OfflineLayerOption) = when (option.id) {
    LayerOptions.BASEMAP_ID -> t("offlineMaps.layers.basemap")
    LayerOptions.TERRAIN_ID -> t("offlineMaps.layers.terrain")
    else -> option.name
}

@Composable
private fun partLabel(id: String, options: List<OfflineLayerOption>): String =
    OfflinePackages.Feature.entries.firstOrNull { it.name == id }?.let { t(it.key) } ?: options.firstOrNull { it.id == id }?.let { optionLabel(it) }.orEmpty()

/** Each chosen option's bytes, in list order, then each chosen Use offline row's. Labels are filled in by the caller. */
private fun meterParts(plan: RegionPlan.Plan?, bounds: OfflineBounds?, chosen: List<OfflineLayerOption>, features: Set<OfflinePackages.Feature>): List<StoragePart> {
    if (plan == null || bounds == null) return emptyList()
    val more = MORE_LAYER_COLORS.iterator()
    val layers = chosen.map { option ->
        val color = when (option.id) {
            LayerOptions.BASEMAP_ID -> ThemeColor.Cobalt
            LayerOptions.TERRAIN_ID -> ThemeColor.Forest
            else -> if (more.hasNext()) more.next() else ThemeColor.Violet
        }
        StoragePart(option.id, "", plan.optionBytes[option.id] ?: 0.0, color)
    }
    val uses = OfflinePackages.Feature.entries.filter { it in features }.map { feature ->
        StoragePart(feature.name, "", OfflinePackages.estimateBytes(feature.packages, bounds), feature.color)
    }
    return layers + uses
}

@Composable
private fun SectionTitle(title: String, top: androidx.compose.ui.unit.Dp = 4.dp) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = top, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, icon: @Composable () -> Unit, onChange: (Boolean) -> Unit) {
    CompactListRow(
        onClick = if (enabled) ({ onChange(!checked) }) else null,
        leading = icon,
        headline = { Text(label) },
        trailing = { Switch(checked = checked, onCheckedChange = if (enabled) onChange else null, enabled = enabled, modifier = Modifier.padding(end = 12.dp)) },
    )
}

/** Pinned to the sheet's bottom: the summary or why Download is off, the meter, and the one action. */
@Composable
private fun Footer(
    offline: Boolean,
    tooLarge: Boolean,
    summary: String,
    free: String?,
    parts: List<StoragePart>,
    label: String,
    enabled: Boolean,
    onSave: () -> Unit,
) {
    val hidden = LocalSheetHiddenBottom.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().offset { IntOffset(0, -hidden().roundToInt()) }) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val style = MaterialTheme.typography.bodySmall
            when {
                offline -> Text(t("offlineMaps.new.needsConnection"), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                tooLarge -> Text(t("offlineMaps.new.tooLarge"), style = style, color = MaterialTheme.colorScheme.error)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(summary, style = style, modifier = Modifier.weight(1f))
                    free?.let { Text(it, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (!offline && !tooLarge && parts.any { it.bytes > 0 }) StorageMeter(parts)
            Button(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth(), contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(label)
            }
        }
    }
}
