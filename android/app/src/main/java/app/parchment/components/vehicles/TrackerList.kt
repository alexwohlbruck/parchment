package app.parchment.components.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.friends.StatusDot
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.errorMessage
import app.parchment.components.ui.t
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.vehicles.Vehicles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.UserVehicle
import app.parchment.views.map.LocalSheetLower
import kotlinx.coroutines.launch

private const val VEHICLE_ZOOM = 15.0

/** A vehicle's type glyph on a disc: inverse while located (or [filled]), muted when not. */
@Composable
fun VehicleDisc(vehicle: UserVehicle, size: Dp, filled: Boolean = vehicle.lastKnownLocation != null) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = if (filled) colors.inverseSurface else colors.surfaceVariant, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            LucideIcon(Vehicles.icon(vehicle.type), size * 0.5f, tint = if (filled) colors.inverseOnSurface else colors.onSurfaceVariant)
        }
    }
}

/** `VehicleList.vue`: located vehicles first, then under "No location" the rest, each with its actions. */
@Composable
fun TrackerList() {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val vehicles by container.vehiclesStore.vehicles.collectAsStateWithLifecycle()
    val loading by container.vehiclesStore.loading.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { container.vehiclesStore.refresh() }
    if (vehicles.isEmpty() && !loading) {
        EmptyState(t("lookout.trackers.empty"), null, action = t("lookout.trackers.addVehicles") to { navigator.navigate(Route.NavigationSettings(VEHICLES_SECTION)) }) {
            Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, modifier = Modifier.size(32.dp))
        }
        return
    }
    val located = vehicles.filter { it.lastKnownLocation != null }
    val unlocated = vehicles.filter { it.lastKnownLocation == null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (located.isNotEmpty()) item(key = "located") { SettingsSection(located.map { trackerRow(it) }, Modifier.animateItem()) }
        if (unlocated.isNotEmpty()) {
            item(key = "unlocated") {
                SettingsSection(unlocated.map { trackerRow(it) }, Modifier.animateItem(), title = if (located.isNotEmpty()) t("lookout.trackers.noLocation") else null)
            }
        }
    }
}

@Composable
private fun trackerRow(vehicle: UserVehicle): SettingsRow {
    val navigator = LocalAppNavigator.current
    val translate = rememberTranslate()
    val located = vehicle.lastKnownLocation != null
    val typeLine = listOfNotNull(Vehicles.typeLabel(vehicle.type, translate), vehicle.energyType?.let { translate("settings.vehicles.energyTypes.$it") }).joinToString(" · ")
    return SettingsRow(
        headline = Vehicles.displayName(vehicle, translate),
        supporting = if (located) typeLine else null,
        leading = { VehicleDisc(vehicle, 40.dp) },
        caption = { TrackerLocationLine(vehicle, translate) },
        trailing = { TrackerMenu(vehicle) },
        onClick = { navigator.navigate(Route.TrackerDetail(vehicle.id)) },
    )
}

/** A dot (primary while fresh or aging) and when it was set, or a crossed-out pin and "No location set". */
@Composable
fun TrackerLocationLine(vehicle: UserVehicle, translate: Translate) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (vehicle.lastKnownLocation == null) {
            Icon(painterResource(R.drawable.ic_location_off), contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(translate("lookout.trackers.noLocationSet"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            StatusDot(!Vehicles.staleness(vehicle).isRecent)
            Text(Vehicles.locationLabel(vehicle, translate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Show on map, Set location, Set as active, then Manage vehicles. */
@Composable
private fun TrackerMenu(vehicle: UserVehicle) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val lower = LocalSheetLower.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    fun item(label: String, icon: Int, action: () -> Unit) = Triple(label, icon, action)
    val items = listOfNotNull(
        vehicle.lastKnownLocation?.let { point -> item(t("lookout.trackers.showOnMap"), R.drawable.ic_near_me) { lower(); map.flyTo(point, VEHICLE_ZOOM) } },
        item(t("lookout.trackers.setLocation"), R.drawable.ic_my_location) {
            lower()
            container.vehiclesStore.startPick(vehicle) {}
        },
        if (!vehicle.isActive) item(t("settings.vehicles.actions.setActive"), R.drawable.ic_check) {
            scope.launch { runCatching { container.vehiclesStore.activate(vehicle.id) }.onFailure { container.historyStore.error(errorMessage(it, context.resources)) } }
        } else null,
        item(t("lookout.trackers.manage"), R.drawable.ic_settings) { navigator.navigate(Route.NavigationSettings(VEHICLES_SECTION)) },
    )
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, icon, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

const val VEHICLES_SECTION = "vehicles"
