package app.parchment.components.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.LibrarySort
import app.parchment.lib.library.LibrarySortField
import app.parchment.lib.library.SortOrder
import app.parchment.lib.library.nextSort

/** The web's default list order: last modified, newest first. */
val DEFAULT_LIBRARY_SORT = LibrarySort(LibrarySortField.UpdatedAt, SortOrder.Desc)

@Composable
fun rememberLibrarySort() = rememberSaveable(stateSaver = LibrarySortSaver) { mutableStateOf(DEFAULT_LIBRARY_SORT) }

private val LibrarySortSaver = androidx.compose.runtime.saveable.Saver<LibrarySort<LibrarySortField>, String>(
    save = { "${it.by.name}:${it.order.name}" },
    restore = { text -> text.split(':').let { LibrarySort(LibrarySortField.valueOf(it[0]), SortOrder.valueOf(it[1])) } },
)

/**
 * `LibraryListToolbar`: a search field, optional filters, the sort menu (left out when [sort] is null) and an optional
 * add button, in one row. [actions] replaces the add button when a tab needs more than one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryListToolbar(
    query: TextFieldState,
    placeholder: String,
    sort: LibrarySort<LibrarySortField>?,
    onSort: (LibrarySort<LibrarySortField>) -> Unit,
    modifier: Modifier = Modifier,
    sortOptions: List<Pair<LibrarySortField, String>> = SORT_OPTIONS,
    filters: @Composable () -> Unit = {},
    add: Pair<String, () -> Unit>? = null,
    actions: @Composable () -> Unit = {},
) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val state = rememberSearchBarState()
        SearchBar(
            state = state,
            modifier = Modifier.weight(1f),
            inputField = {
                SearchBarDefaults.InputField(
                    textFieldState = query,
                    searchBarState = state,
                    onSearch = {},
                    placeholder = { Text(placeholder, maxLines = 1) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    trailingIcon = if (query.text.isNotEmpty()) {
                        {
                            IconButton(onClick = { query.clearText() }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.clearSearch"))
                            }
                        }
                    } else null,
                )
            },
        )
        filters()
        sort?.let { SortMenu(it, sortOptions, onSort) }
        add?.let { (label, onClick) ->
            IconButton(onClick = onClick) { Icon(painterResource(R.drawable.ic_add), contentDescription = label) }
        }
        actions()
    }
}

@Composable
private fun SortMenu(sort: LibrarySort<LibrarySortField>, options: List<Pair<LibrarySortField, String>>, onSort: (LibrarySort<LibrarySortField>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { LucideIcon("ArrowUpDown", 20.dp, tint = LocalContentColor.current) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                t("general.sort"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            options.forEach { (field, key) ->
                val active = sort.by == field
                DropdownMenuItem(
                    text = { Text(t(key)) },
                    leadingIcon = { Box(Modifier.size(24.dp)) { if (active) Icon(painterResource(R.drawable.ic_check), contentDescription = null) } },
                    trailingIcon = if (active) {
                        { LucideIcon(if (sort.order == SortOrder.Asc) "ArrowUp" else "ArrowDown", 16.dp, tint = LocalContentColor.current) }
                    } else null,
                    onClick = {
                        open = false
                        onSort(nextSort(sort, field))
                    },
                )
            }
        }
    }
}

val SORT_OPTIONS = listOf(
    LibrarySortField.Name to "general.name",
    LibrarySortField.UpdatedAt to "general.lastModified",
    LibrarySortField.CreatedAt to "general.dateAdded",
)

/** `LibraryEmptyState` with nothing at all: the entity icon, "No collections yet" and a small Create button. */
@Composable
fun LibraryEmptyState(entitySingular: String, entityPlural: String, icon: String, onCreate: (() -> Unit)?) {
    EmptyState(
        title = t("library.empty.message", mapOf("entityPlural" to entityPlural)).capitalized(),
        description = null,
        action = onCreate?.let { t("library.empty.action", mapOf("entitySingular" to entitySingular)).capitalized() to it },
    ) { LucideIcon(icon, 32.dp, tint = LocalContentColor.current) }
}

/** Nothing matches the query: a search icon and Clear search. */
@Composable
fun LibraryNoMatches(entityPlural: String, onClear: () -> Unit) {
    EmptyState(
        title = t("library.empty.searchResults", mapOf("entityPlural" to entityPlural)),
        description = null,
        action = t("general.clearSearch") to onClear,
    ) { Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(32.dp)) }
}

private fun String.capitalized() = replaceFirstChar { it.uppercaseChar() }
