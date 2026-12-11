package app.parchment.components.library.collections

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.LibraryEmptyState
import app.parchment.components.library.bookmarks.FrequentPlacesRow
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.LibraryNoMatches
import app.parchment.components.library.rememberLibrarySort
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.libraryComparator
import app.parchment.lib.library.sortItems
import app.parchment.lib.library.sortable
import app.parchment.lib.text.fuzzyFilter
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import kotlinx.coroutines.launch

private enum class Ownership(val key: String) { All("library.collections.filter.all"), Mine("library.collections.filter.mine"), Shared("library.collections.filter.shared") }

/** `CollectionList`: the toolbar, then one row per unarchived collection in the chosen order. */
@Composable
fun CollectionList(header: LazyListScope.() -> Unit = {}) {
    val container = LocalAppContainer.current
    val store = container.collectionsStore
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val collections by store.collections.collectAsStateWithLifecycle()
    val fetching by store.fetching.collectAsStateWithLifecycle()
    val failed by store.failed.collectAsStateWithLifecycle()
    val lastSaved by store.lastSavedId.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    var sort by rememberLibrarySort()
    var ownership by remember { mutableStateOf(Ownership.All) }
    var form by remember { mutableStateOf<FormTarget?>(null) }

    LaunchedEffect(Unit) { store.refresh() }

    val active = collections.filter { it.archivedAt == null }
    val owned = active.filter { ownership != Ownership.Shared || !it.isMine() }.filter { ownership != Ownership.Mine || it.isMine() }
    val sorted = sortItems(owned, libraryComparator(sort.by) { it.sortable() }, sort.order)
    val shown = fuzzyFilter(sorted, query.text.toString(), listOf({ c: Collection -> store.displayName(c) }, { c: Collection -> c.description }), preserveOrder = true)
    val plural = t("library.entities.collections.title.plural")

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            LibraryListToolbar(
                query = query,
                placeholder = t("library.search.collections"),
                sort = sort,
                onSort = { sort = it },
                filters = { if (active.any { !it.isMine() }) OwnershipFilter(ownership) { ownership = it } },
                add = t("library.actions.newCollection") to { form = FormTarget(null) },
            )
        }
        header()
        item { FrequentPlacesRow(Modifier.padding(vertical = 4.dp)) }
        when {
            active.isEmpty() && fetching -> item { Loading() }
            active.isEmpty() && failed -> item { OfflineState { scope.launch { store.refresh() } } }
            active.isEmpty() -> item {
                LibraryEmptyState(t("library.entities.collections.title.singular"), plural, "Folder") { form = FormTarget(null) }
            }
            shown.isEmpty() && query.text.isNotEmpty() -> item { LibraryNoMatches(plural) { query.clearText() } }
            shown.isEmpty() -> item { EmptyState(t("library.empty.noCollectionsFound"), null) { LucideIcon("Folder", 32.dp, tint = LocalContentColor.current) } }
            else -> items(shown, key = { it.id }) { collection ->
                CollectionRow(
                    collection,
                    lastSaved = collection.id == lastSaved,
                    onOpen = { navigator.navigate(Route.Collection(collection.id)) },
                    onEdit = { form = FormTarget(collection) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
    form?.let { target ->
        CollectionForm(target.collection, onDismiss = { form = null }, onView = { navigator.navigate(Route.Collection(it)) })
    }
}

private class FormTarget(val collection: Collection?)

private fun Collection.isMine() = role == null || role == CollectionRole.OWNER

@Composable
private fun OwnershipFilter(value: Ownership, onChange: (Ownership) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = t("library.collections.filter.label")
    Box {
        IconButton(onClick = { open = true }) {
            LucideIcon("ListFilter", 20.dp, Modifier.semantics { contentDescription = label }, tint = if (value != Ownership.All) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Ownership.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(t(option.key)) },
                    trailingIcon = if (option == value) { { Icon(painterResource(R.drawable.ic_check), contentDescription = null) } } else null,
                    onClick = {
                        open = false
                        onChange(option)
                    },
                )
            }
        }
    }
}

@Composable
fun Loading(label: String? = null) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        if (label == null) CircularProgressIndicator() else Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** `offline.emptyState`, with Try again. */
@Composable
fun OfflineState(onRetry: () -> Unit) {
    EmptyState(t("offline.emptyState.title"), t("offline.emptyState.description"), action = t("offline.retry") to onRetry) {
        Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null)
    }
}

