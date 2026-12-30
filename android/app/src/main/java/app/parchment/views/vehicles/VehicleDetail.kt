package app.parchment.views.vehicles

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.friends.StatusDot
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.t
import app.parchment.components.vehicles.VEHICLES_SECTION
import app.parchment.components.vehicles.VehicleDisc
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.vehicles.Vehicles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.AttributedValue
import app.parchment.types.Place
import app.parchment.views.map.LocalSheetLower
import java.time.Instant

private const val VEHICLE_ZOOM = 15.0

/** `VehicleDetail.vue`, laid out like a friend's page: where the vehicle was left, directions there, and its details. */
@Composable
fun VehicleDetail(route: Route.TrackerDetail) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val lower = LocalSheetLower.current
    val translate = rememberTranslate()
    val vehicles by container.vehiclesStore.vehicles.collectAsStateWithLifecycle()
    val loaded by container.vehiclesStore.loaded.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val vehicle = vehicles.firstOrNull { it.id == route.id }
    var flown by remember { mutableStateOf(false) }

    LaunchedEffect(route.id) { container.vehiclesStore.refresh() }
    LaunchedEffect(vehicle == null, loaded) { if (vehicle == null && loaded) navigator.replace(Route.Lookout) }
    LaunchedEffect(vehicle?.lastKnownLocation, map.isStyleLoaded) {
        val point = vehicle?.lastKnownLocation ?: return@LaunchedEffect
        if (flown || !map.isStyleLoaded) return@LaunchedEffect
        flown = true
        map.flyTo(point, VEHICLE_ZOOM)
    }
    if (vehicle == null) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val staleness = Vehicles.staleness(vehicle, tick)
    val name = Vehicles.displayName(vehicle, translate)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            VehicleDisc(vehicle, 80.dp, filled = vehicle.lastKnownLocation != null && staleness.isRecent)
            Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            if (!vehicle.name.isNullOrEmpty()) Text(Vehicles.typeLabel(vehicle.type, translate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                Modifier.padding(top = 4.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val updated = parseIsoMillis(vehicle.locationUpdatedAt)
                if (vehicle.lastKnownLocation == null || updated == null) {
                    Icon(painterResource(R.drawable.ic_location_off), contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(t(if (vehicle.lastKnownLocation == null) "lookout.trackers.noLocationSet" else "settings.vehicles.location.set"), style = MaterialTheme.typography.labelMedium)
                } else {
                    val label = t(if (staleness.isRecent) "general.updated" else "general.lastSeen")
                    val ago = formatTimeAgo(Instant.ofEpochMilli(updated), translate, Instant.ofEpochMilli(tick), absoluteAfterDays = Int.MAX_VALUE)
                    StatusDot(!staleness.isRecent)
                    Text(listOf(label, ago).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val point = vehicle.lastKnownLocation ?: return@Button
                        container.directionsStore.directionsTo(Place(id = "vehicle:${vehicle.id}", name = AttributedValue(name, "vehicle"), placeType = AttributedValue("vehicle", "vehicle")), point)
                        navigator.navigate(Route.Directions(container.directionsStore.query()))
                    },
                    enabled = vehicle.lastKnownLocation != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(t("directions.title"), modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = {
                    lower()
                    container.vehiclesStore.startPick(vehicle) {}
                }) {
                    Icon(painterResource(R.drawable.ic_my_location), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(t("lookout.trackers.setLocation"), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        val details = buildList {
            add(t("general.type") to Vehicles.typeLabel(vehicle.type, translate))
            vehicle.energyType?.let { add(t("lookout.trackers.fuel") to translate("settings.vehicles.energyTypes.$it")) }
            add(t("lookout.trackers.status") to t(if (vehicle.isActive) "settings.vehicles.active" else "lookout.trackers.inactive"))
            vehicle.locationSource?.takeIf { it != "manual" }?.let { add(t("lookout.trackers.source") to translate("lookout.trackers.sources.$it")) }
        }
        SettingsSection(details.map { (label, value) -> SettingsRow(headline = label, trailing = { Text(value, style = MaterialTheme.typography.bodyMedium) }) })
        SettingsSection(
            listOf(
                SettingsRow(
                    headline = t("lookout.trackers.manage"),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_settings)) },
                    trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    onClick = { navigator.navigate(Route.NavigationSettings(VEHICLES_SECTION)) },
                ),
            ),
        )
    }
}
