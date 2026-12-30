package app.parchment.components.sheet

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import app.parchment.components.ui.LocalPageTransitionScope
import app.parchment.components.ui.LocalSharedTransitionScope
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.router.PlaceRoute
import app.parchment.router.Route
import app.parchment.router.sheet

/** The content views stacked in a sheet or the side panel, with shared axis X and predictive back between them; [states] outlives either. */
@Composable
fun ContentNavDisplay(shown: List<Route>, states: SaveableStateHolder, onBack: () -> Unit, routeContent: @Composable (Route) -> Unit) {
    val axis = rememberSharedAxisX()
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavDisplay(
                backStack = shown,
                onBack = onBack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(states)),
                sharedTransitionScope = this,
                transitionSpec = { axis.forward() },
                popTransitionSpec = { axis.backward() },
                predictivePopTransitionSpec = { axis.backward() },
                entryProvider = { route ->
                    NavEntry(route, contentKey = contentEntryKey(route)) {
                        CompositionLocalProvider(
                            LocalPageTransitionScope provides LocalNavAnimatedContentScope.current,
                            LocalSheetControls provides LocalSheetControls.current.copy(inHeader = route.sheet.headerControls),
                        ) { routeContent(route) }
                    }
                },
            )
        }
    }
}

/** One entry per view: the library's tabs and a place's query swap content within it. */
fun contentEntryKey(route: Route): Any = when (route) {
    is Route.Library -> "library"
    is PlaceRoute -> route.placeKey.toString()
    // Direction and the followed run rewrite the query in place.
    is Route.TransitRoute -> listOf("transit", route.feedId, route.routeId)
    // Filters and sort rewrite the route in place.
    is Route.SearchResults -> listOf("search", route.query, route.categoryId, route.brandKey)
    // Every change to the inputs rewrites the query in place.
    is Route.Directions -> "directions"
    // A signature match rewrites the trip's id in place.
    is Route.Trip -> "trip"
    else -> route.toString()
}
