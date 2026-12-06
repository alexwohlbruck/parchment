package app.parchment.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.TextPlaceholder

class SettingsRow(
    val headline: String,
    val supporting: String? = null,
    val leading: (@Composable () -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    /** Draws the text as placeholders, for a row whose data hasn't loaded. */
    val loading: Boolean = false,
    /** An action that can't be undone in place, such as signing out. */
    val destructive: Boolean = false,
    /** A short tag beside the headline, such as "Experimental". */
    val badge: String? = null,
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
            val supporting: (@Composable () -> Unit)? = when {
                row.loading -> { { TextPlaceholder(SUPPORTING_PLACEHOLDER) } }
                row.supporting != null -> { { Text(row.supporting, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                else -> null
            }
            val headline = @Composable {
                when {
                    row.loading -> TextPlaceholder(HEADLINE_PLACEHOLDER)
                    row.destructive -> Text(row.headline, color = MaterialTheme.colorScheme.error)
                    row.badge != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.headline, modifier = Modifier.weight(1f, fill = false))
                        SettingsBadge(row.badge)
                    }
                    else -> Text(row.headline)
                }
            }
            if (row.onClick != null) {
                SegmentedListItem(
                    onClick = row.onClick,
                    shapes = shapes,
                    leadingContent = row.leading,
                    trailingContent = row.trailing,
                    supportingContent = supporting,
                ) { headline() }
            } else {
                SegmentedListItem(
                    shapes = shapes,
                    leadingContent = row.leading,
                    trailingContent = row.trailing,
                    supportingContent = supporting,
                ) { headline() }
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

@Composable
private fun SettingsBadge(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private val HEADLINE_PLACEHOLDER = 120.dp
private val SUPPORTING_PLACEHOLDER = 180.dp
