package app.parchment.components.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.parchment.LocalAppContainer
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.commonCategory
import app.parchment.lib.library.bookmarkSeed
import app.parchment.lib.place.getPlaceRoute
import app.parchment.lib.place.getPlaceRouteFromExternalIds
import app.parchment.lib.place.getStationRoute
import app.parchment.lib.place.getTransitStopRoute
import app.parchment.types.Coordinates
import app.parchment.lib.search.Suggestion
import app.parchment.lib.search.SuggestionTarget
import app.parchment.lib.search.autocompleteResultToPlace
import app.parchment.lib.search.categoryChipRoute
import app.parchment.lib.search.createBrandResultsRoute
import app.parchment.lib.search.createSearchResultsRoute
import app.parchment.router.Route

/**
 * The route a suggestion opens, like the palette's search actions: a brand's or category's results, or the place, seeded with
 * what the row knows so its name and pin show at once. [query] commits a text search.
 */
@Composable
fun rememberSearchRoutes(): SearchRoutes {
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    return remember(container, t) {
        SearchRoutes(
            suggestion = { suggestion ->
                when (val target = suggestion.target) {
                    is SuggestionTarget.Brand -> createBrandResultsRoute(target.brandKey, target.name)
                    is SuggestionTarget.Browse -> target.route
                    is SuggestionTarget.Ask -> Route.Ask(question = target.question)
                    is SuggestionTarget.TransitStop -> {
                        val at = Coordinates(target.lat, target.lng)
                        container.portolanStore.ensureStopIndexAt(at)
                        val osm = container.portolanStore.osmForStop(target.feedOnestopId, target.stopId, at)
                        getStationRoute(target.name, target.lat, target.lng, osm) ?: getTransitStopRoute(target.name, target.lat, target.lng)
                    }
                    is SuggestionTarget.Place -> {
                        container.placeStore.seed(autocompleteResultToPlace(target.result))
                        getPlaceRoute(target.result.id)
                    }
                    is SuggestionTarget.SavedPlace -> {
                        target.bookmark?.let(::bookmarkSeed)?.let(container.placeStore::seed)
                        getPlaceRoute(target.placeId)
                    }
                    is SuggestionTarget.Frequent -> {
                        bookmarkSeed(target.bookmark)?.let(container.placeStore::seed)
                        getPlaceRouteFromExternalIds(target.bookmark.externalIds) ?: Route.Map
                    }
                    is SuggestionTarget.Recent -> target.item.route
                    is SuggestionTarget.Category -> {
                        container.categoryStore.load()
                        categoryChipRoute(
                            target,
                            container.categoryStore.categories.value[target.id],
                            commonCategory(target.id)?.let { t(it.labelKey, emptyMap()) },
                        )
                    }
                }
            },
            query = { text -> createSearchResultsRoute(query = text) },
        )
    }
}

class SearchRoutes(val suggestion: suspend (Suggestion) -> Route, val query: (String) -> Route)
