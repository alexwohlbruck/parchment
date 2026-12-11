package app.parchment.components.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R

/**
 * Whether one setting follows the account or stays on this device, like the web's `SyncScopeToggle`:
 * a small cloud or phone after the row's title that opens a two-choice menu. [path] is the setting's
 * dot path from the preferences root.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScopeToggle(path: String, initiallyOpen: Boolean = false) {
    val store = LocalAppContainer.current.appPreferences.deviceOnly
    val keys by store.keys.collectAsStateWithLifecycle()
    val deviceOnly = path in keys
    var open by remember { mutableStateOf(initiallyOpen) }
    val label = stringResource(if (deviceOnly) R.string.settings__sync__deviceOnly else R.string.settings__sync__synced)

    Box(Modifier.padding(start = 4.dp)) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) {
            // Small in layout so the row keeps its height; Compose widens a small target's touch area to 48 dp.
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                IconButton(onClick = { open = true }, modifier = Modifier.size(TARGET).semantics { contentDescription = label }) {
                    Icon(
                        painterResource(if (deviceOnly) R.drawable.ic_smartphone else R.drawable.ic_cloud),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(GLYPH),
                    )
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.settings__sync__title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            ScopeChoice(R.string.settings__sync__synced, R.drawable.ic_cloud, selected = !deviceOnly) {
                open = false
                store.setDeviceOnly(path, false)
            }
            ScopeChoice(R.string.settings__sync__deviceOnly, R.drawable.ic_smartphone, selected = deviceOnly) {
                open = false
                store.setDeviceOnly(path, true)
            }
        }
    }
}

@Composable
private fun ScopeChoice(label: Int, icon: Int, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        trailingIcon = if (selected) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
        } else null,
        onClick = onClick,
    )
}

private val TARGET = 24.dp
private val GLYPH = 16.dp
