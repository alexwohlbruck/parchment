package app.parchment.lib.search

import app.parchment.lib.place.formatAddress
import app.parchment.lib.text.capitalize
import app.parchment.types.Place

// The web's lib/search/search-result.ts, for places. Bookmarks and the current location come with Library and Directions.

/** Types some geocoders fall back to when they have no real category. */
private val GENERIC_PLACE_TYPES = setOf("place", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area", "poi")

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
