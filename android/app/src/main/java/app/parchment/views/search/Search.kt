package app.parchment.views.search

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
    val shown = state.results.takeIf { state.route == route }
    LaunchedEffect(shown) { canvas.searchResults = shown }
    DisposableEffect(route) {
        canvas.onSearchResultTap = { id -> store.state.value.results.firstOrNull { it.id == id }?.let(openPlace) }
        onDispose {
            canvas.searchResults = null
            canvas.onSearchResultTap = null
            // Gone from history rather than covered by a view pushed over it.
            if (navigator.backStack.none { it is Route.SearchResults && it == route }) store.clear()
        }
    }

    SearchResultsPanel(
        route = route,
        state = state.takeIf { it.route == route } ?: state.copy(results = emptyList(), searching = true),
        onOpenPlace = openPlace,
        onRetry = { store.rerun(canvas) },
        onLoadMore = store::loadMore,
        onPeek = { reportPeek(route, it) },
    )
}
