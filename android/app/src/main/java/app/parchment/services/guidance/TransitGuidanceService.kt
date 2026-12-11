package app.parchment.services.guidance

import app.parchment.lib.api.ApiClient
import app.parchment.types.SelectedMode
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.guidance.CandidateSet
import app.parchment.lib.guidance.candidateQuery
import app.parchment.lib.guidance.candidateSet
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.transit.BoardLeg
import app.parchment.services.transit.TransitDeparturesService
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Transit guidance's server calls: the runs a ride could be on (`vehicle-candidates.service.ts`), fresh transit plans
 * from the rider (`requestTransitItineraries`), a line's next run and a walk on from a stop.
 */
open class TransitGuidanceService(
    private val api: ApiClient,
    private val departures: TransitDeparturesService,
    private val reroute: RerouteService,
) {
    /** `GET /transit/boarding-candidates`: the runs [ride] could be boarded on, or null when it can't be looked up. */
    open suspend fun boardingCandidates(ride: TimelineSegment, earliestMs: Double? = null, latestMs: Double? = null): CandidateSet? {
        val query = candidateQuery(transitSegmentInput(ride), BoardLeg.of(ride).directionId, earliestMs, latestMs) ?: return null
        return quietly { candidateSet(api.get<JsonObject>("/transit/boarding-candidates?$query")) }
    }

    /** `POST /directions/` with transit selected, from [position] to [destination] leaving at [departAt]. */
    open suspend fun transitItineraries(position: Coordinates, destination: Coordinates, departAt: Instant): List<TripOption> {
        val body = buildJsonObject {
            putJsonArray("waypoints") {
                add(buildJsonObject { putJsonObject("location") { put("lat", position.lat); put("lng", position.lng) }; put("type", "origin") })
                add(buildJsonObject { putJsonObject("location") { put("lat", destination.lat); put("lng", destination.lng) }; put("type", "destination") })
            }
            put("selectedMode", SelectedMode.TRANSIT)
            put("availableVehicles", JsonArray(emptyList()))
            put("preferredDepartureTime", departAt.toString())
        }
        val data = api.post<JsonObject?>("/directions/", body.toString()) ?: return emptyList()
        return tripsResponse(data, emptyList()).trips
    }

    /** The next run of [ride]'s line from its stop at or after [minMs] (`nextRunAfter`). */
    open suspend fun nextRun(ride: TimelineSegment, minMs: Double): Double? = departures.nextRun(BoardLeg.of(ride), minMs)

    /** A walk from [from] to [to], as a segment, or null when there is none. */
    open suspend fun walk(from: Coordinates, to: Coordinates): JsonObject? = quietly { reroute.reroute(from, null, null, to, "walking", null) }

    private suspend fun <T> quietly(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
