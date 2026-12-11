package app.parchment.views.search

import app.parchment.components.ui.PoliteAnnouncement
import app.parchment.components.dashboard.rememberAskOffered
import android.text.format.DateFormat
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.parchment.components.search.HoursSheet
import app.parchment.components.search.SearchFilterBar
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.search.HOURS_FILTER_ID
import app.parchment.lib.search.filterResults
import app.parchment.lib.search.filtersToQuery
import app.parchment.lib.search.hoursFilterLabel
import app.parchment.lib.search.parseHoursFilter
import app.parchment.lib.search.previewHoursFilter
import app.parchment.lib.search.unlistedHoursStart
import app.parchment.stores.search.SearchState
import app.parchment.stores.search.sameSearch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.search.SearchResultsPanel
import app.parchment.lib.place.getResultPlaceRoute
import app.parchment.lib.search.getSearchResultName
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.search.SearchKind
import app.parchment.stores.search.kind
import app.parchment.types.Place
import app.parchment.views.map.LocalSheetPeek
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

private const val AUTO_REFRESH_PERMISSION = "search:auto_refresh"

/**
 * The search results, like the web's `Search.vue`: runs the route's search once the map has its size, lists the results
 * while the map shows them as badges, and refreshes them as the map moves. Coming back from a place keeps the list.
 */
@Composable
fun Search(route: Route.SearchResults) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val reportPeek = LocalSheetPeek.current
    val store = container.searchStore
    val state by store.state.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val canAutoRefresh by rememberUpdatedState(AUTO_REFRESH_PERMISSION in permissions)

    val openPlace = { place: Place ->
        container.placeStore.seed(place)
        navigator.navigate(getResultPlaceRoute(place, getSearchResultName(place)))
    }

    LaunchedEffect(route) {
        if (route.kind == SearchKind.Category) container.categoryStore.load()
        // center() reads the map state first, so the flow re-checks once the map is ready.
        snapshotFlow { canvas.center() != null && canvas.size != null }.first { it }
        store.open(route, canvas) { match, seed ->
            seed?.let(container.placeStore::seed)
            navigator.navigate(match)
        }
    }
    LaunchedEffect(canvas) {
        snapshotFlow { canvas.cameraIdles }.drop(1).collect { store.onCameraIdle(canvas, canvas.lastMoveByUser, canAutoRefresh) }
    }
    val current = state.takeIf { it.route?.let { open -> sameSearch(open, route) } == true }
    val defs = remember(current?.fields) { store.filterDefs(current ?: SearchState()) }
    val searchContext by store.context.collectAsStateWithLifecycle()
    val filtered = remember(current?.results, current?.filters, current?.sortBy, searchContext) {
        current?.let { open ->
            filterResults(open.results, defs, open.filters, store.sortDefs.firstOrNull { it.id == open.sortBy }, store.sortContext(canvas))
        }
    }
    LaunchedEffect(filtered) { canvas.searchResults = filtered }
    // The route follows the user's filter and sort changes, replacing itself rather than adding history.
    LaunchedEffect(current?.filterEdits) {
        val open = current ?: return@LaunchedEffect
        if (open.filterEdits == 0) return@LaunchedEffect
        val query = filtersToQuery(defs, open.filters, open.sortBy)
        val top = navigator.current as? Route.SearchResults ?: return@LaunchedEffect
        if (sameSearch(top, route)) navigator.replace(top.copy(sort = query["sort"], filters = query.filterKeys { it.startsWith("f.") }))
    }
    val identity = listOf(route.query, route.categoryId, route.brandKey)
    DisposableEffect(identity) {
        canvas.onSearchResultTap = { id -> store.state.value.results.firstOrNull { it.id == id }?.let(openPlace) }
        onDispose {
            canvas.searchResults = null
            canvas.onSearchResultTap = null
            // Gone from history rather than covered by a view pushed over it.
            if (navigator.backStack.none { it is Route.SearchResults && sameSearch(it, route) }) store.clear()
        }
    }

    val t = rememberTranslate()
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    var hoursOpen by remember { mutableStateOf(false) }
    val hoursValue = current?.filters?.get(HOURS_FILTER_ID)?.firstOrNull()
    val hasLocation = remember(current?.route) { container.searchStore.hasLocation() }
    val askOffered = rememberAskOffered()
    val findOnWeb = route.query?.trim()?.takeIf {
        it.isNotEmpty() && askOffered && route.kind == SearchKind.Text && current?.finished == true && !current.loading && !current.failed &&
            !current.offline && !container.connectivity.isOffline
    }
    val count = filtered?.size?.takeIf { current?.finished == true && !current.loading && !current.failed }
    PoliteAnnouncement(count?.let { if (it > 0) t.plural("search.results.count", it, mapOf("n" to "$it")) else t("directions.noResults", emptyMap()) })
    SearchResultsPanel(
        findOnWeb = findOnWeb,
        route = route,
        state = current ?: state.copy(results = emptyList(), searching = true),
        results = filtered.orEmpty(),
        sectionBreak = current?.let { open ->
            unlistedHoursStart(filtered.orEmpty(), open.filters)?.let { it to t("search.hours.notListed", emptyMap()) }
        },
        onOpenPlace = openPlace,
        onRetry = { store.rerun(canvas) },
        onLoadMore = store::loadMore,
        onPeek = { reportPeek(route, it) },
        above = current?.let { open ->
            {
                item(key = "filters") {
                    SearchFilterBar(
                        defs = defs,
                        filters = open.filters,
                        sorts = store.sortDefs.filter { it.isAvailable(open.results) },
                        sortBy = open.sortBy,
                        context = searchContext,
                        hasLocation = hasLocation,
                        hoursLabel = parseHoursFilter(hoursValue)?.let { hoursFilterLabel(it, t, use24Hour = use24Hour) },
                        onFilter = store::setFilter,
                        onSort = store::setSort,
                        onContext = { store.setContext(it, canvas) },
                        onHours = { hoursOpen = true },
                        onClearAll = store::clearFilters,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
    )
    if (hoursOpen && current != null) HoursSheet(
        current = hoursValue,
        preview = { value -> previewHoursFilter(current.results, defs, current.filters, value) },
        onApply = { value ->
            store.setFilter(HOURS_FILTER_ID, listOfNotNull(value))
            hoursOpen = false
        },
        onDismiss = { hoursOpen = false },
    )
}
