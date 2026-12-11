package app.parchment.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R

/** A setting that turns on and off; tapping anywhere on the row flips it. [syncPath] adds its sync scope control. */
@Composable
fun switchRow(
    title: Int,
    icon: Int,
    checked: Boolean,
    supporting: String? = null,
    syncPath: String? = null,
    onChange: (Boolean) -> Unit,
) = switchRow(stringResource(title), { SettingsIcon(painterResource(icon)) }, checked, supporting, syncPath, onChange)

fun switchRow(
    headline: String,
    leading: @Composable () -> Unit,
    checked: Boolean,
    supporting: String? = null,
    syncPath: String? = null,
    onChange: (Boolean) -> Unit,
) = SettingsRow(
    headline = headline,
    supporting = supporting,
    headlineAccessory = syncPath?.let { { SyncScopeToggle(it) } },
    leading = leading,
    trailing = { Switch(checked = checked, onCheckedChange = null) },
    onClick = { onChange(!checked) },
)

/** A row whose value opens an exposed dropdown menu of [options], `id to label`, the current one checked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun menuRow(
    title: Int,
    icon: Int,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    supporting: String? = null,
    syncPath: String? = null,
    optionIcon: (@Composable (String) -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    syncMenuOpen: Boolean = false,
): SettingsRow = menuRow(
    stringResource(title), { SettingsIcon(painterResource(icon)) }, options, selected, onSelect,
    supporting, syncPath, optionIcon, initiallyExpanded, syncMenuOpen,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun menuRow(
    headline: String,
    leading: @Composable () -> Unit,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    supporting: String? = null,
    syncPath: String? = null,
    optionIcon: (@Composable (String) -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    syncMenuOpen: Boolean = false,
): SettingsRow {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    return SettingsRow(
        headline = headline,
        supporting = supporting,
        headlineAccessory = syncPath?.let { { SyncScopeToggle(it, initiallyOpen = syncMenuOpen) } },
        leading = leading,
        onClick = { expanded = true },
        trailing = {
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                Row(
                    Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    optionIcon?.let { Box(Modifier.padding(end = 4.dp)) { it(selected) } }
                    Text(
                        options.find { it.first == selected }?.second.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = VALUE_MAX_WIDTH),
                    )
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for ((id, label) in options) {
                        DropdownMenuItem(
                            text = { Text(label) },
                            leadingIcon = optionIcon?.let { { it(id) } },
                            trailingIcon = if (id == selected) {
                                { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                            } else null,
                            onClick = {
                                expanded = false
                                onSelect(id)
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                        )
                    }
                }
            }
        },
    )
}

/** Leaves the title room on a phone; a longer value wraps under itself. */
private val VALUE_MAX_WIDTH = 112.dp
