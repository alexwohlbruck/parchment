package app.parchment.types

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject

// Mirrors server/src/types/place.types.ts. Fields later phases read stay raw JSON until they do.

@Serializable
data class TrailSummary(
    /** Metres. */
    val length: Double? = null,
    /** Metres climbed. */
    val ascent: Double? = null,
)

@Serializable
data class AttributedValue<T>(
    val value: T,
    val sourceId: String = "",
    val timestamp: String? = null,
    val updatedBy: String? = null,
)

@Serializable
data class Coordinates(val lat: Double, val lng: Double)

@Serializable
data class GeometryBounds(val minLat: Double, val minLng: Double, val maxLat: Double, val maxLng: Double)

@Serializable
data class PlaceGeometry(
    val type: String,
    val center: Coordinates,
    val plusCode: String? = null,
    val bounds: GeometryBounds? = null,
    val nodes: List<Coordinates>? = null,
    val rings: List<List<Coordinates>>? = null,
    /** Polygons of rings; older responses send each polygon as one flat ring. */
    val polygons: JsonElement? = null,
)

@Serializable
data class PlacePhoto(
    val url: String,
    val sourceId: String = "",
    val width: Double? = null,
    val height: Double? = null,
    val alt: String? = null,
    val isPrimary: Boolean? = null,
    val isCover: Boolean? = null,
    val isLogo: Boolean? = null,
    val metadata: Map<String, String>? = null,
)

@Serializable
data class Address(
    val street1: String? = null,
    val street2: String? = null,
    val neighborhood: String? = null,
    val locality: String? = null,
    val region: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val formatted: String? = null,
)

@Serializable
data class OpeningTime(val day: Int, val open: String, val close: String)

@Serializable
data class OpeningHours(
    val regularHours: List<OpeningTime> = emptyList(),
    @SerialName("isOpen24_7") val isOpen24x7: Boolean = false,
    val isPermanentlyClosed: Boolean = false,
    val isTemporarilyClosed: Boolean = false,
    val holidayHours: Map<String, List<OpeningTime>>? = null,
    val rawText: String? = null,
    val nextOpenDate: String? = null,
)

@Serializable
data class ContactInfo(
    val phone: AttributedValue<String>? = null,
    val email: AttributedValue<String>? = null,
    val website: AttributedValue<String>? = null,
    val websites: AttributedValue<List<String>>? = null,
    val socials: Map<String, AttributedValue<String>> = emptyMap(),
)

@Serializable
data class PlaceRatings(val rating: AttributedValue<Double>, val reviewCount: AttributedValue<Double>)

@Serializable
data class DisplayChip(
    val key: String,
    val value: String,
    val label: String,
    val icon: String,
    val sentiment: String = "neutral",
    val section: String? = null,
    val category: String? = null,
    val searchId: String? = null,
)

@Serializable
data class PlaceIcon(
    val category: String = "default",
    val icon: String,
    val iconPack: String = "lucide",
    val presetId: String? = null,
)

@Serializable
data class SourceReference(
    val id: String,
    val name: String = "",
    val url: String? = null,
    val updated: String? = null,
    val updatedBy: String? = null,
)

@Serializable
data class Place(
    val id: String,
    val externalIds: Map<String, String> = emptyMap(),
    val name: AttributedValue<String?>? = null,
    val description: AttributedValue<String>? = null,
    val placeType: AttributedValue<String>? = null,
    val geometry: AttributedValue<PlaceGeometry>? = null,
    /** A trail's or trailhead's route, from the Trails category (31n). */
    val trail: AttributedValue<TrailSummary>? = null,
    val photos: List<AttributedValue<PlacePhoto>> = emptyList(),
    val address: AttributedValue<Address>? = null,
    val contactInfo: ContactInfo = ContactInfo(),
    val openingHours: AttributedValue<OpeningHours>? = null,
    @Serializable(with = AmenitiesSerializer::class)
    val amenities: Map<String, AttributedValue<JsonPrimitive>> = emptyMap(),
    val ratings: PlaceRatings? = null,
    val displayChips: List<DisplayChip>? = null,
    val icon: PlaceIcon? = null,
    val timezone: String? = null,
    val sources: List<SourceReference> = emptyList(),
    val lastUpdated: String? = null,
    val createdAt: String? = null,
    val summary: String? = null,
    val reviews: List<AttributedValue<Review>>? = null,
    val popularity: JsonElement? = null,
    val popularHours: JsonElement? = null,
    val placeActions: JsonElement? = null,
    val transit: JsonElement? = null,
    val relations: JsonElement? = null,
    val transitLine: JsonElement? = null,
    val transitStop: JsonElement? = null,
    val tags: Map<String, String>? = null,
    val widgets: List<WidgetDescriptor>? = null,
    val nearbyCategories: List<NearbyCategory>? = null,
    val brand: PlaceBrand? = null,
    val unmapped: JsonElement? = null,
    val bookmark: JsonElement? = null,
    val collectionIds: List<String>? = null,
)

/** One entry of `GET /search/categories/palette`. */
@Serializable
data class CategoryColors(val light: String, val dark: String)

@Serializable
data class CategoryPaletteEntry(val id: String, val label: String = "", val colors: CategoryColors)

@Serializable
data class Review(
    val id: String,
    val text: String = "",
    /** 0–1; absent for unrated tips. */
    val rating: Double? = null,
    val authorName: String? = null,
    val authorUrl: String? = null,
    val createdAt: String? = null,
    val language: String? = null,
    val helpfulCount: Double? = null,
    val url: String? = null,
)

@Serializable
data class NearbyCategory(
    val presetId: String,
    val name: String,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
)

@Serializable
data class PlaceBrand(
    val brandKey: String,
    val name: String,
    val wikidata: String? = null,
    val locationCount: Double? = null,
    val category: String? = null,
    val logoUrl: String? = null,
)

/** Amenities as attributed values; search results send some as bare values, which are kept without a source. */
object AmenitiesSerializer : KSerializer<Map<String, AttributedValue<JsonPrimitive>>> {
    private val delegate = MapSerializer(String.serializer(), JsonElement.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Map<String, AttributedValue<JsonPrimitive>> =
        delegate.deserialize(decoder).mapNotNull { (key, element) ->
            val value = when (element) {
                is JsonPrimitive -> AttributedValue(element)
                is JsonObject -> (element["value"] as? JsonPrimitive)?.let {
                    AttributedValue(it, (element["sourceId"] as? JsonPrimitive)?.content.orEmpty())
                }
                else -> null
            }
            value?.let { key to it }
        }.toMap()

    override fun serialize(encoder: Encoder, value: Map<String, AttributedValue<JsonPrimitive>>) =
        delegate.serialize(encoder, value.mapValues { (_, v) -> JsonObject(mapOf("value" to v.value, "sourceId" to JsonPrimitive(v.sourceId))) })
}
