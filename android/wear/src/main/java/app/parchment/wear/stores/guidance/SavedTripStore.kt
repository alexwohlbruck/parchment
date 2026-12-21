package app.parchment.wear.stores.guidance

import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.lib.watch.navInputs
import app.parchment.services.storage.SecureStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The trip the watch guides, kept so guidance picks up again when the system stops the app mid-trip. */
@Serializable
data class SavedTrip(
    val route: WatchRouteSteps,
    val destinationName: String? = null,
    val planId: String? = null,
    val startedAt: Long,
    val voice: VoiceMode,
    val savedAt: Long,
    val retrace: Boolean = false,
    val profile: RouteElevation? = null,
    val along: Double? = null,
) {
    /** Picked up only while the trip is still likely under way. */
    fun restorable(nowMs: Long): Boolean = nowMs - savedAt <= RESTORE_WITHIN_MS && route.geometry.isNotEmpty()

    /** Guided again from where the watch is: the route's geometry, as a hand-off carries it, so a ride's stages don't return. */
    fun trip(): GuideTrip = GuideTrip(navInputs(route.geometry), destinationName, planId, startedAt, retrace = retrace, profile = profile, startAlong = along)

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
