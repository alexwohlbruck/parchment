package app.parchment.services.car

import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.api.ApiException
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.addressRetry
import app.parchment.lib.car.CarSearchResults
import app.parchment.lib.car.carDestinationNamed
import app.parchment.lib.car.carPlace
import app.parchment.lib.car.carRouting
import app.parchment.lib.car.carSearchResults
import app.parchment.lib.directions.TripRequestInputs
import app.parchment.lib.directions.tripRequest
import app.parchment.lib.directions.tripRequestId
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.geo.boundsAround
import app.parchment.lib.preferences.forMode
import app.parchment.services.search.CategorySearchBody
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.FrequentType
import app.parchment.types.TripOption
import app.parchment.types.Waypoint
import java.io.IOException

/**
 * Driving plans for the car (14h-a): routes to a place with alternatives, drive times for Frequents and search, all
 * without touching the phone's Directions.
 */
class CarPlanner(private val context: Context, private val container: AppContainer) {
    class Offline : Exception()
    class NoLocation : Exception()
    class NoFix : Exception()

    private val driveTimes = mutableMapOf<String, Pair<Double?, Long>>()

    val location = CarLocation(context)

    val here: Coordinates? get() = location.position.value ?: lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }

    /** Where the car most likely is without a fix: the phone map's last place, else Home. */
    val lastPlace: Coordinates?
        get() = container.mapStore.persistedCamera?.takeIf { it.zoom >= PLACE_ZOOM }?.let { Coordinates(it.lat, it.lng) }
            ?: container.bookmarksStore.bookmarks.value.firstOrNull { it.frequentType == FrequentType.HOME }?.let { Coordinates(it.lat, it.lng) }

    /** Driving trips from here to [place], as the planner returns them. */
    suspend fun plan(place: CarPlace): List<TripOption> {
        val here = here ?: throw if (location.permitted) NoFix() else NoLocation()
        val stops = listOf(Waypoint(point = here), Waypoint(point = place.coordinates))
        val request = tripRequest(stops, TripRequestInputs(
            selectedMode = DRIVING, sort = "balanced", excludedModes = emptyList(),
            routingPreferences = carRouting(container.navigationPreferencesStore.routing.value.forMode(DRIVING)),
            departureTime = null, requestId = tripRequestId(),
        ))
        val response = try {
            container.directionsService.plan(request)
        } catch (e: IOException) {
            throw Offline()
        }
        return tripsResponse(response, stops).trips.map { carDestinationNamed(it, place.title) }
    }

    /** The fastest drive to [place], from a 5 min cache. */
    suspend fun driveTime(place: CarPlace): Double? {
        if (here == null) return null
        val now = System.currentTimeMillis()
        driveTimes[place.id]?.takeIf { now - it.second < DRIVE_TIME_TTL_MS }?.let { return it.first }
        driveTimes[place.id] = null to now
        val seconds = runCatching { plan(place) }.getOrNull()?.minOfOrNull { it.totalDuration }
        if (seconds == null) driveTimes.remove(place.id) else driveTimes[place.id] = seconds to now
        return seconds
    }

    /**
     * Places for the text, biased to [center]: autocomplete while typing, a full search once [submitted]. The server is
     * always asked, whatever the connectivity flags say; the saved areas answer, marked as a fallback, when it can't be
     * reached.
     */
    suspend fun search(query: String, center: Coordinates, submitted: Boolean): CarSearchResults {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CarSearchResults()
        return try {
            val primary = if (submitted) carSearchResults(container.searchService.fullSearch(trimmed, center, FULL_SEARCH_MAX_RESULTS, allowOffline = true))
            else CarSearchResults(container.searchService.autocomplete(trimmed, center, allowOffline = true).results.mapNotNull(::carPlace))
            val retry = addressRetry(trimmed)
            if (primary.places.isNotEmpty() || retry == null) primary else {
                val suggestions = container.searchService.autocomplete(retry.prefix, center, allowOffline = true)
                // Always let the driver confirm a corrected address.
                CarSearchResults(suggestions.results.mapNotNull(::carPlace).filter { retry.accepts(it.title) })
            }
        } catch (e: ApiException) {
            CarSearchResults(failed = true)
        } catch (e: IOException) {
            savedAreas(trimmed, center).copy(failed = true)
        }
    }

    /** Places of the phone's category [presetId] around [center], nearest first, as its category search finds them. */
    suspend fun nearby(presetId: String, center: Coordinates): CarSearchResults = try {
        val body = CategorySearchBody(presetId, boundsAround(center, NEARBY_RADIUS_KM), NEARBY_MAX_RESULTS, sort = NEARBY_SORT)
        CarSearchResults(container.searchService.searchByCategory(body).results.mapNotNull(::carPlace))
    } catch (e: ApiException) {
        CarSearchResults(failed = true)
    } catch (e: IOException) {
        CarSearchResults(failed = true)
    }

    suspend fun brand(key: String, name: String?, center: Coordinates): CarSearchResults {
        val request = app.parchment.services.search.BrandSearchBody(
            brandKey = key, brandName = name, lat = center.lat, lng = center.lng, maxResults = NEARBY_MAX_RESULTS
        )
        return CarSearchResults(container.searchService.searchByBrand(request).results.mapNotNull(::carPlace))
    }

    private suspend fun savedAreas(query: String, center: Coordinates): CarSearchResults {
        val found = container.searchService.searchLocally(query, center, emptyList(), container.recentsStore.places.entries.value)
        return CarSearchResults(found.mapNotNull(::carPlace), savedAreas = true)
    }

    companion object {
        const val DRIVING = "driving"
        const val DRIVE_TIME_TTL_MS = 5 * 60 * 1000L
        const val PLACE_ZOOM = 10.0
        const val FULL_SEARCH_MAX_RESULTS = 20
        const val NEARBY_RADIUS_KM = 8.0
        const val NEARBY_MAX_RESULTS = 20
        const val NEARBY_SORT = "distance"
    }
}
