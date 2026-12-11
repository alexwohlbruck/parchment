package app.parchment.services.car

import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.car.CarPlace
import app.parchment.lib.directions.TripRequestInputs
import app.parchment.lib.directions.tripRequest
import app.parchment.lib.directions.tripRequestId
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.preferences.forMode
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.TripOption
import app.parchment.types.Waypoint
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Driving plans for the car (14h-a): routes to a place with alternatives, drive times for Frequents and search, all
 * without touching the phone's Directions.
 */
class CarPlanner(private val context: Context, private val container: AppContainer) {
    class Offline : Exception()
    class NoLocation : Exception()

    private val driveTimes = mutableMapOf<String, Pair<Double?, Long>>()

    val here: Coordinates? get() = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }

    /** Driving trips from here to [place], as the planner returns them. */
    suspend fun plan(place: CarPlace): List<TripOption> {
        val here = here ?: throw NoLocation()
        if (container.connectivity.isOffline) throw Offline()
        val stops = listOf(Waypoint(point = here), Waypoint(point = place.coordinates))
        val request = tripRequest(stops, TripRequestInputs(
            selectedMode = DRIVING, sort = "balanced", excludedModes = emptyList(),
            routingPreferences = container.navigationPreferencesStore.routing.value.forMode(DRIVING),
            departureTime = null, requestId = tripRequestId(),
        ))
        return tripsResponse(container.directionsService.plan(request), stops).trips.map { labelled(it, place.title) }
    }

    /** Names the destination after the place, for guidance's arrival and the notification. */
    private fun labelled(trip: TripOption, title: String): TripOption {
        val last = trip.segments.lastOrNull() ?: return trip
        if (last.end?.get("label") != null) return trip
        val end = JsonObject((last.end ?: JsonObject(emptyMap())) + ("label" to JsonPrimitive(title)))
        return trip.copy(segments = trip.segments.dropLast(1) + last.copy(end = end))
    }

    /** The fastest drive to [place], from a 5 min cache. */
    suspend fun driveTime(place: CarPlace): Double? {
        val now = System.currentTimeMillis()
        driveTimes[place.id]?.takeIf { now - it.second < DRIVE_TIME_TTL_MS }?.let { return it.first }
        driveTimes[place.id] = null to now
        val seconds = runCatching { plan(place) }.getOrNull()?.minOfOrNull { it.totalDuration }
        driveTimes[place.id] = seconds to now
        return seconds
    }

    /** Places for the typed text, biased to [center]; offline, the saved areas' places. */
    suspend fun places(query: String, center: Coordinates): Pair<List<CarPlace>, Boolean> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList<CarPlace>() to false
        if (container.connectivity.isOffline) {
            val found = container.searchService.searchLocally(trimmed, center, emptyList(), container.recentsStore.places.entries.value)
            return found.mapNotNull(::carPlace) to true
        }
        val found = runCatching { container.searchService.autocomplete(trimmed, center).results }.getOrDefault(emptyList())
        return found.mapNotNull(::carPlace) to false
    }

    /** Transit lines aren't places to drive to. */
    private fun carPlace(result: app.parchment.types.AutocompleteResult): CarPlace? {
        if (result.transitLine != null) return null
        val lat = result.lat ?: return null
        val lng = result.lng ?: return null
        return CarPlace(result.id, result.title, result.description?.takeIf { it.isNotBlank() }, Coordinates(lat, lng))
    }

    companion object {
        const val DRIVING = "driving"
        const val DRIVE_TIME_TTL_MS = 5 * 60 * 1000L
    }
}
