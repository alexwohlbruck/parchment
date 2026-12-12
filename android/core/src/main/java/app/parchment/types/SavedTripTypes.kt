package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// Mirror server/src/schema/saved-trips.schema.ts and the web's types/saved-trip.types.ts.

/** A saved trip row; [name] and [body] are opened from its envelopes and held in memory only. */
@Serializable
data class SavedTrip(
    val id: String,
    val userId: String = "",
    val metadataEncrypted: String? = null,
    val metadataKeyVersion: Int = 1,
    val bodyEncrypted: String? = null,
    val archivedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    @Transient val name: String? = null,
    @Transient val body: SavedTripBody? = null,
)

/**
 * `{ request, trip }`: the trip URL's planning query (`wp`, `mode`, `sort`, `depart`, `sig`), and the `TripOption`
 * as JSON, of which this phase reads only its id and times.
 */
data class SavedTripBody(val request: JsonObject, val trip: JsonObject, val tripId: String, val startTime: String, val endTime: String)
