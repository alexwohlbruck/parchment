package app.parchment.services.place

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.queryString
import app.parchment.types.BookingVenues
import app.parchment.types.BookingVenuesResponse
import app.parchment.types.StayOffers
import kotlinx.serialization.Serializable

/** `services/place/booking.service.ts`: a place's known booking pages and its hotel prices. */
class BookingService(private val api: ApiClient) {
    data class StayQuery(val id: String, val checkin: String, val checkout: String, val adults: Int, val currency: String, val nationality: String)

    @Serializable
    private data class StayOffersResponse(val offers: StayOffers? = null)

    suspend fun venues(id: String): BookingVenues =
        api.get<BookingVenuesResponse>("/places/booking-venues?" + queryString(mapOf("source" to "osm", "id" to id))).parsed()

    /** Null when no seller matched the place. */
    suspend fun stayOffers(query: StayQuery): StayOffers? {
        val params = mapOf(
            "source" to "osm", "id" to query.id, "checkin" to query.checkin, "checkout" to query.checkout,
            "adults" to query.adults.toString(), "currency" to query.currency, "nationality" to query.nationality,
        )
        return api.get<StayOffersResponse>("/places/stay-offers?" + queryString(params), timeoutMs = STAY_OFFERS_TIMEOUT_MS).offers
    }

    private companion object {
        const val STAY_OFFERS_TIMEOUT_MS = 30_000L
    }
}
