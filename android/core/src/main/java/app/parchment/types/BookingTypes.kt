package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Mirrors `PlaceAction` in `server/src/types/place.types.ts`, `BookingVenues` and `ListingSummary` in
// `place-listing.types.ts`, and `StayOffer` in `integration/stay.types.ts`.

enum class PlaceActionKind { Reservation, Delivery }

data class PlaceAction(val kind: PlaceActionKind, val url: String)

/** A booking site a place's own venue page can be stored for, by match-store provider key. */
enum class VenueProvider(val key: String) {
    OpenTable("opentable"), Resy("resy"), Tock("tock"), SevenRooms("sevenrooms"), BookingCom("bookingcom"), Expedia("expedia"), HotelsCom("hotelscom");

    companion object {
        fun of(key: String?): VenueProvider? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
data class BookingVenuesResponse(val venues: Map<String, String> = emptyMap(), val unlisted: List<String> = emptyList()) {
    fun parsed() = BookingVenues(
        venues.mapNotNull { (key, id) -> VenueProvider.of(key)?.let { it to id } }.toMap(),
        unlisted.mapNotNull(VenueProvider::of),
    )
}

data class BookingVenues(val venues: Map<VenueProvider, String> = emptyMap(), val unlisted: List<VenueProvider> = emptyList())

@Serializable
data class StayMoney(val amount: Double, val currency: String)

@Serializable
data class StayOffer(
    val seller: String,
    val url: String,
    val logo: String? = null,
    val official: Boolean = false,
    val featured: Boolean = false,
    val bookHere: Boolean = false,
    val nightly: StayMoney? = null,
    val total: StayMoney? = null,
    val freeCancellation: Boolean = false,
)

@Serializable
data class StayOffers(val offers: List<StayOffer> = emptyList())

@Serializable
data class ListingSummary(
    val id: String,
    val name: String? = null,
    val address: String? = null,
    /** Metres from the place being matched. */
    val distance: Double? = null,
    val url: String? = null,
)

@Serializable
data class ProviderListing(
    val provider: String,
    /** The listing the place is matched to, or null when it has none. */
    val listing: ListingSummary? = null,
    /** A person chose this, including choosing "no listing". */
    val confirmed: Boolean = false,
    val searchable: Boolean = false,
    /** The listing is set by pasting its page URL, for providers with no search to offer. */
    val acceptsUrl: Boolean = false,
)

/** The place's reservation and delivery pages. */
val Place.actions: List<PlaceAction>
    get() = ((placeActions as? JsonObject)?.get("value") as? JsonArray).orEmpty().mapNotNull { item ->
        val fields = item as? JsonObject ?: return@mapNotNull null
        val kind = when ((fields["kind"] as? JsonPrimitive)?.content) {
            "reservation" -> PlaceActionKind.Reservation
            "delivery" -> PlaceActionKind.Delivery
            else -> return@mapNotNull null
        }
        (fields["url"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { PlaceAction(kind, it) }
    }
