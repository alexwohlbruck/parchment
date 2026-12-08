package app.parchment.components.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.errorMessage
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.vehicles.Vehicles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.vehicles.VehicleDraft
import app.parchment.types.UserVehicle
import kotlinx.coroutines.launch

/** `VehicleSettingsSection.vue` in Settings → Navigation: the user's vehicles, driving first, with add, edit and their actions. */
@Composable
fun VehicleSettingsSection(flash: Boolean) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val translate = rememberTranslate()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vehicles by container.vehiclesStore.vehicles.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<UserVehicle?>(null) }
    var adding by remember { mutableStateOf(false) }
    fun run(work: suspend () -> Unit) = scope.launch {
        try {
            work()
        } catch (e: Exception) {
            container.historyStore.error(errorMessage(e, context.resources))
        }
    }
    val rows = if (vehicles.isEmpty()) listOf(SettingsRow(headline = t("settings.vehicles.empty")))
    else Vehicles.settingsOrder(vehicles).map { vehicle ->
        val location = Vehicles.locationLabel(vehicle, translate)
        SettingsRow(
            headline = Vehicles.displayName(vehicle, translate),
            supporting = if (vehicle.name.isNullOrEmpty()) location else "${Vehicles.typeLabel(vehicle.type, translate)} · $location",
            leading = { LucideIcon(Vehicles.icon(vehicle.type), 20.dp) },
            headlineAccessory = if (vehicle.isActive) {
                { ActiveBadge() }
            } else null,
            trailing = {
                VehicleMenu(
                    vehicle,
                    onActivate = { run { container.vehiclesStore.activate(vehicle.id) } },
                    onSetLocation = {
                        navigator.navigate(Route.TrackerDetail(vehicle.id))
                        container.vehiclesStore.startPick(vehicle) { navigator.navigate(Route.NavigationSettings(VEHICLES_SECTION)) }
                    },
                    onEdit = { editing = vehicle },
                    onDelete = { run { container.vehiclesStore.delete(vehicle.id) } },
                )
            },
        )
    }
    SettingsSection(
        rows,
        title = t("settings.vehicles.title"),
        footer = t("settings.vehicles.description"),
        flash = flash,
    )
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(t("settings.vehicles.add"), modifier = Modifier.padding(start = 8.dp))
    }
    if (adding) VehicleEditor(null, onDismiss = { adding = false }) { draft -> container.vehiclesStore.create(draft) }
    editing?.let { vehicle -> VehicleEditor(vehicle, onDismiss = { editing = null }) { draft -> container.vehiclesStore.update(vehicle.id, draft) } }
}

@Composable
private fun ActiveBadge() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.padding(start = 6.dp)) {
        Text(t("settings.vehicles.active"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun VehicleMenu(vehicle: UserVehicle, onActivate: () -> Unit, onSetLocation: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("settings.vehicles.actions.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(action: () -> Unit) = {
                open = false
                action()
            }
            if (!vehicle.isActive) {
                DropdownMenuItem({ Text(t("settings.vehicles.actions.setActive")) }, pick(onActivate), leadingIcon = { Icon(painterResource(R.drawable.ic_check), null) })
            }
            DropdownMenuItem({ Text(t("settings.vehicles.actions.setLocation")) }, pick(onSetLocation), leadingIcon = { Icon(painterResource(R.drawable.ic_my_location), null) })
            DropdownMenuItem({ Text(t("settings.vehicles.actions.edit")) }, pick(onEdit), leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) })
            DropdownMenuItem(
                { Text(t("settings.vehicles.actions.delete"), color = MaterialTheme.colorScheme.error) },
                pick(onDelete),
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null, tint = MaterialTheme.colorScheme.error) },
            )
        }
    }
}

/** Add or edit: name, type, and fuel type for the fuelled types only. */
@Composable
private fun VehicleEditor(vehicle: UserVehicle?, onDismiss: () -> Unit, save: suspend (VehicleDraft) -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(vehicle?.name.orEmpty()) }
    var type by remember { mutableStateOf(vehicle?.type ?: "car") }
    var energy by remember { mutableStateOf(vehicle?.energyType) }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(if (vehicle == null) "settings.vehicles.dialog.addTitle" else "settings.vehicles.dialog.editTitle")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t(if (vehicle == null) "settings.vehicles.dialog.addDescription" else "settings.vehicles.dialog.editDescription"), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it }, label = { Text(t("settings.vehicles.form.name")) }, placeholder = { Text(t("settings.vehicles.form.namePlaceholder")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Dropdown(t("settings.vehicles.form.type"), Vehicles.TYPES.map { it to Vehicles.typeLabel(it, translate) }, type, null) {
                    type = it ?: "car"
                    if (!Vehicles.isFuelled(type)) energy = null
                }
                if (Vehicles.isFuelled(type)) {
                    Dropdown(t("settings.vehicles.form.fuelType"), Vehicles.ENERGY_TYPES.map { it to translate("settings.vehicles.energyTypes.$it") }, energy, t("settings.vehicles.form.fuelTypePlaceholder")) { energy = it }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            save(VehicleDraft(type, energy.takeIf { Vehicles.isFuelled(type) }, name.trim().ifEmpty { null }))
                            onDismiss()
                        } catch (e: Exception) {
                            container.historyStore.error(errorMessage(e, context.resources))
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving,
            ) { Text(t(if (vehicle == null) "general.add" else "general.save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dropdown(label: String, options: List<Pair<String, String>>, selected: String?, placeholder: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = {
                    open = false
                    onSelect(id)
                })
            }
        }
    }
}
