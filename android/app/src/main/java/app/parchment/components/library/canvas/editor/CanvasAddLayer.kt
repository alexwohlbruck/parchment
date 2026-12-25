package app.parchment.components.library.canvas.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.lib.canvas.DATABASE_CONNECTORS
import app.parchment.lib.canvas.DataSource
import app.parchment.lib.canvas.searchLibrary

/** A row a picker offers: a saved collection, route or library layer, in its own icon. */
data class PickerItem(val id: String, val name: String, val icon: String?, val iconPack: String?, val color: String?)

private val ADD_GROUPS = listOf(
    "canvases.add.groups.yours" to listOf("collection" to "Bookmark", "route" to "Route", "library" to "Layers", "people" to "Users"),
    "canvases.add.groups.data" to listOf("sources" to "Database", "style" to "PenLine"),
)

/** The stack's one Add button: its menu (`addMenuItems`) in two labelled sections, then New group. */
@Composable
fun AddLayerButton(choose: (String) -> Unit, addGroup: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = t("canvases.add.trigger")
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = label }) {
            LucideIcon("Plus", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AddLayerMenu(open, { open = false }, choose, addGroup)
    }
}

@Composable
fun AddLayerMenu(open: Boolean, dismiss: () -> Unit, choose: (String) -> Unit, addGroup: (() -> Unit)? = null) {
    DropdownMenu(expanded = open, onDismissRequest = dismiss) {
        ADD_GROUPS.forEachIndexed { i, (title, options) ->
            if (i > 0) HorizontalDivider()
            Text(t(title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            options.forEach { (option, glyph) ->
                DropdownMenuItem(
                    text = { Text(t("canvases.add.options.$option.title")) },
                    leadingIcon = { LucideIcon(glyph, 20.dp, tint = LocalContentColor.current) },
                    onClick = { dismiss(); choose(option) },
                )
            }
        }
        addGroup?.let { add ->
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("canvases.groups.add")) },
                leadingIcon = { LucideIcon("FolderPlus", 20.dp, tint = LocalContentColor.current) },
                onClick = { dismiss(); add() },
            )
        }
    }
}

/** `AddCanvasLayerDialog.vue`'s picker as a page: a searchable list of [items]; tapping one adds it. */
@Composable
fun CanvasPickerPage(kind: String, items: List<PickerItem>, back: () -> Unit, pick: (PickerItem) -> Unit) {
    val query = rememberTextFieldState()
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        EditorPageHeader(t("canvases.add.options.$kind.title"), back)
        Text(t("canvases.add.options.$kind.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        SearchField(query, t("general.search"))
        val term = query.text.toString().trim().lowercase()
        val shown = items.filter { term.isEmpty() || it.name.lowercase().contains(term) }
        if (items.isEmpty()) Text(
            t(when (kind) { "collection" -> "canvases.add.noCollections"; "route" -> "canvases.add.noRoutes"; else -> "canvases.add.noLayers" }),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
        )
        shown.forEach { item ->
            CompactListRow(
                headline = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { pick(item) },
                leading = { DataItemIcon(item.icon, item.iconPack, item.color, size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost) },
            )
        }
    }
}

@Composable
private fun SearchField(state: androidx.compose.foundation.text.input.TextFieldState, placeholder: String) {
    OutlinedTextField(
        state = state,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** What the data sources page does: add a curated source, open a file, read a link, or say connectors are coming. */
class SourcesActions(val addSource: (DataSource) -> Unit, val openFile: () -> Unit, val importUrl: (String) -> Unit, val connector: () -> Unit)

/**
 * `CanvasDataSourcesDialog.vue` as a page: the curated library, then
 * the user's own data from a file or a link, and the database connectors still to come. [busy] marks the row reading.
 */
@Composable
fun CanvasSourcesPage(busy: String?, back: () -> Unit, actions: SourcesActions) {
    val query = rememberTextFieldState()
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 24.dp)) {
        EditorPageHeader(t("canvases.sources.title"), back)
        Text(t("canvases.sources.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        SectionTitle(t("canvases.sources.sections.library"))
        SearchField(query, t("canvases.sources.search"))
        val strings = rememberStrings()
        val found = searchLibrary(query.text.toString()) { strings.t(it.nameKey) + " " + strings.t(it.descriptionKey) }
        if (found.isEmpty()) Text(t("canvases.sources.noResults"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        found.forEach { source ->
            CompactListRow(
                headline = { Text(t(source.nameKey), maxLines = 1) },
                supporting = { Text("${t(source.descriptionKey)} · ${source.provider}", maxLines = 2) },
                onClick = { if (busy == null) actions.addSource(source) },
                leading = { LucideIcon(source.icon, 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        SectionTitle(t("canvases.sources.sections.new"))
        Text(t("canvases.sources.uploadDirectly"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        CompactListRow(
            headline = { Text(t("canvases.add.options.import.title")) },
            supporting = { Text(t("canvases.add.options.import.description"), maxLines = 2) },
            onClick = { if (busy == null) actions.openFile() },
            leading = { LucideIcon("FileUp", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailing = if (busy == "file") ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
        )
        var url by remember { mutableStateOf("") }
        fun submit() = url.trim().takeIf { it.startsWith("http") && busy == null }?.let(actions.importUrl)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                placeholder = { Text(t("canvases.sources.urlPlaceholder"), maxLines = 1) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (busy == "url") CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { submit() }, enabled = url.trim().startsWith("http")) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = t("general.add"))
                }
            }
        }
        Text(t("canvases.sources.formats"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Text(t("canvases.sources.connectToSource"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        DATABASE_CONNECTORS.forEach { (name, glyph) ->
            CompactListRow(
                headline = { Text(name) },
                onClick = actions.connector,
                leading = { LucideIcon(glyph, 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailing = { LucideIcon("Lock", 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}
