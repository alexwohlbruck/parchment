package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

// Mirrors server/src/types/place-widget.types.ts and the bike-share status in place-transit.types.ts.

object WidgetType {
    const val TRANSIT = "transit"
    const val RELATED_PLACES = "related_places"
    const val OSM_TAGS = "osm_tags"
    const val BIKESHARE = "bikeshare"
}

object WidgetDataType {
    const val STATIC = "static"
    const val ASYNC = "async"
}

@Serializable
data class WidgetDescriptor(
    val type: String,
    val dataType: String,
    val title: String = "",
    val estimatedHeight: Double = 0.0,
    val params: Map<String, JsonPrimitive> = emptyMap(),
)

/** A widget's payload, decoded per [type] by whoever draws it. */
@Serializable
data class WidgetResponse(
    val type: String,
    val data: AttributedValue<JsonElement>,
    val sources: List<SourceReference> = emptyList(),
)

@Serializable
data class RelatedParent(
    val id: String,
    val name: String = "",
    val placeType: String = "",
    val icon: PlaceIcon? = null,
    val tags: Map<String, String>? = null,
)

@Serializable
data class RelatedPlacesData(
    val strategy: String,
    val children: List<Place> = emptyList(),
    val parents: List<RelatedParent> = emptyList(),
    val centerLat: Double = 0.0,
    val centerLng: Double = 0.0,
    val hasMore: Boolean? = null,
    val offset: Int? = null,
)

@Serializable
data class BikeshareStatus(
    val systemId: String = "",
    val stationId: String = "",
    val name: String = "",
    val systemName: String? = null,
    val operator: String? = null,
    val capacity: Int? = null,
    val bikesAvailable: Int = 0,
    val ebikesAvailable: Int = 0,
    val scootersAvailable: Int = 0,
    val docksAvailable: Int = 0,
    val isRenting: Boolean = true,
    val isReturning: Boolean = true,
    val lastReported: String? = null,
)
