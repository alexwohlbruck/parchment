package app.parchment.wear.stores.guidance

import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.services.storage.SecureStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import app.parchment.lib.watch.planSegments

/** The trip the watch guides, kept so guidance picks up again when the system stops the app mid-trip. */
@Serializable
data class SavedTrip(
    /** The leg exactly as the engine guides it: the hand-off's thinned form drops what words a walk's steps. */
    val inputs: List<NavSegmentInput>,
    val destinationName: String? = null,
    val planId: String? = null,
    val startedAt: Long,
    val voice: VoiceMode,
    val savedAt: Long,
    val retrace: Boolean = false,
    val profile: RouteElevation? = null,
    val along: Double? = null,
    /** The plan's segments without their lines (`planSegment`), so a ride's stages and handoffs come back too. */
    val plans: List<JsonObject> = emptyList(),
    val travelled: Double = 0.0,
) {
    /** Picked up only while the trip is still likely under way. */
    fun restorable(nowMs: Long): Boolean = nowMs - savedAt <= RESTORE_WITHIN_MS && inputs.isNotEmpty()

    /** Guided again from where it was, with the plan's segments for a ride's stages and handoffs. */
    fun trip(): GuideTrip = GuideTrip(
        inputs, destinationName, planId, startedAt, planSegments(plans, inputs.map { it.geometry }),
        retrace = retrace, profile = profile, startAlong = along, travelled = travelled,
    )

    companion object {
        const val RESTORE_WITHIN_MS = 30 * 60_000L
    }
}

class SavedTripStore(private val secure: SecureStore?) {
    private val json = Json { ignoreUnknownKeys = true }
    private var memory: SavedTrip? = null

    fun read(): SavedTrip? = memory ?: secure?.read(KEY)?.let { runCatching { json.decodeFromString(SavedTrip.serializer(), it) }.getOrNull() }

    fun save(trip: SavedTrip) {
        memory = trip
        secure?.write(KEY, json.encodeToString(SavedTrip.serializer(), trip))
    }

    fun clear() {
        memory = null
        secure?.remove(KEY)
    }

    private companion object {
        const val KEY = "guidance.trip"
    }
}
