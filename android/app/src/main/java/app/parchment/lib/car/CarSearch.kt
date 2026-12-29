package app.parchment.lib.car

import app.parchment.lib.i18n.Translate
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
    val icon = result.icon?.let { CarPlaceIcon(it, result.iconPack ?: "lucide", result.iconCategory) }
    return CarPlace(result.id, result.title, result.description?.takeIf { it.isNotBlank() }, Coordinates(lat, lng), icon = icon)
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
    val title = place.name?.value?.ifBlank { null } ?: address ?: place.placeType?.value?.ifBlank { null } ?: return null
    return CarPlace(place.id, title, address.takeIf { it != title }, center, icon = place.icon?.let { CarPlaceIcon(it.icon, it.iconPack, it.category) })
}

/** Retry a numbered street by its prefix only when a lookup missed. A suggested
 * correction still needs the original house number and a single small edit. */
internal data class AddressRetry(val number: String, val street: String) {
    val prefix get() = "$number ${street.take(5)}"

    fun accepts(title: String): Boolean {
        val words = title.lowercase().trim().split(Regex("\\s+"))
        if (words.firstOrNull() != number) return false
        val other = words.getOrNull(1) ?: return false
        if (other == street) return true
        val i = street.commonPrefixWith(other).length
        return when (street.length - other.length) {
            0 -> street.drop(i + 1) == other.drop(i + 1) ||
                (street.getOrNull(i + 1) == other[i] && other.getOrNull(i + 1) == street[i] && street.drop(i + 2) == other.drop(i + 2))
            1 -> street.drop(i + 1) == other.drop(i)
            -1 -> street.drop(i) == other.drop(i + 1)
            else -> false
        }
    }
}

internal fun addressRetry(query: String): AddressRetry? {
    val match = Regex("""([0-9]+[a-z]?)\s+(\p{L}{6,})""").matchEntire(query.trim().lowercase()) ?: return null
    return AddressRetry(match.groupValues[1], match.groupValues[2])
}
