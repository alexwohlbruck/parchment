package app.parchment.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

class SettingsRow(
    val headline: String,
    val supporting: String? = null,
    val leading: (@Composable () -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
)

/** A group of rows drawn as one segmented block, with an optional title and footer like the web's `SettingsSection`. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsSection(
    rows: List<SettingsRow>,
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        rows.forEachIndexed { index, row ->
            val shapes = ListItemDefaults.segmentedShapes(index, rows.size)
            val supporting = row.supporting?.let { @Composable { Text(it) } }
            if (row.onClick != null) {
                SegmentedListItem(
                    onClick = row.onClick,
                    shapes = shapes,
                    leadingContent = row.leading,
                    trailingContent = row.trailing,
                    supportingContent = supporting,
                ) { Text(row.headline) }
            } else {
                SegmentedListItem(
                    shapes = shapes,
                    leadingContent = row.leading,
                    trailingContent = row.trailing,
                    supportingContent = supporting,
                ) { Text(row.headline) }
            }
        }
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
    }
}
