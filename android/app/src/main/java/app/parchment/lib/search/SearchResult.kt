package app.parchment.lib.search

import app.parchment.types.TransitLineRef

import app.parchment.lib.place.formatAddress
import app.parchment.lib.text.capitalize
import app.parchment.router.Route
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.PlaceIcon
import app.parchment.types.SearchResult
import app.parchment.types.SearchResultType

// The web's lib/search/search-result.ts. Bookmarks and the current location come with Library and Directions.

/** Types some geocoders fall back to when they have no real category. */
private val GENERIC_PLACE_TYPES = setOf("place", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area", "poi")

fun isPlaceSearchResult(result: SearchResult): Boolean = result.type in SearchResultType.PLACE_TYPES && result.metadata.place != null

fun getSearchResultIconName(place: Place): String = place.icon?.icon?.takeIf { it.isNotEmpty() } ?: "MapPin"

fun getSearchResultIconPack(place: Place): String = place.icon?.iconPack ?: "lucide"

fun getSearchResultCategory(place: Place): String = place.icon?.category ?: "default"

/** The name, else a real type, else the address. */
fun getSearchResultName(place: Place): String {
    place.name?.value?.takeIf { it.isNotEmpty() }?.let { return it }
    val type = place.placeType?.value
    if (!type.isNullOrEmpty() && type !in GENERIC_PLACE_TYPES) return capitalize(type)
    return formatAddress(place)
}

/** What a suggestion row knows, as a place the place view can paint from before its details load. */
fun autocompleteResultToPlace(result: AutocompleteResult): Place {
    fun <T> local(value: T) = AttributedValue(value, "local")
    val placeType = when (result.type) {
        SearchResultType.TRANSIT_STOP, SearchResultType.TRANSIT_ROUTE -> result.type
        else -> "place"
    }
    return Place(
        id = result.id,
        name = local<String?>(result.title),
        placeType = local(placeType),
        address = result.description?.let { local(Address(formatted = it)) },
        geometry = if (result.lat != null && result.lng != null) local(PlaceGeometry("point", Coordinates(result.lat, result.lng))) else null,
        icon = result.icon?.let { PlaceIcon(category = result.iconCategory ?: "default", icon = it, iconPack = result.iconPack ?: "lucide") },
        transitStop = result.transitStop,
    )
}

/** Category or text results. Unknown values are left off, as the web leaves them out of the query. */
fun createSearchResultsRoute(
    query: String? = null,
    categoryId: String? = null,
    categoryName: String? = null,
    categoryIconCategory: String? = null,
): Route.SearchResults = Route.SearchResults(
    query = query?.ifEmpty { null },
    categoryId = categoryId?.ifEmpty { null },
    categoryName = categoryName?.ifEmpty { null },
    categoryIconCategory = categoryIconCategory?.ifEmpty { null },
)

/** Every location of a brand. The name keeps its casing for name-only brands, whose tag values are case-sensitive. */
fun createBrandResultsRoute(brandKey: String, brandName: String? = null): Route.SearchResults =
    Route.SearchResults(brandKey = brandKey, brandName = brandName?.ifEmpty { null })

/** A category search's title when the route and the category store don't name it: the id's last segment, title-cased. */
fun categoryIdTitle(id: String): String =
    id.substringAfterLast('/').replace('_', ' ').split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }

/** A search result's GTFS line, when it is one. */
fun placeTransitLine(place: Place): TransitLineRef? =
    place.transitLine?.let { runCatching { kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromJsonElement(TransitLineRef.serializer(), it) }.getOrNull() }
