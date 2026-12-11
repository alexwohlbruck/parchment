package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.directions.parseSavedTripBody
import app.parchment.lib.directions.savedTripBodyJson
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.ArchiveState
import app.parchment.types.SavedTrip
import app.parchment.types.SavedTripBody
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The web's saved-trips.service.ts, minus its store and toasts. Trips are always end-to-end encrypted. */
class SavedTripsService(
    private val api: ApiClient,
    private val seedForReading: () -> ByteArray?,
    private val seedForWriting: () -> ByteArray,
) {
    /** Newest first, as the server returns them, with each envelope opened where it can be. */
    suspend fun list(server: String, userId: String): List<SavedTrip> =
        api.get<List<SavedTrip>>("library/trips", server).map { open(it, userId) }

    /** Re-seals the name; the server's answer keeps the body already opened. */
    suspend fun rename(server: String, userId: String, trip: SavedTrip, name: String): SavedTrip {
        val sealed = LibraryCrypto.sealRecord(SealedRecordKind.TripMetadata, buildJsonObject { put("name", name) }, seedForWriting(), userId, trip.id)
        val saved = api.put<SavedTrip>("library/trips/${trip.id}", buildJsonObject { put("metadataEncrypted", sealed) }.toString(), server)
        return saved.copy(name = name, body = trip.body)
    }

    /** Mints a row and fills both envelopes (`replaySave`), as Undo of a delete does. */
    suspend fun save(server: String, userId: String, name: String, body: SavedTripBody): SavedTrip {
        val seed = seedForWriting()
        val created = api.post<SavedTrip>("library/trips", server = server)
        val payload = buildJsonObject {
            put("metadataEncrypted", LibraryCrypto.sealRecord(SealedRecordKind.TripMetadata, buildJsonObject { put("name", name) }, seed, userId, created.id))
            put("bodyEncrypted", LibraryCrypto.sealRecord(SealedRecordKind.TripBody, savedTripBodyJson(body), seed, userId, created.id))
        }
        return api.put<SavedTrip>("library/trips/${created.id}", payload.toString(), server).copy(name = name, body = body)
    }

    suspend fun delete(server: String, id: String) {
        api.send("DELETE", "library/trips/$id", server = server)
    }

    suspend fun setArchived(server: String, id: String, archived: Boolean): ArchiveState =
        api.decode(api.send(if (archived) "PUT" else "DELETE", "library/trips/$id/archive", server = server))

    /** `openTrip`: either envelope failing leaves its field empty. */
    fun open(trip: SavedTrip, userId: String): SavedTrip {
        val seed = seedForReading() ?: return trip
        val name = trip.metadataEncrypted?.let { envelope ->
            runCatching { LibraryCrypto.openRecord(SealedRecordKind.TripMetadata, envelope, seed, userId, trip.id).jsonObject["name"] }
                .getOrNull()?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        }
        val body = trip.bodyEncrypted?.let { envelope ->
            runCatching { LibraryCrypto.openRecord(SealedRecordKind.TripBody, envelope, seed, userId, trip.id) }.getOrNull()?.let(::parseSavedTripBody)
        }
        return trip.copy(name = name ?: trip.name, body = body ?: trip.body)
    }
}
