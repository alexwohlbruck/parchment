package app.parchment.services.place

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.queryString
import app.parchment.types.ListingSummary
import app.parchment.types.ProviderListing
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** `services/place/listings.service.ts`: which business listing a place is matched to, for editors. */
class ListingsService(private val api: ApiClient) {
    @Serializable
    private data class Listings(val listings: List<ProviderListing> = emptyList())

    @Serializable
    private data class Candidates(val candidates: List<ListingSummary> = emptyList())

    suspend fun listings(id: String): List<ProviderListing> =
        api.get<Listings>("/places/listings?" + queryString(mapOf("source" to "osm", "id" to id))).listings

    suspend fun candidates(id: String, provider: String, query: String): List<ListingSummary> {
        val params = mapOf("source" to "osm", "id" to id, "provider" to provider) + (if (query.isEmpty()) emptyMap() else mapOf("q" to query))
        return api.get<Candidates>("/places/listings/candidates?" + queryString(params)).candidates
    }

    /** [providerPlaceId] null records that the place isn't on [provider]. */
    suspend fun correct(id: String, provider: String, providerPlaceId: String?) {
        val body = buildJsonObject {
            put("source", "osm")
            put("id", id)
            put("provider", provider)
            put("providerPlaceId", providerPlaceId)
        }
        api.send("PUT", "/places/listings", body.toString())
    }
}
