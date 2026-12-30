package app.parchment.components.place.widgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.place.details.DetailHandlers
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.OsmTagFormatter
import app.parchment.lib.place.TagValueRow

/**
 * The web's `OsmTagsWidget` as list rows: the place's remaining OpenStreetMap tags grouped by root key, groups
 * divided. Links open in the in-app browser; any other value copies on tap.
 */
@Composable
fun OsmTagsWidget(tags: Map<String, String>, metric: Boolean, handlers: DetailHandlers, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val floors by LocalAppContainer.current.appStore.floorNumbering.collectAsStateWithLifecycle()
    val groups = remember(tags, t, metric, floors) { OsmTagFormatter(t, metric, floors).groups(tags) }
    if (groups.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        groups.forEachIndexed { i, group ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp))
            Column(Modifier.padding(vertical = 4.dp)) {
                group.caption?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                group.rows.forEach { row -> TagRow(row, handlers, t) }
            }
        }
    }
}

@Composable
private fun TagRow(row: TagValueRow, handlers: DetailHandlers, t: Translate) {
    val href = row.href
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable {
                if (href != null) handlers.openUrl(href)
                else handlers.copy(row.rawValue, t("place.osmTags.copiedMessage", mapOf("label" to row.label)))
            }
            .padding(start = if (row.nested) 28.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            row.label,
            style = if (row.nested) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f),
        )
        Text(
            row.text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (href != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.6f),
        )
    }
}
