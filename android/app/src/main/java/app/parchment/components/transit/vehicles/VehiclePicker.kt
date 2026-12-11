package app.parchment.components.transit.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.rememberTranslate

/** One vehicle as the picker lists it: "Near {stop}", how far it is from you, and whether it's the closest. */
data class VehicleChoice(val id: String, val near: String, val distance: String?, val closest: Boolean)

/**
 * The line page's vehicle picker (`TransitRouteDetailPanel.vue`) as an M3 exposed dropdown: "{count} {type} active"
 * until one is chosen. Choosing the chosen one again lets it go.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehiclePicker(choices: List<VehicleChoice>, selected: String?, placeholder: String, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    var expanded by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.id == selected }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        Row(
            Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LucideIcon("Radio", 20.dp, tint = MaterialTheme.colorScheme.primary)
            Text(
                current?.let { t("place.transit.nearStop", mapOf("stop" to it.near)) } ?: placeholder,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(t("place.transit.nearStop", mapOf("stop" to choice.near))) },
                    leadingIcon = if (choice.closest) ({ LucideIcon("LocateFixed", 18.dp) }) else null,
                    trailingIcon = choice.distance?.let { d -> { Text(listOfNotNull(t("place.transit.closestVehicle").takeIf { choice.closest }, d).joinToString(" · "), style = MaterialTheme.typography.labelLarge) } },
                    onClick = {
                        expanded = false
                        onSelect(choice.id.takeIf { it != selected })
                    },
                )
            }
        }
    }
}
