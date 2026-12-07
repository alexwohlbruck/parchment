package app.parchment.services.place

import app.parchment.lib.api.ApiClient
import kotlinx.serialization.Serializable

@Serializable
private data class PlaceTypeLabelsResponse(val labels: Map<String, String> = emptyMap())

/** `GET /search/categories/place-types`: place type names by map icon, in the request language. */
class PlaceTypesService(private val api: ApiClient) {
    suspend fun labels(server: String): Map<String, String> = api.get<PlaceTypeLabelsResponse>("search/categories/place-types", server).labels
}
