package app.parchment.components.map.layers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.lib.layers.LayerAppearance
import app.parchment.lib.layers.LayerAppearanceCatalog

/**
 * A row of the layers sheet, as the web's `SelectorNode`: a layer, a built-in group's one switch, or a
 * filter. A built-in group's appearances and [filters] are its options, shown under it while it is on and expanded.
 */
class SelectorNode(
    val id: String,
    val name: String,
    val icon: String?,
    val visible: Boolean,
    val onToggle: (Boolean) -> Unit,
    val appearances: List<LayerAppearance> = emptyList(),
    val appearance: LayerAppearance? = null,
    val onAppearance: (String) -> Unit = {},
    val filters: List<SelectorNode> = emptyList(),
) {
    val hasOptions get() = appearances.size > 1 || filters.isNotEmpty()
}

private val CHEVRON_SIZE = 20.dp

/** Options sit under the name: past the chevron, its gap and the icon. */
private val OPTIONS_INSET = 16.dp + CHEVRON_SIZE + 4.dp + ItemIconSize.Md.tile + 16.dp

@Composable
fun LayerSelectorRow(
    node: SelectorNode,
    expanded: Boolean,
    paths: LayerAppearanceCatalog,
    onToggleExpanded: () -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 90f else 0f, label = "chevron")
    Column {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = if (node.hasOptions) Modifier.clickable(onClick = onToggleExpanded) else Modifier,
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (node.hasOptions) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CHEVRON_SIZE).rotate(rotation),
                        )
                    } else {
                        Spacer(Modifier.size(CHEVRON_SIZE))
                    }
                    ItemIcon(node.icon?.removeSuffix("Icon") ?: "Layers3", size = ItemIconSize.Md, plain = true)
                }
            },
            headlineContent = { Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (node.hasOptions && node.visible && !expanded) node.appearance?.let {
                        Text(
                            webString(it.name),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Switch(
                        checked = node.visible,
                        onCheckedChange = node.onToggle,
                        modifier = Modifier.semantics { contentDescription = node.name },
                    )
                }
            },
        )
        AnimatedVisibility(node.hasOptions && node.visible && expanded) {
            LayerOptions(node, paths, Modifier.padding(start = OPTIONS_INSET, end = 16.dp, bottom = 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayerOptions(node: SelectorNode, catalog: LayerAppearanceCatalog, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val appearance = node.appearance
        if (node.appearances.size > 1 && appearance != null) {
            LayerAppearancePicker(node.appearances, appearance.id, catalog.paths, node.onAppearance)
        }
        if (node.filters.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (filter in node.filters) {
                    FilterChip(
                        selected = filter.visible,
                        onClick = { filter.onToggle(!filter.visible) },
                        label = { Text(filter.name) },
                        modifier = Modifier.semantics { this.role = Role.Checkbox },
                    )
                }
            }
        }
    }
}
