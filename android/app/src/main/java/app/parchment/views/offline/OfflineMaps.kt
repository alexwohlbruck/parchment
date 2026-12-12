package app.parchment.views.offline

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import app.parchment.components.ui.LucideIcon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.offline.KeepUntilDatePicker
import app.parchment.components.offline.OfflineRegionLayerEffect
import app.parchment.components.offline.RegionRow
import app.parchment.components.offline.RegionRowActions
import app.parchment.components.offline.offlineAreaAt
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.RenameDialog
import app.parchment.components.ui.t
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.offline.formatBytes
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.offline.OfflineStore
import app.parchment.types.Coordinates
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineRegion
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val FIT_MAX_ZOOM = 16.0
private const val FIT_DURATION_MS = 600

/** `OfflineMaps.vue`: the selected server's saved areas, their rectangles on the map, and the storage they use. */
@Composable
fun OfflineMaps(@Suppress("UNUSED_PARAMETER") route: Route) {
    val container = LocalAppContainer.current
    val store = container.offlineStore
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val regions by store.regions.collectAsStateWithLifecycle(store.regionsNow())
    val percents by store.percents.collectAsStateWithLifecycle()
    val freeBytes by store.freeBytes.collectAsStateWithLifecycle()
    val overlay by store.overlay.collectAsStateWithLifecycle()
    val watches by container.watchLink.watches.collectAsStateWithLifecycle()
    val toWatch by container.watchLink.offlineToWatch.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<OfflineRegion?>(null) }
    var deleting by remember { mutableStateOf<OfflineRegion?>(null) }
    var pickingDate by remember { mutableStateOf<OfflineRegion?>(null) }
    val density = LocalDensity.current
    val edgePx = with(density) { 48.dp.toPx().toDouble() }
    val statusPx = WindowInsets.statusBars.getTop(density).toDouble()

    DisposableEffect(map) {
        store.overlay.value = OfflineStore.Overlay()
        store.refreshFreeSpace()
        map.onMapTap = { _, point ->
            map.screenLocation(point)?.let { (x, y) -> map.offlineAreaAt(android.graphics.PointF(x, y)) }?.let { navigator.navigate(Route.OfflineMapsEdit(it)) }
        }
        onDispose {
            store.overlay.value = null
            map.onMapTap = null
        }
    }
    LaunchedEffect(map.isStyleLoaded) {
        if (!map.isStyleLoaded) return@LaunchedEffect
        val all = OfflineBounds.around(store.regionsNow().flatMap { listOf(Coordinates(it.bounds.south, it.bounds.west), Coordinates(it.bounds.north, it.bounds.east)) })
            ?: return@LaunchedEffect
        map.fitBounds(all.toGeometryBounds(), Padding(statusPx + edgePx, edgePx, map.bottomPadding + edgePx, edgePx), FIT_MAX_ZOOM, FIT_DURATION_MS, north = true)
    }
    LaunchedEffect(store) {
        store.readyCount.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    }
    OfflineRegionLayerEffect(map, regions, overlay?.highlighted, MaterialTheme.colorScheme.primary)

    val actions = RegionRowActions(
        open = { navigator.navigate(Route.OfflineMapsEdit(it.id)) },
        pause = { store.pause(it.id) },
        resume = { store.resume(it.id) },
        update = { region -> scope.launch { store.update(region.id) } },
        keep = { region, day -> store.setKeepUntil(region.id, day) },
        pickDate = { pickingDate = it },
        rename = { renaming = it },
        delete = { deleting = it },
        press = { id -> if (store.overlay.value != null) store.overlay.value = OfflineStore.Overlay(highlighted = id) },
    )

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("offlineMaps.title")) {
            if (regions.isNotEmpty()) {
                IconButton(onClick = { navigator.navigate(Route.OfflineMapsNew) }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = t("offlineMaps.create"))
                }
            }
        }
        if (regions.isEmpty()) {
            Empty { navigator.navigate(Route.OfflineMapsNew) }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                items(regions, key = { it.id }) { region -> RegionRow(region, percents[region.id] ?: store.percent(region), actions) }
                if (watches.isNotEmpty()) item(key = "watch") {
                    ListItem(
                        headlineContent = { Text(t("watch.offline.syncToWatch")) },
                        leadingContent = { LucideIcon("Watch", 20.dp) },
                        trailingContent = { Switch(checked = toWatch, onCheckedChange = null) },
                        modifier = Modifier.toggleable(toWatch, role = Role.Switch, onValueChange = container.watchLink::setOfflineToWatch),
                    )
                }
                val used = regions.sumOf { it.bytes }
                if (used > 0) item(key = "storage") {
                    Text(
                        t("offlineMaps.storage", mapOf("used" to formatBytes(used.toDouble()), "free" to formatBytes(freeBytes.toDouble()))),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }

    renaming?.let { region ->
        RenameDialog(t("offlineMaps.rename.title"), region.name, onDismiss = { renaming = null }) { store.rename(region.id, it) }
    }
    deleting?.let { region ->
        ConfirmDialog(
            title = t("offlineMaps.delete.title"),
            text = t("offlineMaps.delete.description", mapOf("name" to region.name)),
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { store.remove(region.id) } },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
    pickingDate?.let { region ->
        KeepUntilDatePicker(region.keepUntil, choose = { store.setKeepUntil(region.id, it) }, dismiss = { pickingDate = null })
    }
}

/** No areas yet: Google Maps' centred icon, title, description and a filled button. */
@Composable
private fun Empty(create: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_cloud_download), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
        Text(t("offlineMaps.empty.title"), style = MaterialTheme.typography.titleMedium)
        Text(
            t("offlineMaps.empty.description"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        Button(onClick = create, modifier = Modifier.padding(top = 20.dp)) { Text(t("offlineMaps.create")) }
    }
}
