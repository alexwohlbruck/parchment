package app.parchment.stores.place

import app.parchment.lib.api.ApiException
import app.parchment.lib.place.placeLookup
import app.parchment.router.Route
import app.parchment.services.place.PlaceService
import app.parchment.stores.AuthStore
import app.parchment.stores.ServerStore
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PlaceFailure { Unavailable, Offline }

/**
 * The open place, like the web's `place.store` with `Place.vue`'s loading. [frame] counts the places the
 * map should frame: the seed, then the fetched place when it differs.
 */
data class PlaceState(
    val route: Route? = null,
    val place: Place? = null,
    val loading: Boolean = false,
    val failure: PlaceFailure? = null,
    val frame: Int = 0,
)

class PlaceStore(
    private val scope: CoroutineScope,
    private val service: PlaceService,
    auth: AuthStore,
    servers: ServerStore,
) {
    private val _state = MutableStateFlow(PlaceState())
    val state: StateFlow<PlaceState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        // Places carry the user's bookmarks and the server's photo URLs.
        scope.launch {
            combine(auth.signedIn, servers.selected) { signedIn, server -> signedIn to server }
                .distinctUntilChanged()
                .drop(1)
                .collect { service.clear() }
        }
    }

    private var pendingSeed: Place? = null

    /** Places other views already hold, such as the listed search results, that a place opening by id can paint from. */
    var seedLookup: (String) -> Place? = { null }

    /** What a POI tap or a place row already knows, shown while [open] loads the rest. */
    fun seed(place: Place) {
        pendingSeed = place
    }

    /** Loads the place for a place route; does nothing when it is already the open one, unless [retry]. */
    fun open(route: Route, retry: Boolean = false) {
        if (!retry && _state.value.route == route && job?.isActive == true) return
        val lookup = placeLookup(route) ?: return
        job?.cancel()
        val seed = lookup.seedId?.let(::seedFor)
        _state.update { PlaceState(route, seed, loading = false, failure = null, frame = it.frame + if (seed != null) 1 else 0) }

        val cached = service.cached(lookup.params)
        if (cached != null) {
            adopt(route, cached.data, seed)
            if (service.cache.isStale(cached)) job = scope.launch {
                runCatching { service.fetch(lookup.params) }.getOrNull()?.let { if (isOpen(route)) _state.update { s -> s.copy(place = it) } }
            }
            return
        }
        _state.update { it.copy(loading = true) }
        job = scope.launch {
            try {
                val place = service.fetch(lookup.params)
                if (isOpen(route)) adopt(route, place, seed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (!isOpen(route)) return@launch
                val failure = if (e is ApiException) PlaceFailure.Unavailable else PlaceFailure.Offline
                _state.update { it.copy(loading = false, failure = if (seed != null) null else failure) }
            }
        }
    }

    /** Re-frames only for new data; the seed is already on the map. */
    private fun adopt(route: Route, place: Place, seed: Place?) = _state.update {
        it.copy(route = route, place = place, loading = false, failure = null, frame = it.frame + if (place != seed) 1 else 0)
    }

    private fun isOpen(route: Route) = _state.value.route == route

    private fun seedFor(id: String): Place? {
        val pending = pendingSeed.also { pendingSeed = null }
        listOfNotNull(pending, _state.value.place, seedLookup(id)).firstOrNull { it.id == id && it.geometry != null }?.let { return it }
        if (id.startsWith("coords/")) {
            val (lat, lng) = id.removePrefix("coords/").split('/').map { it.toDoubleOrNull() ?: return null }
            return coordinatePlace(id, lat, lng)
        }
        return null
    }
}

/** A bare coordinate as a place, named by its coordinates. */
fun coordinatePlace(id: String, lat: Double, lng: Double): Place {
    fun <T> local(value: T) = AttributedValue(value, "local")
    return Place(
        id = id,
        externalIds = mapOf("coords" to "$lat/$lng"),
        name = local<String?>("$lat, $lng"),
        placeType = local("Coordinates"),
        geometry = local(PlaceGeometry(type = "point", center = Coordinates(lat, lng))),
    )
}
