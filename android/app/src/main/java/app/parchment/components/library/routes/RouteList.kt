package app.parchment.components.library.routes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.LibraryListToolbar
import app.parchment.components.library.LibraryNoMatches
import app.parchment.components.library.SORT_OPTIONS
import app.parchment.components.library.collections.Loading
import app.parchment.components.library.rememberLibrarySort
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.library.LibrarySortField
import app.parchment.lib.library.routeComparator
import app.parchment.lib.library.sortItems
import app.parchment.lib.text.fuzzyFilter
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.SavedRoute
import kotlinx.coroutines.flow.first

private val ROUTE_SORT_OPTIONS = SORT_OPTIONS.filter { it.first != LibrarySortField.CreatedAt } + (LibrarySortField.Distance to "library.sort.distance")

/** `RouteList`: search, sort, and one row per unarchived route. Drawing and importing wait for Route builder. */
@Composable
fun RouteList() {
    val container = LocalAppContainer.current
    val store = container.routesStore
    val navigator = LocalAppNavigator.current
    val routes by store.routes.collectAsStateWithLifecycle()
    val fetching by store.fetching.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    var sort by rememberLibrarySort()

    LaunchedEffect(Unit) {
        container.accountScope.current.first { it != null }
        store.refresh()
    }

    val active = routes.filter { it.archivedAt == null }
    val searched = fuzzyFilter(active, query.text.toString(), listOf({ r: SavedRoute -> r.name }, { r: SavedRoute -> r.description }), preserveOrder = true)
    val shown = sortItems(searched, routeComparator(sort.by), sort.order)

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            LibraryListToolbar(query, t("library.search.routes"), sort, { sort = it }, sortOptions = ROUTE_SORT_OPTIONS)
        }
        when {
            active.isEmpty() && fetching -> item { Loading() }
            shown.isEmpty() && query.text.isNotEmpty() -> item { LibraryNoMatches(t("library.entities.routes.title.plural")) { query.clearText() } }
            shown.isEmpty() -> item { EmptyState(t("library.empty.noRoutes"), null) { LucideIcon("Route", 32.dp, tint = LocalContentColor.current) } }
            else -> items(shown, key = { it.id }) { route ->
                RouteRow(route, onOpen = { navigator.navigate(Route.RouteDetail(route.id)) }, modifier = Modifier.animateItem())
            }
        }
    }
}
