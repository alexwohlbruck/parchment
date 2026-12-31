package app.parchment.views.library.trips

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.LibraryNoMatches
import app.parchment.components.library.collections.Loading
import app.parchment.components.library.collections.OfflineState
import app.parchment.components.library.trips.SavedTripRow
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.savedTripRoute
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** `Trips.vue`: newest first as the server sends them, a substring search on the name, and no sort menu. */
@Composable
fun Trips() {
    val container = LocalAppContainer.current
    val store = container.savedTripsStore
    val navigator = LocalAppNavigator.current
    val scope = rememberCoroutineScope()
    val trips by store.trips.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val failed by store.failed.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()

    LaunchedEffect(Unit) {
        container.accountScope.current.first { it != null }
        store.refresh()
    }

    val active = trips.filter { it.archivedAt == null }
    val needle = query.text.toString().trim().lowercase()
    val shown = if (needle.isEmpty()) active else active.filter { it.name.orEmpty().lowercase().contains(needle) }

    LazyColumn(Modifier.fillMaxWidth()) {
        when {
            active.isEmpty() && !loaded -> item { Loading() }
            active.isEmpty() && failed -> item { OfflineState { scope.launch { store.refresh() } } }
            active.isEmpty() -> item {
                EmptyState(
                    t("library.trips.empty.title"),
                    t("library.trips.empty.description"),
                    Modifier.padding(top = 48.dp),
                    action = t("directions.planRoute") to { navigator.navigate(Route.Directions()) },
                ) { LucideIcon("Bookmark", 32.dp, tint = LocalContentColor.current) }
            }
            else -> {
                item { LibraryListToolbar(query, t("library.search.trips"), sort = null, onSort = {}) }
                if (shown.isEmpty()) item { LibraryNoMatches(t("library.entities.trips.title.plural")) { query.clearText() } }
                items(shown, key = { it.id }) { trip ->
                    val body = trip.body
                    SavedTripRow(trip, onOpen = body?.let { { navigator.navigate(savedTripRoute(it, trip.id)) } }, modifier = Modifier.animateItem())
                }
            }
        }
    }
}
