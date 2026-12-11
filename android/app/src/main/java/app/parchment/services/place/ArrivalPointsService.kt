package app.parchment.services.place

import app.parchment.lib.api.ApiClient
import app.parchment.lib.directions.ArrivalTarget
import app.parchment.types.Place
import java.net.URLEncoder
import kotlinx.serialization.Serializable

// The web's services/place/arrival-points.service.ts.

@Serializable
data class ArrivalPoints(val parent: Place? = null, val places: List<Place> = emptyList())

class ArrivalPointsService(private val api: ApiClient) {
    /** `GET /places/arrival-points`: the precise places to arrive at inside [target] in [mode]. */
    suspend fun fetch(target: ArrivalTarget, mode: String): ArrivalPoints {
        val params = listOfNotNull(
            target.id?.let { "id" to it },
            "lat" to target.lat.toString(),
            "lng" to target.lng.toString(),
            "mode" to mode,
        )
        return api.get("/places/arrival-points?" + params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" })
    }

    suspend fun fetch(id: String, mode: String): ArrivalPoints =
        api.get("/places/arrival-points?id=${URLEncoder.encode(id, "UTF-8")}&mode=${URLEncoder.encode(mode, "UTF-8")}")
}
