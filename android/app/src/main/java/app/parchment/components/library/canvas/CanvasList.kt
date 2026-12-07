package app.parchment.components.library.canvas

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.collections.Loading
import app.parchment.components.library.collections.OfflineState
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.libraryTime
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** `Canvases.vue`: newest change first, a substring search on name and description, and New canvas. */
@Composable
fun CanvasList() {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val canvases by store.canvases.collectAsStateWithLifecycle()
    val fetching by store.fetching.collectAsStateWithLifecycle()
    val failed by store.failed.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    var dialog by remember { mutableStateOf<DialogTarget?>(null) }

    LaunchedEffect(Unit) {
        container.accountScope.current.first { it != null }
        store.refresh()
    }

    val active = canvases.filter { it.archivedAt == null }.sortedByDescending { libraryTime(it.updatedAt) }
    val needle = query.text.toString().trim().lowercase()
    val shown = if (needle.isEmpty()) active else active.filter { "${it.name.orEmpty()} ${it.description.orEmpty()}".lowercase().contains(needle) }

    LazyColumn(Modifier.fillMaxWidth()) {
        item { LibraryListToolbar(query, t("canvases.search.placeholder"), sort = null, onSort = {}, add = t("canvases.actions.new") to { dialog = DialogTarget(null) }) }
        when {
            active.isEmpty() && fetching -> item { Loading() }
            active.isEmpty() && failed -> item { OfflineState { scope.launch { store.refresh() } } }
            active.isEmpty() -> item {
                EmptyState(t("canvases.empty.title"), t("canvases.empty.description"), action = t("canvases.actions.new") to { dialog = DialogTarget(null) }) {
                    LucideIcon("Map", 32.dp, tint = LocalContentColor.current)
                }
            }
            shown.isEmpty() -> item { EmptyState(t("canvases.search.noResults"), null) { Icon(painterResource(R.drawable.ic_search), contentDescription = null) } }
            else -> items(shown, key = { it.id }) { canvas ->
                CanvasRow(canvas, onOpen = { navigator.navigate(Route.CanvasEditor(canvas.id)) }, onRename = { dialog = DialogTarget(canvas) }, modifier = Modifier.animateItem())
            }
        }
    }
    dialog?.let { target ->
        CanvasDialog(target.canvas, onDismiss = { dialog = null }, onCreated = { navigator.navigate(Route.CanvasEditor(it.id)) })
    }
}

private class DialogTarget(val canvas: SavedCanvas?)
