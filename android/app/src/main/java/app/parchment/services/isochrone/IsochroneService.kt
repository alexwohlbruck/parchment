package app.parchment.services.isochrone

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.queryString
import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.lib.isochrone.toIsochroneBands
import app.parchment.types.Coordinates
import app.parchment.types.IsochroneMeta
import app.parchment.types.IsochroneMode
import app.parchment.types.IsochroneResponse

// The web's services/directions/isochrone.service.ts.

/** Just above the server's own 60 s Barrelman budget, so a slow engine surfaces as its error, not a client timeout. */
const val ISOCHRONE_TIMEOUT_MS = 65_000L

data class IsochroneResult(val bands: List<IsochroneBand>, val meta: IsochroneMeta?)

class IsochroneService(private val api: ApiClient) {
    /** `GET /isochrone`: what is reachable from [origin] (or, with [arriveBy], what can reach it) within each duration. */
    suspend fun bands(origin: Coordinates, mode: IsochroneMode, durations: List<Long>, arriveBy: Boolean): IsochroneResult {
        val params = listOfNotNull(
            "lat" to "${origin.lat}",
            "lng" to "${origin.lng}",
            "mode" to mode.id,
            "durations" to durations.joinToString(","),
            ("arriveBy" to "true").takeIf { arriveBy },
        )
        val response = api.get<IsochroneResponse>("/isochrone?" + queryString(params), timeoutMs = ISOCHRONE_TIMEOUT_MS)
        return IsochroneResult(toIsochroneBands(response.isochrones?.features.orEmpty()), response.meta)
    }
}
