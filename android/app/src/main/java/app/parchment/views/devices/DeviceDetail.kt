package app.parchment.views.devices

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.devices.BatteryText
import app.parchment.components.devices.DeviceDisc
import app.parchment.components.devices.RemoveDeviceDialog
import app.parchment.components.devices.deviceName
import app.parchment.components.devices.useThisTitle
import app.parchment.components.friends.StatusDot
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.t
import app.parchment.lib.devices.Devices
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.types.AttributedValue
import app.parchment.types.Place
import java.time.Instant
import kotlinx.coroutines.launch

/** `DeviceDetail.vue`, as 20g's tracker page: where it last reported, battery and system, Update location, and the switch. */
@Composable
fun DeviceDetail(route: Route.DeviceDetail) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val map = LocalMapCanvasState.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    val store = container.devicesStore
    val devices by store.devices.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val locating by store.locating.collectAsStateWithLifecycle()
    val switching by store.switching.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val device = devices.firstOrNull { it.id == route.id }
    var flown by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    LaunchedEffect(route.id) { if (!loaded) store.load() }
    DisposableEffect(route.id) {
        store.openDeviceId.value = route.id
        onDispose { if (store.openDeviceId.value == route.id) store.openDeviceId.value = null }
    }
    LaunchedEffect(device == null, loaded) { if (device == null && loaded) navigator.replace(Route.Lookout) }
    LaunchedEffect(device?.location?.coordinates, map.isStyleLoaded) {
        val point = device?.location?.coordinates ?: return@LaunchedEffect
        if (flown || !map.isStyleLoaded) return@LaunchedEffect
        flown = true
        map.flyTo(point, DEVICE_ZOOM)
    }
    if (device == null) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val name = deviceName(device)
    val fresh = Devices.isFresh(device, tick)
    val updating = locating.containsKey(device.id) && store.isUpdating(device.id, tick)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DeviceDisc(device, 80.dp, fresh)
            Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            device.info?.model?.takeIf { it != name }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (device.isPrimary) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t("friends.devices.primary"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(
                Modifier.padding(top = 4.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val updated = device.locationUpdatedAt
                when {
                    updating -> {
                        CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        Text(t("friends.devices.updating"), style = MaterialTheme.typography.labelMedium)
                    }
                    updated == null -> {
                        Icon(painterResource(R.drawable.ic_location_off), contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(t("friends.devices.noLocation"), style = MaterialTheme.typography.labelMedium)
                    }
                    else -> {
                        StatusDot(!fresh)
                        val ago = formatTimeAgo(Instant.ofEpochMilli(updated), translate, Instant.ofEpochMilli(tick), absoluteAfterDays = Int.MAX_VALUE)
                        Text(listOf(t(if (fresh) "friends.detail.recentlySeen" else "friends.detail.lastSeen"), ago).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val point = device.location?.coordinates ?: return@Button
                        container.directionsStore.directionsTo(Place(id = "device:${device.id}", name = AttributedValue(name, "device"), placeType = AttributedValue("device", "device")), point)
                        navigator.navigate(Route.Directions(container.directionsStore.query()))
                    },
                    enabled = device.location != null && !device.isCurrent,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(t("friends.detail.directions"), modifier = Modifier.padding(start = 8.dp))
                }
                FilledTonalButton(onClick = { scope.launch { store.locate(device.id) } }, enabled = !updating, modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(t("friends.devices.update"), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        val details = buildList {
            device.location?.battery?.let { add(SettingsRow(headline = t("friends.detail.battery"), trailing = { BatteryText(it, device.location.batteryCharging == true) })) }
            val last = device.locationUpdatedAt?.let { formatTimeAgo(Instant.ofEpochMilli(it), translate, Instant.ofEpochMilli(tick), absoluteAfterDays = Int.MAX_VALUE) }
            add(SettingsRow(headline = t("friends.devices.lastReport"), trailing = { Text(last ?: t("friends.devices.noLocation"), style = MaterialTheme.typography.bodyMedium) }))
            device.osVersion?.let { os ->
                val system = if (device.platform == "ios") (if (device.isTablet) "iPadOS" else "iOS") else "Android"
                add(SettingsRow(headline = t("friends.devices.system"), trailing = { Text("$system $os", style = MaterialTheme.typography.bodyMedium) }))
            }
            device.appVersion?.let { add(SettingsRow(headline = t("friends.devices.appVersion"), trailing = { Text(it, style = MaterialTheme.typography.bodyMedium) })) }
        }
        SettingsSection(details)
        if (device.isCurrent && !device.isPrimary) {
            Button(onClick = { scope.launch { store.makePrimary(container::showError) } }, enabled = !switching, modifier = Modifier.fillMaxWidth()) {
                Text(useThisTitle())
            }
        }
        if (!device.isCurrent) {
            SettingsSection(listOf(SettingsRow(headline = t("friends.devices.remove"), destructive = true, onClick = { removing = true })))
        }
    }
    if (removing) RemoveDeviceDialog(device) { removed ->
        removing = false
        if (removed) navigator.replace(Route.Lookout)
    }
}

private const val DEVICE_ZOOM = 15.0
