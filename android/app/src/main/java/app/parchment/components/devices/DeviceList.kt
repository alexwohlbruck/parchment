package app.parchment.components.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.devices.DeviceOffer
import app.parchment.lib.devices.DeviceView
import app.parchment.lib.devices.Devices
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import java.time.Instant
import kotlinx.coroutines.launch

/** `DeviceList.vue`, as Google Maps lists places: this device first, then the primary, then by last report. */
@Composable
fun DeviceList() {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val map = LocalMapCanvasState.current
    val store = container.devicesStore
    val devices by store.devices.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val configs by container.locationSharingStore.configs.collectAsStateWithLifecycle()
    val sharing = remember(configs, tick) { container.locationSharingStore.active(tick).isNotEmpty() }
    var removing by remember { mutableStateOf<DeviceView?>(null) }

    LaunchedEffect(Unit) { if (!loaded) store.load() }
    DisposableEffect(Unit) {
        store.listOpen.value = true
        onDispose { store.listOpen.value = false }
    }
    if (!loaded && devices.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (devices.isEmpty()) {
        EmptyState(t("friends.devices.empty"), null) { LucideIcon("Smartphone", 32.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    val offer = Devices.offer(devices, sharing, tick)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        if (offer != null) item(key = "offer") { DeviceOfferCard(offer, Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) }
        item(key = "devices") {
            SettingsSection(
                Devices.sorted(devices).map { device ->
                    deviceRow(
                        device, tick,
                        onOpen = { navigator.navigate(Route.DeviceDetail(device.id)) },
                        onShowOnMap = device.location?.let { location -> { map.flyTo(location.coordinates, SHOW_ON_MAP_ZOOM) } },
                        onUpdate = { scope.launch { store.locate(device.id) } },
                        onRemove = { removing = device },
                    )
                },
                Modifier.padding(horizontal = 16.dp),
                title = t("friends.devices.title"),
            )
        }
    }
    removing?.let { RemoveDeviceDialog(it) { removing = null } }
}

@Composable
fun deviceRow(
    device: DeviceView,
    now: Long,
    onOpen: () -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
    onShowOnMap: (() -> Unit)? = null,
): SettingsRow {
    val translate = rememberTranslate()
    val name = deviceName(device)
    val whenText = device.locationUpdatedAt?.let { formatTimeAgo(Instant.ofEpochMilli(it), translate, Instant.ofEpochMilli(now)) } ?: t("friends.devices.noLocation")
    return SettingsRow(
        headline = name,
        supporting = listOfNotNull(
            t("friends.devices.thisDevice").takeIf { device.isCurrent },
            t("friends.devices.primary").takeIf { device.isPrimary },
            whenText,
        ).joinToString(" · "),
        leading = { DeviceDisc(device, 40.dp, Devices.isFresh(device, now)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                device.location?.battery?.let { BatteryText(it, device.location.batteryCharging == true) }
                if (!device.isCurrent) DeviceMenu(onUpdate, onRemove, onShowOnMap)
            }
        },
        onClick = onOpen,
    )
}

/** Its own name, or "Phone" / "Tablet" until the name is sealed. */
@Composable
fun deviceName(device: DeviceView) = device.info?.name?.takeIf { it.isNotEmpty() } ?: t(if (device.isTablet) "friends.devices.kind.tabletTitle" else "friends.devices.kind.phoneTitle")

@Composable
fun BatteryText(level: Double, charging: Boolean) {
    val low = level <= LOW_BATTERY && !charging
    val color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (charging) Icon(painterResource(R.drawable.ic_electric_bolt), contentDescription = null, modifier = Modifier.size(14.dp), tint = color)
        Text(t("friends.devices.battery", mapOf("n" to (level * 100).toInt())), style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** The device glyph on a 40 dp disc, filled while fresh, with the battery as a ring around it. */
@Composable
fun DeviceDisc(device: DeviceView, size: Dp, fresh: Boolean) {
    val colors = MaterialTheme.colorScheme
    val battery = device.location?.battery
    Box(contentAlignment = Alignment.Center) {
        if (battery != null) {
            CircularProgressIndicator(
                progress = { battery.toFloat() },
                modifier = Modifier.size(size + 6.dp),
                color = if (battery <= LOW_BATTERY) colors.error else colors.primary,
                trackColor = colors.surfaceContainerHighest,
                strokeWidth = if (size > 48.dp) 3.dp else 2.dp,
                gapSize = 0.dp,
            )
        }
        Surface(Modifier.size(size), shape = CircleShape, color = if (fresh) colors.primary else colors.surfaceContainerHighest) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(if (device.isTablet) R.drawable.ic_tablet_android else R.drawable.ic_smartphone),
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.5f),
                    tint = if (fresh) colors.onPrimary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeviceMenu(onUpdate: () -> Unit, onRemove: () -> Unit, onShowOnMap: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            onShowOnMap?.let { show ->
                DropdownMenuItem(
                    text = { Text(t("friends.devices.showOnMap")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_location_on), contentDescription = null) },
                    onClick = {
                        open = false
                        show()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(t("friends.devices.update")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                onClick = {
                    open = false
                    onUpdate()
                },
            )
            DropdownMenuItem(
                text = { Text(t("friends.devices.remove"), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}

/** *When the primary goes away*: why nothing is shared, and the one tap that fixes it. */
@Composable
fun DeviceOfferCard(offer: DeviceOffer, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val switching by container.devicesStore.switching.collectAsStateWithLifecycle()
    val message = when (offer) {
        DeviceOffer.NoPrimary -> t("friends.devices.noPrimary")
        is DeviceOffer.Quiet -> t("friends.devices.primaryQuiet", mapOf("name" to deviceName(offer.primary)))
    }
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Button(onClick = { scope.launch { container.devicesStore.makePrimary(container::showError) } }, enabled = !switching) {
            Text(useThisTitle())
        }
    }
}

/** "Use this phone as my location", named for this device. */
@Composable
fun useThisTitle(): String {
    val container = LocalAppContainer.current
    return t("friends.devices.useThis", mapOf("kind" to t("friends.devices.kind.${container.devicesStore.formFactor()}")))
}

@Composable
fun RemoveDeviceDialog(device: DeviceView, onDone: (removed: Boolean) -> Unit) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text(t("friends.devices.removeTitle", mapOf("name" to deviceName(device)))) },
        text = { Text(t("friends.devices.removeConfirmation")) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    container.devicesStore.remove(device.id, container::showError)
                    onDone(true)
                }
            }) { Text(t("friends.devices.remove"), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text(t("general.cancel")) } },
    )
}

private const val LOW_BATTERY = 0.2

private const val SHOW_ON_MAP_ZOOM = 15.0
