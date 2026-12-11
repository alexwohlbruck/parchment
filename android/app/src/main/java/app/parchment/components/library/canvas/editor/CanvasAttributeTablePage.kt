package app.parchment.components.library.canvas.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.t
import app.parchment.lib.canvas.AttributeColumn
import app.parchment.lib.canvas.AttributeRow
import app.parchment.lib.canvas.attributeColumns
import app.parchment.lib.canvas.attributeRows
import java.util.Locale
import kotlinx.serialization.json.JsonObject

private val COLUMN_WIDTH = 160.dp

/**
 * `CanvasAttributeTable.vue` as a page: a data layer's features, searchable. A phone lists them, each opening to its
 * properties; a wide window shows a real table. Picking one hands its index to [pick], which frames it.
 */
@Composable
fun CanvasAttributeTablePage(name: String, features: List<JsonObject>, back: () -> Unit, pick: (Int) -> Unit) {
    val query = rememberTextFieldState()
    val columns = remember(features) { attributeColumns(features) }
    val rows = attributeRows(features, columns, query.text.toString(), Locale.getDefault())
    val searching = query.text.isNotBlank()
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        EditorPageHeader(name, back)
        Text(
            if (searching) t("canvases.table.matching", mapOf("count" to rows.size, "total" to features.size)) else t("canvases.table.count", count = features.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        OutlinedTextField(
            state = query,
            placeholder = { Text(t("canvases.table.search")) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (rows.isEmpty()) Text(t("canvases.table.empty"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        if (LocalConfiguration.current.screenWidthDp >= 600) Table(columns, rows, pick) else rows.forEach { FeatureRow(columns, it, pick) }
    }
}

/** The label property, else the first text value, names a row. */
private fun rowTitle(columns: List<AttributeColumn>, row: AttributeRow): String? {
    val label = columns.indexOfFirst { it.key.lowercase() in setOf("name", "title", "label") }
    return row.cells.getOrNull(label)?.text ?: row.cells.firstOrNull { it is app.parchment.lib.canvas.InspectedValue.Text }?.text ?: row.cells.firstNotNullOfOrNull { it }?.text
}

@Composable
private fun FeatureRow(columns: List<AttributeColumn>, row: AttributeRow, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open; if (open) pick(row.index) }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(rowTitle(columns, row) ?: "#${row.index + 1}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                columns.forEachIndexed { i, column ->
                    val cell = row.cells[i] ?: return@forEachIndexed
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(column.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
                        Text(cell.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
                    }
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun Table(columns: List<AttributeColumn>, rows: List<AttributeRow>, pick: (Int) -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
        Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            columns.forEach { Text(it.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(COLUMN_WIDTH)) }
        }
        HorizontalDivider()
        rows.forEach { row ->
            Row(Modifier.heightIn(min = 48.dp).clickable { pick(row.index) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                row.cells.forEach { cell -> Text(cell?.text.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(COLUMN_WIDTH)) }
            }
        }
    }
}
