package app.parchment.lib.car

import app.parchment.lib.guidance.AlongRouteCategory
import app.parchment.lib.i18n.Translate
import app.parchment.lib.icons.makiDrawableName
import app.parchment.lib.place.formatAddress
import app.parchment.lib.search.isPlaceSearchResult
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.SearchResponse
import app.parchment.types.SearchResult
import app.parchment.types.SearchResultType

/**
 * What a car search found. [savedAreas]: searched on the device; [failed]: the server didn't answer;
 * [match]: the one place a submitted search clearly means.
 */
data class CarSearchResults(
    val places: List<CarPlace> = emptyList(),
    val savedAreas: Boolean = false,
    val failed: Boolean = false,
    val match: CarPlace? = null,
)

fun carSearchResults(response: SearchResponse): CarSearchResults {
    val places = response.results.mapNotNull(::carPlace)
    return CarSearchResults(places, match = response.match?.let { id -> places.firstOrNull { it.id == id } })
}

/** The lines shown above the results, or in place of them. */
fun carSearchNotices(results: CarSearchResults, t: Translate): List<String> = buildList {
    if (results.failed) add(t("guidance.car.search.failed"))
    when {
        results.places.isNotEmpty() -> if (results.savedAreas) add(t("guidance.car.offlineResults"))
        results.savedAreas -> add(t("guidance.car.search.offlineEmpty"))
        !results.failed -> add(t("palette.commands.search.noResults"))
    }
}

/** Transit lines aren't places to drive to. */
fun carPlace(result: AutocompleteResult): CarPlace? {
    if (result.transitLine != null) return null
    val lat = result.lat ?: return null
    val lng = result.lng ?: return null
    return CarPlace(result.id, result.title, result.description?.takeIf { it.isNotBlank() }, Coordinates(lat, lng))
}

fun carPlace(result: SearchResult): CarPlace? {
    if (!isPlaceSearchResult(result) || result.type == SearchResultType.TRANSIT_ROUTE) return null
    val place = carPlace(result.metadata.place!!) ?: return null
    return place.copy(
        id = result.id,
        title = result.title.ifBlank { place.title },
        subtitle = result.description?.takeIf { it.isNotBlank() } ?: place.subtitle,
    )
}

fun carPlace(place: Place): CarPlace? {
    val center = place.geometry?.value?.center ?: return null
    val address = formatAddress(place).ifBlank { null }
    val title = place.name?.value?.ifBlank { null } ?: address ?: return null
    return CarPlace(place.id, title, address.takeIf { it != title }, center)
}

/** A Maki category's own icon; the Lucide ones get the nearest Maki drawable the car can draw. */
fun carCategoryDrawable(category: AlongRouteCategory, exists: (String) -> Boolean): String {
    val name = if (category.iconPack == "maki") category.iconName else LUCIDE_TO_MAKI[category.iconName]
    return makiDrawableName(name ?: "marker", exists)
}

private val LUCIDE_TO_MAKI = mapOf("Coffee" to "cafe", "Utensils" to "restaurant", "Toilet" to "toilet")
