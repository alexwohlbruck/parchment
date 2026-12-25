package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// Mirrors server/src/types/search.types.ts and the response shapes in web/src/services/search/search.service.ts.
// Result types stay strings: an unknown one is skipped rather than failing the decode.

object SearchResultType {
    const val BOOKMARK = "bookmark"
    const val PLACE = "place"
    const val CURRENT_LOCATION = "current_location"
    const val CATEGORY = "category"
    const val BRAND = "brand"
    const val TRANSIT_ROUTE = "transit_route"
    const val TRANSIT_STOP = "transit_stop"

    /** The types the client opens as a place, so each carries the place it opens. */
    val PLACE_TYPES = setOf(PLACE, TRANSIT_ROUTE, TRANSIT_STOP)
}

/** A visible map area, as the server's category and brand searches take it. */
@Serializable
data class MapBounds(val north: Double, val south: Double, val east: Double, val west: Double)

@Serializable
data class BrandSearchMeta(
    val brandKey: String,
    val name: String,
    val wikidata: String? = null,
    val locationCount: Int? = null,
    val category: String? = null,
    val logoUrl: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
)

/** The parts of a GTFS line a suggestion row shows. */
@Serializable
data class TransitLineRef(
    val feedId: String? = null,
    val routeId: String? = null,
    val shortName: String? = null,
    val longName: String? = null,
    val routeType: Int? = null,
    val color: String? = null,
    val textColor: String? = null,
)

/** A GTFS stop OSM doesn't cover: the onestop id and stop id are what Portolan's stop index is keyed by. */
@Serializable
data class TransitStopRef(
    val feedId: String? = null,
    val feedOnestopId: String? = null,
    val stopId: String? = null,
)

@Serializable
data class AutocompleteResult(
    val id: String,
    val type: String,
    val title: String,
    val description: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
    val color: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val brand: BrandSearchMeta? = null,
    val transitLine: TransitLineRef? = null,
    val transitStop: JsonElement? = null,
    val arrivalPresetId: String? = null,
    /** A place result's full place; its point is here when [lat] and [lng] are absent. */
    val metadata: SearchResultMetadata? = null,
) {
    /** [transitStop] as Portolan's stop index keys it. */
    val transitStopRef: TransitStopRef?
        get() = transitStop?.let { runCatching { lenientJson.decodeFromJsonElement(TransitStopRef.serializer(), it) }.getOrNull() }
}

private val lenientJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

/** What a typed query is after: a name to look up, a filtered browse, or a question. */
@Serializable
data class QueryIntent(
    val intent: String = LOOKUP,
    val category: IntentCategory? = null,
    val attributes: List<IntentCategory>? = null,
    val tags: Map<String, String>? = null,
    val openNow: Boolean? = null,
    val openUntil: String? = null,
    val openAt: String? = null,
    val residual: String = "",
) {
    companion object {
        const val LOOKUP = "lookup"
        const val BROWSE = "browse"
        const val ASK = "ask"
    }
}

@Serializable
data class IntentCategory(val id: String, val name: String)

@Serializable
data class AutocompleteResponse(
    val query: String = "",
    val results: List<AutocompleteResult> = emptyList(),
    val intent: QueryIntent? = null,
)

@Serializable
data class SearchResultMetadata(
    val place: Place? = null,
    val brand: BrandSearchMeta? = null,
    val transitLine: TransitLineRef? = null,
)

@Serializable
data class SearchResult(
    val id: String,
    val type: String,
    val title: String = "",
    val description: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
    val metadata: SearchResultMetadata = SearchResultMetadata(),
)

@Serializable
data class SearchResponse(
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val match: String? = null,
    val intent: QueryIntent? = null,
)

/** One entry of `GET /search/categories`. */
@Serializable
data class CategoryResult(
    val id: String,
    val name: String,
    val iconName: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
)

@Serializable
data class CategoriesResponse(val categories: List<CategoryResult> = emptyList())

/** A category preset's field, which 12b turns into a filter. */
@Serializable
data class CategoryFieldDefinition(
    val id: String = "",
    val key: String,
    val type: String,
    val label: String? = null,
    val options: Map<String, JsonElement>? = null,
)

@Serializable
data class CategorySearchResponse(
    val results: List<Place> = emptyList(),
    val fieldDefinitions: List<CategoryFieldDefinition> = emptyList(),
    val hasMore: Boolean = false,
)

/** The brand results' header: its name, logo and location count. */
@Serializable
data class BrandHeader(
    val brandKey: String = "",
    val name: String = "",
    val locationCount: Int? = null,
    val logoUrl: String? = null,
)

@Serializable
data class BrandSearchResponse(
    val brand: BrandHeader? = null,
    val results: List<Place> = emptyList(),
)
