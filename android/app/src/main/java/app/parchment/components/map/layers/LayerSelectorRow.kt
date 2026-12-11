package app.parchment.components.map.layers

import app.parchment.components.ui.rememberChevronRotation
import app.parchment.components.ui.DisclosureContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
import app.parchment.lib.i18n.t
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
    /** A custom group's layers and groups, each with its own switch. */
    val children: List<SelectorNode> = emptyList(),
) {
    val hasOptions get() = appearances.size > 1 || filters.isNotEmpty() || children.isNotEmpty()
}

private val CHEVRON_SIZE = 20.dp

/** Options sit under the name: past the chevron, its gap and the icon. */
private val ROW_HEIGHT = 48.dp
private val OPTIONS_INSET = 16.dp + CHEVRON_SIZE + 8.dp + ItemIconSize.Xs.tile + 8.dp

@Composable
fun LayerSelectorRow(
    node: SelectorNode,
    expanded: Boolean,
    paths: LayerAppearanceCatalog,
    onToggleExpanded: () -> Unit,
) {
    val rotation = rememberChevronRotation(expanded, degrees = 90f)
    Column {
        Row(
            modifier = (if (node.hasOptions) Modifier.clickable(onClick = onToggleExpanded) else Modifier)
                .fillMaxWidth()
                .heightIn(min = ROW_HEIGHT)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
            ItemIcon(node.icon?.removeSuffix("Icon") ?: "Layers3", size = ItemIconSize.Xs, plain = true)
            Text(
                node.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (node.hasOptions && node.visible && !expanded) node.appearance?.let {
                Text(
                    t(it.name),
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
        DisclosureContent(node.hasOptions && node.visible && expanded) {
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
        for (child in node.children) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ItemIcon(child.icon?.removeSuffix("Icon") ?: "Layers3", size = ItemIconSize.Xs, plain = true)
                Text(child.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Switch(checked = child.visible, onCheckedChange = child.onToggle, modifier = Modifier.semantics { contentDescription = child.name })
            }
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
